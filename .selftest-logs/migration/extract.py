#!/usr/bin/env python3
"""提取 Kotlin 文件里的中文字符串字面量（跳过注释），输出 line|literal|linecontent 供迁移分类。"""
import sys, re

def literals(src):
    """返回 [(line, raw_content_with_templates, line_text)]，模板原样保留 ${...}。"""
    out=[]; i=0; line=1; lines=src.split('\n')
    while i < len(src):
        ch=src[i]
        if ch=='\n': line+=1; i+=1; continue
        if src.startswith('//',i):
            j=src.find('\n',i); i=len(src) if j<0 else j; continue
        if src.startswith('/*',i):
            j=src.find('*/',i+2); end=len(src) if j<0 else j+2
            line+=src[i:end].count('\n'); i=end; continue
        if src.startswith('"""',i):
            start=line; j=i+3
            while j<len(src) and not src.startswith('"""',j):
                if src[j]=='\n': line+=1
                j+=1
            out.append((start,src[i+3:min(j,len(src))],lines[start-1].strip() if start<=len(lines) else ''))
            i=min(j+3,len(src)); continue
        if ch=='"':
            start=line; j=i+1; b=[]; esc=False
            while j<len(src):
                c=src[j]
                if esc: b.append('\\'+c); esc=False
                elif c=='\\': esc=True
                elif c=='"': break
                elif c=='\n': break
                else: b.append(c)
                j+=1
            out.append((start,''.join(b),lines[start-1].strip() if start<=len(lines) else ''))
            i=j+1; continue
        i+=1
    return out

cjk=re.compile(r'[\u4e00-\u9fff]')
for path in sys.argv[1:]:
    src=open(path,encoding='utf-8').read()
    print(f'===== {path}')
    for ln,text,line in literals(src):
        if cjk.search(text):
            print(f'{ln}\t{text}\t{line[:150]}')
