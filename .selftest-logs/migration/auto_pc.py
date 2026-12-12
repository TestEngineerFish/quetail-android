#!/usr/bin/env python3
# 用 PC 仓官方中英对照批量迁移：扫 kotlin 文件里的中文字面量，在 PC zh-CN.json 里找逐字相同的值，
# 命中就用 PC 的英文。PC 模板 {{x}} 按顺序转 %N$s（apply.py 会把 kotlin 模板表达式按序填进参数）。
import json,re,sys,hashlib
zh=json.load(open('/Users/sam/Documents/SourceTree/Geek/UmbraPC/src/i18n/locales/zh-CN.json'))
en=json.load(open('/Users/sam/Documents/SourceTree/Geek/UmbraPC/src/i18n/locales/en.json'))

# 全量 zh值 → (en值, 键)
flat={}
def walk(zd,ed,prefix):
    for k,v in zd.items():
        key=f'{prefix}.{k}' if prefix else k
        if isinstance(v,dict):
            walk(v,ed.get(k,{}) if isinstance(ed.get(k),dict) else {},key)
        elif isinstance(v,str) and re.search(r'[一-鿿]',v):
            ev=ed.get(k) if isinstance(ed,dict) else None
            if isinstance(ev,str): flat.setdefault(v,(ev,key))
walk(zh,en,'')

def norm(s):
    s=re.sub(r'\$\{[^}]*\}','{}',s)
    s=re.sub(r'\$\w+','{}',s)
    return s

# 预建 norm 索引（PC 模板 {{x}} 也统一成 {}）
def normpc(s):
    s=re.sub(r'\{\{\w+\}\}','{}',s)
    return s
idx={}
for z,(e,k) in flat.items():
    idx.setdefault(normpc(z),[]).append((z,e,k))

def convert_en(en_text):
    idxn=[0]
    def rep(m):
        idxn[0]+=1
        return f'%{idxn[0]}$s'
    return re.sub(r'\{\{\w+\}\}',rep,en_text)

def scan_file(path):
    src=open(path).read()
    rows=[];miss=[]
    seen=set()
    for m in re.finditer(r'"([^"\n]*[一-鿿][^"\n]*)"',src):
        lit=m.group(1)
        if lit in seen: continue
        seen.add(lit)
        nl=norm(lit)
        cands=idx.get(nl)
        if cands:
            z,e,k=cands[0]
            rows.append((lit,k.replace('.','_'),convert_en(e)))
        else:
            miss.append(lit)
    return rows,miss

if __name__=='__main__':
    files=sys.argv[1:]
    allmiss={}
    out={}
    for f in files:
        rows,miss=scan_file(f)
        if rows: out[f]=rows
        if miss: allmiss[f]=miss
    # 写迁移表
    with open('.selftest-logs/migration/t_auto_pc.py','w') as fo:
        fo.write('TABLES={\n')
        for f,rows in out.items():
            fo.write(f'{f!r}:[\n')
            for lit,k,e in rows:
                fo.write(f'({lit!r},{k!r},{e!r}),\n')
            fo.write('],\n')
        fo.write('}\n')
    nm=sum(len(v) for v in allmiss.values())
    nh=sum(len(v) for v in out.values())
    print(f'hit {nh} miss {nm}')
    for f,ms in allmiss.items():
        print('MISSFILE',f,len(ms))
