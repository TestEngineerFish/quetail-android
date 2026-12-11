#!/usr/bin/env python3
"""
双语分支迁移器（纯判据文件用）："中文 ${x}" → if (UiLang.english) "EN ${x}" else "中文 ${x}"
表格式同 apply.py：(zh_literal_with_templates, key_unused, en_with_positional)
en 里 %1$s %2$s 按顺序对应 zh 里的模板表达式；en 不写中文，zh 原样保留。
const val 行不能替换（编译期常量），遇到会报 CONSTSKIP 需手工处理。
"""
import sys, re, importlib.util
from pathlib import Path

def parse_templates(lit):
    args=[]; i=0
    while i < len(lit):
        if lit[i]=='\\' and i+1<len(lit): i+=2; continue
        if lit[i]=='$' and i+1<len(lit) and lit[i+1]=='{':
            depth=1; j=i+2
            while j<len(lit) and depth:
                if lit[j]=='{': depth+=1
                elif lit[j]=='}': depth-=1
                j+=1
            args.append(lit[i+2:j-1]); i=j; continue
        if lit[i]=='$' and i+1<len(lit) and (lit[i+1].isalpha() or lit[i+1]=='_'):
            j=i+1
            while j<len(lit) and (lit[j].isalnum() or lit[j]=='_'): j+=1
            args.append(lit[i+1:j]); i=j; continue
        i+=1
    return args

def en_render(en,args):
    out=en
    for n,a in enumerate(args,1):
        out=out.replace(f'%{n}$s','${'+a+'}')
    # 没有模板时 en 里不应有占位；有占位但没匹配到参数会留下 %N$s —— 调用方注意
    return out

def main(table_path):
    spec=importlib.util.spec_from_file_location('table',table_path)
    mod=importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
    for path,rows in mod.TABLES.items():
        p=Path(path); s=p.read_text()
        for lit,key,en in rows:
            args=parse_templates(lit)
            entext=en_render(en,args).replace('\\','\\\\').replace('"','\\"')
            zhlit=lit
            rep=f'if (UiLang.english) "{entext}" else "{zhlit}"'
            src_lit='"'+lit+'"'
            cnt=s.count(src_lit)
            if cnt==0:
                print('NOTFOUND',path,key,lit[:40]); continue
            # const 行检查
            for m in re.finditer(re.escape(src_lit),s):
                line_start=s.rfind('\n',0,m.start())+1
                line=s[line_start:s.find('\n',m.end())]
                if 'const val' in line or 'const\n' in line:
                    print('CONSTSKIP',path,key,lit[:40])
            s=s.replace(src_lit,'('+rep+')')
        if 'import com.geek.umbra.app.UiLang' not in s:
            idx=s.find('import com.geek.umbra')
            if idx>=0: s=s[:idx]+'import com.geek.umbra.app.UiLang\n'+s[idx:]
            else:
                m=re.search(r'package [\w.]+\n',s)
                s=s[:m.end()]+'\nimport com.geek.umbra.app.UiLang\n'+s[m.end():]
        p.write_text(s)
        print('branched',path,len(rows))

if __name__=='__main__':
    main(sys.argv[1])
