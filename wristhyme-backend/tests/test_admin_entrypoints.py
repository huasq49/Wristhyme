# SPDX-License-Identifier: AGPL-3.0-or-later
from html.parser import HTMLParser
from pathlib import Path
import unittest

class Elements(HTMLParser):
    def __init__(self):
        super().__init__()
        self.by_id = {}
    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if 'id' in values:
            self.by_id[values['id']] = values

class AdminEntryPoints(unittest.TestCase):
    def test_add_import_controls_not_hidden(self):
        parser = Elements()
        parser.feed((Path(__file__).parents[1]/'admin/web/index.html').read_text(encoding='utf-8'))
        for key in ('jump-import','import-area','jump-source','source-editor'):
            self.assertNotIn('hidden',parser.by_id[key],key)
        self.assertIn('hidden',parser.by_id['panel'])
        for key in ('source-form','github-form','upload-form'):
            self.assertIn(key,parser.by_id)
