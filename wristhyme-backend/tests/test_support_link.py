# SPDX-License-Identifier: AGPL-3.0-or-later
from html.parser import HTMLParser
from pathlib import Path
import unittest

URL = 'https://afdian.com/a/miaomiaoAssistant'

class Links(HTMLParser):
    def __init__(self):
        super().__init__()
        self.support = []

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        if tag == 'a' and values.get('href') == URL:
            self.support.append(values)

class SupportLinkTests(unittest.TestCase):
    def test_support_links_and_external_link_protection(self):
        root = Path(__file__).resolve().parents[1]
        files = [root/'public/index.html', root/'admin/web/index.html',
                 root/'public/admin/index.html', *(root/'public/docs/api').glob('*.html')]
        for file in files:
            parser = Links()
            parser.feed(file.read_text(encoding='utf-8'))
            self.assertEqual(1, len(parser.support), file.name)
            link = parser.support[0]
            self.assertEqual('_blank', link['target'])
            self.assertIn('noopener', link['rel'].split())
            self.assertIn('noreferrer', link['rel'].split())
