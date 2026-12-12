#!/usr/bin/env python3
"""
迁移应用器。用法：python3 apply.py <table.py>
table.py 定义：
  TABLES = { '<kotlin路径>': [ (zh_literal_with_templates, key, en_with_positional), ... ] }
zh 里的 ${...}/$x 模板按出现顺序转成资源里的 %1$s..%N$s，替换为 uiStr(R.string.key, args...)。
en 里手写 %1$s 等占位；资源 zh/en 成对写入（zh 用源码原文转换，en 用表中给定）。
"""
import sys, re, importlib.util
from pathlib import Path
from xml.sax.saxutils import escape

def esc(s): return escape(s, {'"':'&quot;'})

def parse_templates(lit):
    """按顺序取出模板表达式：${expr} 或 $name。返回 (segments, args)。segments 用 %N$s 占位。"""
    out=[]; args=[]; i=0; n=0
    while i < len(lit):
        if lit[i]=='\\' and i+1<len(lit):
            out.append(lit[i+1]); i+=2; continue
        if lit[i]=='$' and i+1<len(lit) and lit[i+1]=='{':
            # 找配对的 }
            depth=1; j=i+2
            while j<len(lit) and depth:
                if lit[j]=='{': depth+=1
                elif lit[j]=='}': depth-=1
                j+=1
            expr=lit[i+2:j-1]; n+=1; args.append(expr); out.append(f'%{n}$s'); i=j; continue
        if lit[i]=='$' and i+1<len(lit) and (lit[i+1].isalpha() or lit[i+1]=='_'):
            j=i+1
            while j<len(lit) and (lit[j].isalnum() or lit[j]=='_'): j+=1
            expr=lit[i+1:j]; n+=1; args.append(expr); out.append(f'%{n}$s'); i=j; continue
        out.append(lit[i]); i+=1
    return ''.join(out), args

def add_resources(entries):
    """entries: [(key, zh, en)] 写入两份手写资源。"""
    import re as _re
    for path,idx in [('app/src/main/res/values/strings.xml',1),('app/src/main/res/values-en/strings.xml',2)]:
        p=Path(path); txt=p.read_text()
        existing=set(_re.findall(r'<string name="([^"]+)"',txt)); ins=[]
        for e in entries:
            if e[0] in existing: continue
            ins.append(f'    <string name="{e[0]}">{esc(e[idx])}</string>')
        if ins:
            txt=txt.replace('</resources>','\n'.join(ins)+'\n</resources>')
            p.write_text(txt)
    print('resources updated:',len(entries))

def ensure_imports(s):
    if 'import com.geek.umbra.R\n' not in s:
        idx=s.find('import com.geek.umbra')
        if idx>=0: s=s[:idx]+'import com.geek.umbra.R\n'+s[idx:]
        else:
            m=re.search(r'package [\w.]+\n',s)
            s=s[:m.end()]+'\nimport com.geek.umbra.R\n'+s[m.end():]
    if 'import com.geek.umbra.app.uiStr\n' not in s:
        s=s.replace('import com.geek.umbra.R\n','import com.geek.umbra.R\nimport com.geek.umbra.app.uiStr\n',1)
    return s

# const-fix: uiStr 不是编译期常量，const val 要降级成 getter
def fix_consts(src):
    return re.sub(r'const val (\w+) = uiStr\(R\.string\.(\w+)\)', lambda m: f'val {m.group(1)}: String get() = uiStr(R.string.{m.group(2)})', src)

def main(table_path):
    spec=importlib.util.spec_from_file_location('table',table_path)
    mod=importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
    res_entries=[]
    for path,rows in mod.TABLES.items():
        p=Path(path); s=p.read_text()
        for lit,key,en in rows:
            zh,args=parse_templates(lit)
            res_entries.append((key,zh,en))
            call=f'uiStr(R.string.{key}' + (', '+', '.join(args) if args else '') + ')'
            # 源码里的字面量原样（带引号）替换；模板里的 $ 在源码中就是字面 $
            src_lit='"'+lit.replace('\\','\\\\')+'"'
            # 源码中的转义：提取时我们把 \" 存成了 \"，统一直接构造原始串匹配
            count=s.count(src_lit)
            if count==0:
                # 尝试未转义形式（简单情况）
                src_lit2='"'+lit+'"'
                count=s.count(src_lit2)
                if count==0:
                    print('NOTFOUND',path,key,lit[:40]); continue
                s=s.replace(src_lit2,call)
            else:
                s=s.replace(src_lit,call)
        s=ensure_imports(s)
        s=fix_consts(s)
        p.write_text(s)
        print('migrated',path,len(rows))
    add_resources(res_entries)

if __name__=='__main__':
    main(sys.argv[1])
