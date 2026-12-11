#!/usr/bin/env python3
"""
自动复用匹配：扫描 Kotlin 文件的中文字面量，若与 strings_ios.xml 某个 zh 值逐字相同，
且所在行不是 wire 用途（比较、when 分支、contains、map key、const），自动换成 uiStr(R.string.<已有键>)。
手写 values/strings.xml 里已加的键也参与匹配。跳过带 ${} 模板的字面量（iOS 占位符语法不同）。
用法: python3 automatch.py <file.kt>...
"""
import sys, re
from pathlib import Path

def load_zhmap():
    zh2key={}
    for path in ['app/src/main/res/values/strings_ios.xml','app/src/main/res/values/strings.xml']:
        txt=Path(path).read_text()
        for m in re.finditer(r'<string name="([^"]+)"[^>]*>([^<]*)</string>',txt):
            zh2key.setdefault(m.group(2),m.group(1))
    return zh2key

# 与 extract.py 相同的字面量扫描
def literals(src):
    out=[]; i=0; line=1
    while i < len(src):
        ch=src[i]
        if ch=='\n': line+=1; i+=1; continue
        if src.startswith('//',i):
            j=src.find('\n',i); i=len(src) if j<0 else j; continue
        if src.startswith('/*',i):
            j=src.find('*/',i+2); end=len(src) if j<0 else j+2
            i=end; continue
        if src.startswith('"""',i):
            start=line; j=i+3
            while j<len(src) and not src.startswith('"""',j): j+=1
            out.append((src[i:j+3],src[i+3:j],start)); i=min(j+3,len(src)); continue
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
            out.append((src[i:j+1],''.join(b),start)); i=j+1; continue
        i+=1
    return out

WIRE=re.compile(r'(==\s*$|^\s*==|->\s*$|^\s*when|contains\(|startsWith\(|endsWith\(|removePrefix|replace\(|Regex|\bto\s+$|const val|mapOf\(|getOrDefault|\[.?\]|put\(|json|decode|encode)')

cjk=re.compile(r'[\u4e00-\u9fff]')
zh2key=load_zhmap()
print('zh keys loaded:',len(zh2key),file=sys.stderr)
for path in sys.argv[1:]:
    p=Path(path); s=p.read_text()
    lines=s.split('\n')
    # 逐字面量处理：需要行内容判断 wire，所以从后往前替换避免位移
    hits=[]
    for raw,text,ln in literals(s):
        if not cjk.search(text): continue
        if '${' in text or '$' in text: continue
        # 反转义：资源里的值是未转义的；源代码里 \" 形式。统一比较反转义后的文本
        plain=text.replace('\\"','"').replace("\\'", "'").replace('\\n','\n')
        key=zh2key.get(plain) or zh2key.get(text)
        if not key: continue
        line_text=lines[ln-1] if ln<=len(lines) else ''
        # wire 判据：字面量紧邻 == / -> / contains 等
        idx=line_text.find('"'+text[:20])
        ctx=line_text[max(0,idx-30):idx+len(text)+30] if idx>=0 else line_text
        if re.search(r'==\s*"',ctx) or re.search(r'"\s*==',ctx) or re.search(r'"\s*->',ctx) or re.search(r'contains\(\s*"',ctx) or re.search(r'startsWith\(\s*"',ctx) or 'const val' in line_text or re.search(r'"\s+to\s+',ctx):
            continue
        hits.append((raw,key,text))
    # 全局替换每个 raw literal（同 content 同样替换）
    n=0
    for raw,key,text in hits:
        rep=f'uiStr(R.string.{key})'
        if raw in s:
            s=s.replace(raw,rep); n+=1
    if n:
        if 'import com.geek.umbra.R\n' not in s:
            idx=s.find('import com.geek.umbra')
            if idx>=0: s=s[:idx]+'import com.geek.umbra.R\n'+s[idx:]
        if 'import com.geek.umbra.app.uiStr\n' not in s and 'import com.geek.umbra.R\n' in s:
            s=s.replace('import com.geek.umbra.R\n','import com.geek.umbra.R\nimport com.geek.umbra.app.uiStr\n',1)
        p.write_text(s)
    print(path,'automatched',n)
