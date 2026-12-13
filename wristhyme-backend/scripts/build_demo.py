# SPDX-License-Identifier: AGPL-3.0-or-later
"""Generate a static demo from the real console; never copies configuration or secrets."""
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / 'admin/web'
target = ROOT / 'public/admin'
target.mkdir(parents=True, exist_ok=True)
for name in ('index.html','app.js','i18n.js','demo.js','style.css'):
    if name == 'index.html':
        text = (source / name).read_text(encoding='utf-8')
        assert '<html lang="zh-CN">' in text
        text = text.replace('<html lang="zh-CN">','<html lang="zh-CN" data-demo="true">',1)
        (target / name).write_text(text,encoding='utf-8')
    else:
        shutil.copy2(source/name,target/name)
print('Generated isolated, static demo administration. No server authentication changes.')
