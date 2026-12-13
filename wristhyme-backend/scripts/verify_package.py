# SPDX-License-Identifier: AGPL-3.0-or-later
"""Validate local documentation and source inventory without contacting the network."""
import ast
import json
from pathlib import Path
import re
import sys
import zipfile
from package import PUBLIC_PLUGINS

ROOT=Path(__file__).resolve().parents[1]
links=0
for file in [ROOT/'README.md',*(ROOT/'docs').rglob('*.md')]:
    text=file.read_text(encoding='utf-8')
    assert len(re.findall(r'^```',text,re.M))%2==0, str(file)+' unclosed code fence'
    for target in re.findall(r'\[[^\]]*\]\(([^)]+)\)',text):
        if re.match(r'^[a-z]+://',target) or target.startswith('#'):continue
        assert (file.parent/target.split('#')[0]).exists(),str(file)+' missing link '+target
        links+=1
for folder in ('gateway','admin','lx-runtime','scripts','tests'):
    for file in (ROOT/folder).glob('*.py'):
        ast.parse(file.read_text(encoding='utf-8'),filename=str(file))
for folder in ('gateway','admin','lx-runtime'):
    for file in (ROOT/folder).rglob('*'):
        if file.suffix in ('.py','.js','.css','.html','.go'):
            assert 'SPDX-License-Identifier' in file.read_text(encoding='utf-8'),str(file)+' lacks attribution header'
for file in (ROOT/'licenses').rglob('*.json'):json.loads(file.read_text(encoding='utf-8'))
for name in ('LICENSE','vendor/go-music-dl/LICENSE','vendor/music-lib/LICENSE','vendor/quickjs-python/LICENSE'):
    assert (ROOT/name).is_file(),name
assert (ROOT/'LICENSE').read_bytes()==(ROOT/'vendor/go-music-dl/LICENSE').read_bytes()
assert not (ROOT/'.env').exists(), 'Do not package live environment'
for relative in PUBLIC_PLUGINS:
    script=ROOT/relative
    assert script.parent == ROOT/'plugins' and script.suffix == '.js' and script.is_file(), relative
    assert script.stat().st_size < 512 * 1024, relative
assert len(PUBLIC_PLUGINS)==12
deps=json.loads((ROOT/'licenses/GO_DEPENDENCIES.json').read_text())
assert all(row['notices'] for row in deps),'Missing dependency notice'
assert all(row.get('gosum_verified') for row in deps),'Unverified dependency zip hash'
print(json.dumps({'status':'passed','local_links':links,'dependencies_with_original_notices':len(deps),
                  'network_requests':0},indent=2))
