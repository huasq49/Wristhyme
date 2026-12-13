# SPDX-License-Identifier: AGPL-3.0-or-later
"""Publish corresponding source and a clean distributable ZIP, never private state."""
import hashlib
import json
from pathlib import Path
import zipfile
import shutil
import subprocess
import sys

ROOT=Path(__file__).resolve().parents[1]
ALLOWED={'gateway','admin','lx-runtime','scripts','tests','deploy','docs','vendor','licenses','plugins','public'}
ROOT_FILES={'README.md','LICENSE','THIRD_PARTY_NOTICES.md','CHANGELOG.md','VERIFICATION.md',
            'PROVENANCE.json','UPSTREAM_PROVENANCE.json','SOURCE_VERSIONS.json','compose.yaml',
            '.env.example','.dockerignore','.gitignore'}
PUBLIC_LIST=ROOT/'plugins/PUBLIC-SOURCES.txt'
PUBLIC_PLUGINS={'plugins/'+name for name in PUBLIC_LIST.read_text(encoding='utf-8').splitlines() if name}
SOURCE=ROOT/'public/downloads/backend-source.zip'
MANIFEST=ROOT/'MANIFEST.sha256'

def files():
    result=[]
    for file in ROOT.rglob('*'):
        if not file.is_file():continue
        relative=file.relative_to(ROOT)
        if file.is_symlink():raise RuntimeError('Source symlink not allowed: '+str(relative))
        if relative.parts[0] not in ALLOWED and str(relative) not in ROOT_FILES:continue
        if '__pycache__' in relative.parts or file.suffix in ('.pyc','.sqlite','.sqlite3','.db'):continue
        if file in (SOURCE,MANIFEST) or file.name=='.env':continue
        if relative.parts[0]=='plugins' and file.name not in ('README.md','PUBLIC-SOURCES.txt') and relative.as_posix() not in PUBLIC_PLUGINS:continue
        if relative.parts[:2]==('public','downloads') and file.name!='.gitkeep':continue
        if file.name in ('ref-secret','admin-internal.json','config.json','ssh-host-key.json'):raise RuntimeError('Private deployment file included')
        result.append(file)
    return sorted(result)

def archive(target, paths):
    with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
        for file in paths:
            z.write(file,'wristhyme-backend/'+str(file.relative_to(ROOT)).replace('\\','/'))
    with zipfile.ZipFile(target) as z:assert z.testzip() is None

if __name__=='__main__':
    subprocess.run([sys.executable,str(ROOT/'scripts/build_demo.py')],check=True)
    for name in ('LICENSE','THIRD_PARTY_NOTICES.md'):
        shutil.copy2(ROOT/name,ROOT/'public'/name)
    selected=files()
    MANIFEST.write_text(''.join(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+str(p.relative_to(ROOT)).replace('\\','/')+'\n' for p in selected),encoding='utf-8')
    SOURCE.parent.mkdir(parents=True,exist_ok=True)
    archive(SOURCE,[*selected,MANIFEST])
    output=ROOT.parent/'Wristhyme-Backend-OpenSource.zip'
    archive(output,[*selected,MANIFEST,SOURCE])
    sha=hashlib.sha256(output.read_bytes()).hexdigest()
    output.with_name(output.name+'.sha256').write_text(sha+'  '+output.name+'\n',encoding='ascii')
    print(json.dumps({'archive':str(output),'bytes':output.stat().st_size,'files':len(selected)+2,
                      'sha256':sha,'public_source_bytes':SOURCE.stat().st_size},indent=2))
