# SPDX-License-Identifier: AGPL-3.0-or-later
"""Stopped-instance private volume backup/empty-target restore; never public source."""
import hashlib
import os
from pathlib import Path
import sys
import tarfile
import time

NAMES = ('data','policy','managed','keys','upstream-data','releases')

def digest(file):
    value=hashlib.sha256()
    with file.open('rb') as stream:
        for chunk in iter(lambda:stream.read(1048576),b''):value.update(chunk)
    return value.hexdigest()

def backup():
    root=Path('/backup');root.mkdir(parents=True,exist_ok=True)
    name='wristhyme-private-'+time.strftime('%Y%m%d-%H%M%S',time.gmtime())+'.tar.gz'
    file=root/name
    with file.open('xb') as stream:
        with tarfile.open(fileobj=stream,mode='w:gz') as archive:
            for name in NAMES:
                source=Path('/'+name)
                for item in [source,*source.rglob('*')]:
                    if item.is_symlink():raise RuntimeError('Symlink not accepted in private state')
                archive.add(source,arcname=name)
    file.chmod(0o600)
    checksum=digest(file)
    (root/(file.name+'.sha256')).write_text(checksum+'  '+file.name+'\n')
    print('Private backup created: '+file.name+'; contains secrets/user statistics. Encrypt and protect it.')

def restore(name):
    if Path(name).name!=name:raise ValueError('Use a backup basename, not an arbitrary path')
    file=Path('/backup')/name
    expected=(file.with_name(file.name+'.sha256')).read_text().split()[0]
    if digest(file)!=expected:raise ValueError('Backup checksum mismatch')
    for name in NAMES:
        if any(Path('/'+name).iterdir()):raise RuntimeError('Restore targets must be empty. Refusing overwrite.')
    with tarfile.open(file,'r:gz') as archive:
        members=archive.getmembers()
        for entry in members:
            parts=Path(entry.name).parts
            if not parts or parts[0] not in NAMES or '..' in parts or Path(entry.name).is_absolute():raise ValueError('Invalid archive path')
            if not (entry.isfile() or entry.isdir()):raise ValueError('Only regular files/directories may be restored')
            target=(Path('/')/entry.name).resolve()
            if not target.is_relative_to(Path('/'+parts[0])):raise ValueError('Archive path escaped volume')
        archive.extractall('/',members=members)
    print('Restored to empty volumes. Start services and verify privately.')

if __name__=='__main__':
    os.umask(0o077)
    if sys.argv[1:] == ['backup']:backup()
    elif len(sys.argv)==3 and sys.argv[1]=='restore':restore(sys.argv[2])
    else:raise SystemExit('Usage: backup.py backup | backup.py restore BASENAME.tar.gz')
