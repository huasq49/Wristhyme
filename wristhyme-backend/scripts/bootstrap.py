# SPDX-License-Identifier: AGPL-3.0-or-later
# Packaging/initialization additions: Wristhyme contributors, 2026-10-01.
"""One-time volume initialization. Refuses partial or pre-existing private config."""
import getpass
import hashlib
import json
import os
from pathlib import Path
import secrets
import sys

def initialize(base=None, password=None):
    paths = {name: Path(base) / name if base else Path('/' + name)
             for name in ('data', 'policy', 'managed', 'keys', 'upstream-data', 'releases')}
    config = paths['data'] / 'config.json'
    outputs = [config, paths['keys'] / 'admin-internal.json', paths['keys'] / 'ref-secret']
    if any(p.exists() for p in outputs):
        raise RuntimeError('Private configuration already exists. Refusing overwrite; use backup/restore instructions.')
    if password is None:
        password = getpass.getpass('New admin password (16-128 characters): ')
        if password != getpass.getpass('Confirm admin password: '):
            raise ValueError('Passwords differ')
    if not 16 <= len(password) <= 128:
        raise ValueError('Admin password must be 16-128 characters')
    salt = secrets.token_hex(16)
    internal = secrets.token_hex(32)
    data = {'username': 'admin', 'salt': salt,
            'password_hash': hashlib.scrypt(password.encode(), salt=bytes.fromhex(salt), n=16384, r=8, p=1).hex(),
            'internal_secret': internal}
    os.umask(0o077)
    for folder in paths.values():
        folder.mkdir(parents=True, exist_ok=True)
        folder.chmod(0o755 if folder==paths['releases'] else 0o750)
        if hasattr(os, 'chown') and os.geteuid() == 0:
            os.chown(folder, 1000, 1000)
    values = [json.dumps(data).encode(), json.dumps({'internal_secret': internal}).encode(), secrets.token_hex(32).encode()]
    for file, value in zip(outputs, values):
        with file.open('xb') as stream:
            stream.write(value)
        file.chmod(0o640)
        if hasattr(os, 'chown') and os.geteuid() == 0:
            os.chown(file, 1000, 1000)
    print('Initialized. Admin username: admin. Password is not printed or saved in plaintext.')

if __name__ == '__main__':
    initialize(sys.argv[1] if len(sys.argv) > 1 else None)
