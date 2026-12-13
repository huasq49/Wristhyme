# SPDX-License-Identifier: AGPL-3.0-or-later
import hashlib
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile
from admin_releases import Releases
import test_packaging
import admin_gateway

class MaintenanceTests(unittest.TestCase):
    setUp=test_packaging.PackageTests.setUp
    def test_maintenance_project_and_filter(self):
        self.store.set_maintenance({'enabled':True,'message':'Updating','retry_after':120,'paths':['/api/search']})
        policy=json.loads((self.root/'policy/policy.json').read_text(encoding='utf-8'))
        self.assertTrue(policy['maintenance']['enabled'])
        answer=[]
        h=type('H',(),{'headers':{},'client_address':('8.8.8.8',1),'send_json':lambda self,*args:answer.append(args)})()
        with patch.object(admin_gateway,'policy',return_value=policy),patch.object(admin_gateway,'observe'):
            self.assertTrue(admin_gateway.before(h,'/api/search',{}))
            self.assertEqual(503,answer[-1][0])
            self.assertEqual('120',answer[-1][2]['Retry-After'])
            self.assertFalse(admin_gateway.before(h,'/api/health',{}))
            self.assertFalse(admin_gateway.before(h,'/api/lyric',{}))

    def test_maintenance_invalid_path(self):
        with self.assertRaises(ValueError):self.store.set_maintenance({'enabled':True,'paths':['/admin/api/login']})

class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.addCleanup(self.temp.cleanup)
        self.root=Path(self.temp.name)
        self.releases=Releases(self.root/'public',self.root/'private')

    def apk(self):
        buffer=io.BytesIO()
        with zipfile.ZipFile(buffer,'w') as z:z.writestr('AndroidManifest.xml','synthetic offline fixture')
        return buffer.getvalue()

    def upload(self,name,raw,sha=''):
        session=self.releases.begin({'filename':name,'size':len(raw),'sha256':sha})
        self.releases.chunk(session['upload_id'],0,raw)
        return self.releases.finish(session['upload_id'])

    def test_chunk_finish_publish_delete_protection(self):
        raw=self.apk();file=self.upload('Wristhyme-Phone-1.0.0.apk',raw)['file']
        self.assertEqual(hashlib.sha256(raw).hexdigest(),file['sha256'])
        if os.name!='nt':self.assertEqual(0o755,(self.root/'public').stat().st_mode&0o777)
        feed=self.releases.publish({'channel':'phone','filename':file['filename'],'versionName':'1.0.0','versionCode':1,'minSdk':23})['feed']
        self.assertEqual('cn.tolike.wristhyme.phone',feed['applicationId'])
        with self.assertRaises(ValueError):self.releases.delete(file['filename'])
        with self.assertRaises(ValueError):self.releases.publish({'channel':'phone','filename':file['filename'],'versionName':'1.0.0','versionCode':1})

    def test_bad_paths_extension_size(self):
        for name,size in [('../test.apk',5),('script.js',5),('test.apk',0),('test.apk',513*1048576)]:
            with self.assertRaises(ValueError):self.releases.begin({'filename':name,'size':size})

    def test_wrong_offset_hash_and_incomplete(self):
        session=self.releases.begin({'filename':'file.exe','size':4,'sha256':'a'*64})
        uid=session['upload_id']
        with self.assertRaises(ValueError):self.releases.chunk(uid,1,b'x')
        self.releases.chunk(uid,0,b'ab')
        with self.assertRaises(ValueError):self.releases.finish(uid)
        self.releases.chunk(uid,2,b'cd')
        with self.assertRaises(ValueError):self.releases.finish(uid)
        self.releases.cancel(uid)
        self.assertEqual([],list((self.root/'private').glob('*.part')))

    def test_invalid_apk_rejected(self):
        with self.assertRaises(ValueError):self.upload('bad.apk',b'not an apk')

    def test_duplicate_and_delete(self):
        self.upload('test.exe',b'synthetic file')
        with self.assertRaises(ValueError):self.releases.begin({'filename':'test.exe','size':3})
        self.releases.delete('test.exe')
        self.assertEqual([],self.releases.inventory()['files'])

    def test_cross_volume_rename_only_uses_target_volume(self):
        import admin_releases
        real_replace=admin_releases.os.replace
        def replace(source,dest):
            if Path(source).suffix=='.part':raise OSError('cross-device rename')
            return real_replace(source,dest)
        with patch.object(admin_releases.os,'replace',side_effect=replace):
            result=self.upload('cross.exe',b'cross-volume fixture')
        self.assertTrue(result['ok'])
