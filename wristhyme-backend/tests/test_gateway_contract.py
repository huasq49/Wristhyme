# SPDX-License-Identifier: AGPL-3.0-or-later
import importlib
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

class GatewayContracts(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp=tempfile.TemporaryDirectory()
        cls.secret=Path(cls.tmp.name)/'ref-secret'
        cls.secret.write_text('only-offline-tests-reference-key')
        with patch.dict(os.environ,{'WATCH_REF_SECRET_FILE':str(cls.secret)}):
            cls.server=importlib.import_module('server')

    @classmethod
    def tearDownClass(cls):cls.tmp.cleanup()

    def song(self):
        return {'id':'123456','source':'netease','name':'Sample','artist':'Artist','album':'Album','duration':'240','extra':'{}','original':False,'cover':''}

    def test_ref_restore_and_signature(self):
        with patch.object(self.server.admin_gateway,'source_enabled',return_value=True):
            token=self.server.sign_song(self.song())
            self.assertEqual(self.song(),self.server.restore_song(token))
            self.assertIsNone(self.server.restore_song(token+'x'))

    def test_ref_cannot_restore_disabled_platform(self):
        with patch.object(self.server.admin_gateway,'source_enabled',return_value=False):
            self.assertIsNone(self.server.restore_song(self.server.sign_song(self.song())))

    def test_search_signal_not_identity(self):
        with patch.object(self.server.admin_gateway,'source_enabled',return_value=True):
            a=self.server.remember(self.song())
            b=self.server.remember(dict(self.song(),search_signals={'policy':'offline'}))
            self.assertEqual(a['key'],b['key'])
            self.assertEqual(a['ref'],b['ref'])
            self.assertEqual({'policy':'offline'},b['search_signals'])

    def test_playlist_link_no_arbitrary_proxy(self):
        self.assertEqual(('netease','123'),self.server.playlist_from_link('https://music.163.com/#/playlist?id=123'))
        for url in ('http://localhost/playlist?id=123','https://evil.example/playlist?id=123','https://user:password@music.163.com/playlist?id=123'):
            self.assertIsNone(self.server.playlist_from_link(url))

    def test_catalog_page_sizes(self):
        from netease_catalog import parse_catalog
        data={'code':200,'result':{'songs':[],'songCount':50}}
        for size in (10,20):
            result=parse_catalog(data,page=2,query='sample',page_size=size)
            self.assertEqual(size,result['page_size'])
            self.assertTrue(result['has_more'])
        with self.assertRaises(ValueError):parse_catalog(data,page_size=100)

    def test_unknown_popularity_not_invented(self):
        from netease_signals import extract_signals
        data=extract_signals({'name':'Sample','ar':[{'name':'Artist'}]},0)
        self.assertEqual('unknown',data['popularity']['status'])
        self.assertIsNone(data['popularity']['value'])
        self.assertEqual('unknown',data['original_recording']['status'])

    def test_media_not_json(self):
        from media_validation import prepare_audio,InvalidAudio
        class Response:
            status=200
            def getheader(self,name,default=None):return {'Content-Type':'application/json'}.get(name,default)
            def read(self,n):return b'{"error":"not audio"}'
        with self.assertRaises(InvalidAudio):prepare_audio(Response(),'qq',self.server.audio_mime,lambda:None)
