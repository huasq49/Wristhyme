# SPDX-License-Identifier: AGPL-3.0-or-later
import importlib
import json
from pathlib import Path
import socket
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from unittest.mock import patch

import admin_server
import admin_gateway
from admin_store import Store
from admin_import import import_script
import bootstrap
from admin_releases import Releases
from safenet import target

class PackageTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.password = 'test-only-long-random-password'
        bootstrap.initialize(self.root, self.password)
        self.originals = self.root / 'originals'
        self.originals.mkdir()
        self.store = Store(self.root/'data', self.root/'policy', self.root/'managed', self.originals)

    def test_bootstrap_refuses_overwrite(self):
        original = (self.root/'keys/ref-secret').read_bytes()
        with self.assertRaises(RuntimeError):bootstrap.initialize(self.root, self.password)
        self.assertEqual(original, (self.root/'keys/ref-secret').read_bytes())

    def test_secrets_consistent_no_plaintext_password(self):
        cfg = json.loads((self.root/'data/config.json').read_text())
        key = json.loads((self.root/'keys/admin-internal.json').read_text())
        self.assertEqual(cfg['internal_secret'], key['internal_secret'])
        self.assertNotIn(self.password, json.dumps(cfg))
        self.assertEqual(64, len((self.root/'keys/ref-secret').read_text()))

    def test_empty_plugins_and_no_default(self):
        catalog = self.store.listing()
        self.assertEqual([], catalog['plugins'])
        self.assertEqual('', catalog['effective_default_plugin'])

    def test_default_plugin_disable_reenable(self):
        ids = []
        for name in ['one', 'two']:
            data = import_script(self.store, ('lx.on(lx.EVENT_NAMES.request,()=>"'+name+'");').encode(), name+'.js', 'local-upload')
            self.store.edit_plugin({'id':data['id'], 'name':name, 'enabled':True, 'trust':True})
            ids.append(data['id'])
        self.store.set_default_plugin({'id':ids[0]})
        self.store.edit_plugin({'id':ids[0], 'name':'one', 'enabled':False})
        self.assertEqual(ids[1], self.store.listing()['effective_default_plugin'])
        self.store.edit_plugin({'id':ids[0], 'name':'one', 'enabled':True, 'trust':True})
        self.assertEqual(ids[0], self.store.listing()['effective_default_plugin'])

    def test_proxy_configuration_not_arbitrary(self):
        for peer, expected in [('172.30.86.10','1.1.1.1'), ('8.8.8.8','8.8.8.8')]:
            handler = type('H', (), {'client_address':(peer,1), 'headers':{'X-Real-IP':'1.1.1.1'}})()
            self.assertEqual(expected, admin_server.client_ip(handler))
            self.assertEqual(expected, admin_gateway.real_ip(handler))

    def test_public_self_ip_denied(self):
        import safenet
        with patch.object(safenet, 'DENIED', {'8.8.8.8'}), patch('socket.getaddrinfo', return_value=[(2,1,6,'',('8.8.8.8',443))]):
            with self.assertRaises(ValueError):target('https://example.com')

    def test_user_optout_not_unban(self):
        token = self.store.device_token()
        uid = self.store.verify_device(token)
        self.store.record([{'ip':'192.0.2.10','device':uid}])
        self.store.ban({'kind':'device','target':uid,'hours':0})
        self.store.optout(uid)
        self.store.record([{'ip':'192.0.2.10','device':uid}])
        self.assertEqual([], self.store.dashboard()['devices'])
        self.assertTrue(self.store.banned('192.0.2.10',uid))

    def test_real_admin_http_origin_cookie_csrf(self):
        admin_server.STORE = self.store
        admin_server.RELEASES = Releases(self.root/'releases',self.root/'uploads')
        admin_server.RATE = admin_server.Rate()
        server = admin_server.ThreadingHTTPServer(('127.0.0.1',0),admin_server.Handler)
        worker = threading.Thread(target=server.serve_forever,daemon=True)
        worker.start()
        self.addCleanup(server.server_close)
        self.addCleanup(worker.join,2)
        self.addCleanup(server.shutdown)
        base = 'http://127.0.0.1:'+str(server.server_port)
        def request(route, body=None, headers=None):
            data = None if body is None else json.dumps(body).encode()
            req = urllib.request.Request(base+route,data=data,headers={'Content-Type':'application/json',**(headers or {})})
            try:
                with urllib.request.urlopen(req,timeout=3) as r:return r.status,json.loads(r.read()),r.headers
            except urllib.error.HTTPError as e:return e.code,json.loads(e.read()),e.headers
        body = {'username':'admin','password':self.password}
        self.assertEqual(403,request('/admin/api/login',body)[0])
        code, payload, headers = request('/admin/api/login',body,{'Origin':admin_server.ORIGIN})
        self.assertEqual(200,code)
        cookie = headers['Set-Cookie'].split(';')[0]
        self.assertIn('Secure',headers['Set-Cookie'])
        self.assertEqual(401,request('/admin/api/catalog')[0])
        self.assertEqual(200,request('/admin/api/catalog',headers={'Cookie':cookie})[0])
        write = {'Cookie':cookie,'Origin':admin_server.ORIGIN}
        self.assertEqual(403,request('/admin/api/default-plugin',{'id':''},write)[0])
        write['X-CSRF-Token'] = payload['csrf']
        code,begin,_=request('/admin/api/releases/begin',{'filename':'sample.exe','size':4},write)
        self.assertEqual(200,code)
        self.assertEqual(200,request('/admin/api/releases/cancel',{'upload_id':begin['upload_id']},write)[0])
        self.assertEqual(200,request('/admin/api/default-plugin',{'id':''},write)[0])
        self.assertEqual(200,request('/admin/api/logout',{},write)[0])
        self.assertEqual(401,request('/admin/api/session',headers={'Cookie':cookie})[0])

    def test_catalog_source_revision(self):
        self.store.save_source({'id':'custom_demo','name':'Demo','backend':'qq','plugin':'','enabled':True})
        self.assertIn('custom_demo',[x['id'] for x in self.store.listing()['sources']])
        self.store.save_source({'id':'qq','name':'QQ','backend':'qq','plugin':'','enabled':False})
        row = next(x for x in self.store.listing()['sources'] if x['id']=='qq')
        self.assertFalse(row['enabled'])
