# SPDX-License-Identifier: AGPL-3.0-or-later; Wristhyme contributors.
"""Bounded chunk uploads and explicit release publication; never executes artifacts."""
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import threading
import time
import zipfile

MAX_FILE = 512 * 1024 * 1024
CHUNK = 4 * 1024 * 1024
EXTENSIONS = {'.apk', '.ipa', '.zip', '.exe', '.msi', '.dmg', '.deb', '.rpm', '.appimage'}

def atomic_json(path, data):
    tmp = path.with_name(path.name + '.tmp')
    tmp.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding='utf-8')
    tmp.chmod(0o644)
    os.replace(tmp, path)

class Releases:
    def __init__(self, public, private):
        self.public = Path(public)
        self.private = Path(private)
        self.lock = threading.RLock()
        for directory in (self.public, self.private):
            directory.mkdir(parents=True, exist_ok=True)
        self.public.chmod(0o755)
        self.private.chmod(0o700)
        self.manifest = self.public / 'manifest.json'

    def inventory(self):
        if not self.manifest.exists():
            return {'files': [], 'feeds': {}}
        data = json.loads(self.manifest.read_text(encoding='utf-8'))
        if not isinstance(data.get('files'), list) or not isinstance(data.get('feeds'), dict):
            raise ValueError('Invalid release manifest')
        return data

    def _id(self, uid):
        if not isinstance(uid, str) or not re.fullmatch('[a-f0-9]{32}', uid):
            raise ValueError('Invalid upload ID')
        return self.private / (uid + '.json'), self.private / (uid + '.part')

    def cleanup(self):
        for file in self.private.glob('*.json'):
            if file.stat().st_mtime < time.time() - 86400:
                uid = file.stem
                meta, partial = self._id(uid)
                partial.unlink(missing_ok=True)
                meta.unlink(missing_ok=True)

    def begin(self, data):
        name = data.get('filename', '')
        size = data.get('size')
        expected = data.get('sha256', '')
        if not isinstance(name, str) or not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_.-]{0,159}', name):
            raise ValueError('Use an ASCII filename without paths (1-160 characters)')
        if Path(name).suffix.lower() not in EXTENSIONS:
            raise ValueError('Unsupported release file extension')
        if name.lower()=='backend-source.zip':raise ValueError('This filename is reserved for corresponding source')
        if isinstance(size, bool) or not isinstance(size, int) or not 1 <= size <= MAX_FILE:
            raise ValueError('File must be 1 byte to 512 MiB')
        if expected and (not isinstance(expected, str) or not re.fullmatch('[a-fA-F0-9]{64}', expected)):
            raise ValueError('Invalid expected SHA256')
        with self.lock:
            self.cleanup()
            if shutil.disk_usage(self.private).free < size+128*1024*1024:raise ValueError('Insufficient upload storage')
            if len(list(self.private.glob('*.json'))) >= 4:
                raise ValueError('At most four unfinished uploads')
            if self.public.joinpath(name).exists():
                raise ValueError('Filename already exists; use a new versioned filename')
            if len(self.inventory()['files']) >= 100:
                raise ValueError('At most 100 release artifacts')
            uid = secrets.token_hex(16)
            meta, partial = self._id(uid)
            partial.touch(mode=0o600, exist_ok=False)
            atomic_json(meta, {'filename': name, 'size': size, 'sha256': expected.lower(), 'created': int(time.time())})
            meta.chmod(0o600)
        return {'upload_id': uid, 'chunk_size': CHUNK, 'offset': 0}

    def chunk(self, uid, offset, raw):
        meta, partial = self._id(uid)
        with self.lock:
            if not meta.is_file() or not partial.is_file():
                raise ValueError('Upload does not exist or expired')
            data = json.loads(meta.read_text())
            if not isinstance(offset, int) or offset != partial.stat().st_size:
                raise ValueError('Offset mismatch; restart or cancel the upload')
            if not 1 <= len(raw) <= CHUNK or offset + len(raw) > data['size']:
                raise ValueError('Invalid chunk size')
            with partial.open('ab') as stream:
                stream.write(raw)
            os.utime(meta, None)
            return {'offset': offset + len(raw)}

    def cancel(self, uid):
        meta, partial = self._id(uid)
        with self.lock:
            partial.unlink(missing_ok=True)
            meta.unlink(missing_ok=True)
        return {'ok': True}

    def finish(self, uid):
        meta, partial = self._id(uid)
        with self.lock:
            data = json.loads(meta.read_text())
            if partial.stat().st_size != data['size']:
                raise ValueError('Upload is incomplete')
            digest = hashlib.sha256()
            with partial.open('rb') as stream:
                for block in iter(lambda: stream.read(1024 * 1024), b''):
                    digest.update(block)
            sha = digest.hexdigest()
            if data['sha256'] and sha != data['sha256']:
                raise ValueError('SHA256 mismatch; cancel and upload again')
            name = data['filename']
            if name.lower().endswith(('.apk', '.ipa', '.zip')):
                if not zipfile.is_zipfile(partial):
                    raise ValueError('Invalid ZIP/APK/IPA container')
                with zipfile.ZipFile(partial) as archive:
                    if name.lower().endswith('.apk') and 'AndroidManifest.xml' not in archive.namelist():
                        raise ValueError('APK is missing AndroidManifest.xml')
            dest = self.public / name
            if dest.exists():
                raise ValueError('Filename already exists')
            inventory = self.inventory()
            if len(inventory['files'])>=100:raise ValueError('At most 100 release artifacts')
            if shutil.disk_usage(self.public).free < data['size']+128*1024*1024:raise ValueError('Insufficient release storage')
            row = {'filename': name, 'size': data['size'], 'sha256': sha,
                   'uploaded_at': int(time.time()), 'url': '/downloads/' + name}
            staged = self.public / ('.upload-' + uid)
            try:
                with partial.open('rb') as source, staged.open('xb') as target:
                    shutil.copyfileobj(source, target, 1024 * 1024)
                    target.flush()
                    os.fsync(target.fileno())
                staged.chmod(0o644)
                os.replace(staged, dest)
            finally:
                staged.unlink(missing_ok=True)
            try:
                inventory['files'].insert(0, row)
                atomic_json(self.manifest, inventory)
            except Exception:
                dest.unlink(missing_ok=True)
                raise
            partial.unlink()
            meta.unlink()
        return {'ok': True, 'file': row, 'validation': 'Content hash/container checks only; not a signature or security audit'}

    def publish(self, data):
        channel = data.get('channel')
        if channel not in ('phone', 'watch', 'desktop', 'ios'):
            raise ValueError('Invalid release channel')
        name = data.get('filename')
        version = data.get('versionName')
        code = data.get('versionCode')
        notes = data.get('notes', '')
        if not isinstance(version, str) or not re.fullmatch(r'\d+\.\d+\.\d+', version):
            raise ValueError('Use a semantic version, e.g. 1.0.0')
        if isinstance(code, bool) or not isinstance(code, int) or code < 1:
            raise ValueError('Invalid versionCode')
        if not isinstance(notes, str) or len(notes) > 4000:
            raise ValueError('Release notes exceed 4000 characters')
        with self.lock:
            inventory = self.inventory()
            row = next((r for r in inventory['files'] if r['filename'] == name), None)
            if not row or not (self.public / name).is_file():
                raise ValueError('Select an uploaded artifact')
            if channel=='ios' and Path(name).suffix.lower()!='.ipa':raise ValueError('iOS channel requires an IPA artifact')
            if channel=='desktop' and Path(name).suffix.lower() not in {'.zip','.exe','.msi','.dmg','.deb','.rpm','.appimage'}:raise ValueError('Invalid desktop artifact')
            previous = inventory['feeds'].get(channel)
            if previous and code <= previous['versionCode']:
                raise ValueError('versionCode must increase; rollback is a separate controlled operation')
            feed = {'versionCode': code, 'versionName': version, 'sha256': row['sha256'],
                    'url': row['url'], 'notes': notes, 'published_at': int(time.time())}
            if channel in ('phone', 'watch'):
                prefix = 'Wristhyme-Phone' if channel == 'phone' else 'Wristhyme'
                if name != prefix + '-' + version + '.apk':
                    raise ValueError('Android artifact filename does not match channel/version')
                minimum = data.get('minSdk', 23)
                if isinstance(minimum, bool) or not isinstance(minimum, int) or not 23 <= minimum <= 100:
                    raise ValueError('Invalid minSdk')
                package = 'cn.tolike.wristhyme.phone' if channel == 'phone' else 'cn.tolike.wristhyme'
                feed.update(applicationId=package, minSdk=minimum,
                            apkUrl=row['url'])
            inventory['feeds'][channel] = feed
            atomic_json(self.manifest, inventory)
        return {'ok': True, 'feed': feed}

    def delete(self, name):
        with self.lock:
            inventory = self.inventory()
            row = next((r for r in inventory['files'] if r['filename'] == name), None)
            if not row:
                raise ValueError('File does not exist')
            if any(feed.get('url') == row['url'] for feed in inventory['feeds'].values()):
                raise ValueError('Cannot delete a published artifact')
            inventory['files'] = [r for r in inventory['files'] if r['filename'] != name]
            atomic_json(self.manifest, inventory)
            (self.public / name).unlink(missing_ok=True)
        return {'ok': True}
