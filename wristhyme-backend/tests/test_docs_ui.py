# SPDX-License-Identifier: AGPL-3.0-or-later
from html.parser import HTMLParser
import json
from pathlib import Path
import unittest

class Page(HTMLParser):
    def __init__(self):
        super().__init__()
        self.ids=[]
        self.hashes=[]
        self.assets=[]
    def handle_starttag(self,tag,attrs):
        values=dict(attrs)
        if values.get('id'):self.ids.append(values['id'])
        if tag=='a' and values.get('href','').startswith('#'):self.hashes.append(values['href'][1:])
        if tag in ('img','script') and values.get('src'):self.assets.append(values['src'])

class DocumentationUI(unittest.TestCase):
    def test_static_pages_anchors_assets(self):
        public=Path(__file__).parents[1]/'public'
        for file in (public/'docs/api').glob('*.html'):
            page=Page();page.feed(file.read_text(encoding='utf-8'))
            self.assertEqual(len(page.ids),len(set(page.ids)),file.name)
            for anchor in page.hashes:self.assertIn(anchor,page.ids,file.name)
            for asset in page.assets:
                target=public/asset.lstrip('/') if asset.startswith('/') else file.parent/asset
                self.assertTrue(target.is_file(),str(target))
            self.assertIn('search-dialog',page.ids)
            self.assertIn('menu-toggle',page.ids)

    def test_search_index_anchors(self):
        folder=Path(__file__).parents[1]/'public/docs/api'
        for entry in json.loads((folder/'search-index.json').read_text(encoding='utf-8')):
            filename,anchor=entry['url'].split('#')
            self.assertIn('id="'+anchor+'"',(folder/filename).read_text(encoding='utf-8'))

    def test_example_site_not_public_api(self):
        root=Path(__file__).parents[1]
        config=(root/'deploy/Caddyfile.api-ad').read_text(encoding='utf-8')
        self.assertIn('demo_api_disabled',config)
        self.assertNotIn('reverse_proxy 127.0.0.1:28766',config)
        self.assertFalse(json.loads((root/'public/demo-status.json').read_text(encoding='utf-8'))['public_api_enabled'])
