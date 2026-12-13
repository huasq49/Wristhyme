# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/plugin_registry.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Fail-closed, hash-bound registry; original scripts stay read-only and unchanged."""
from pathlib import Path
import json,hashlib,re,threading,os
ROOT=Path(os.getenv('MANAGED_DIR','/runtime/managed'));ORIGINAL=Path(os.getenv('ORIGINALS_DIR','/sources'))
LOCK=threading.Lock();STAMP=None;ITEMS=[]


def rows():
    global STAMP,ITEMS
    path=ROOT/'registry.json';stat=path.stat();stamp=(stat.st_mtime_ns,stat.st_size)
    with LOCK:
        if stamp!=STAMP:
            data=json.loads(path.read_text())
            if data.get('schema')!=1 or not isinstance(data.get('plugins'),list) or len(data['plugins'])>100:raise ValueError('Registry invalid')
            result=[]
            for item in data['plugins']:
                if not isinstance(item,dict) or not re.fullmatch('[a-f0-9]{64}',str(item.get('sha256',''))) or item.get('id')!=item['sha256'][:16]:raise ValueError('Registry entry invalid')
                name=item.get('filename','')
                if not isinstance(name,str) or Path(name).name!=name or '/' in name or '\\' in name or not name.endswith('.js'):raise ValueError('Invalid script path')
                result.append(item)
            ITEMS=result;STAMP=stamp
        return list(ITEMS)


def catalog():
    return [{'id':r['id'],'name':r['name'],'version':r['version'],'sha256':r['sha256'],'imported':True} for r in rows() if r['enabled']]


def load_script(uid):
    item=next((r for r in rows() if r['id']==uid and r['enabled']),None)
    if not item:raise ValueError('Unknown or disabled plugin')
    path=(ROOT if item['managed'] else ORIGINAL)/item['filename']
    if path.is_symlink() or not path.is_file() or not 1<=path.stat().st_size<=2*1024*1024:raise ValueError('Invalid script')
    raw=path.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=item['sha256']:raise ValueError('Script hash mismatch')
    return raw.decode('utf-8-sig'),item['name']
