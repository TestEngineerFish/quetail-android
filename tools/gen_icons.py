#!/usr/bin/env python3
"""从 iOS 的 QuetailIconPath.swift 生成 Android 的 QuetailIconPaths.kt。

为什么生成而不是手抄：图标 path 是设计稿里的 Lucide 近似图形，iOS 那份已经归一化成
只含 M/L/C/Z 的绝对坐标。两端读同一份数据，图标才不会各漂各的。
用法：python3 -I tools/gen_icons.py   （在 quetail-android 根目录运行；默认使用 ../quetail-ios，worktree 可用 QUETAIL_IOS=<iOS 仓路径> 指定）
"""
import os, re, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
# 开发用 worktree 不一定在 App/ 下，并排推不出 iOS 仓，所以留一个环境变量口子
override = os.environ.get("QUETAIL_IOS")
ios = pathlib.Path(override).resolve() if override else root.parent / "quetail-ios"
src = ios / "QuetailiOS/DesignSystem/QuetailIconPath.swift"
if not src.is_file():
    raise SystemExit(f"找不到 iOS 输入：{src}")
print(f"iOS input: {src}")
out = root / "app/src/main/java/com/geek/quetail/designsystem/QuetailIconPaths.kt"
items = re.findall(r'static let (\w+)\s*=\s*"([^"]+)"', src.read_text())
lines = [
    "// 自动生成，请勿手改 —— 来源 iOS DesignSystem/QuetailIconPath.swift，",
    "// 生成脚本 tools/gen_icons.py。viewBox 一律 0 0 24 24，只含 M/L/C/Z（个别手补的带 A）。",
    "package com.geek.quetail.designsystem",
    "",
    "/** 图标 path 表。名字取 Lucide 图形名，与 iOS 同名。 */",
    "object QuetailIconPaths {",
]
for name, d in items:
    lines.append(f'    const val {name} = "{d}"')
lines.append("}")
out.write_text("\n".join(lines) + "\n")
print(f"生成 {len(items)} 个图标 → {out.relative_to(root)}")
