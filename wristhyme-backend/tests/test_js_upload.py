# SPDX-License-Identifier: AGPL-3.0-or-later
import unittest
from admin_import import validate_script, MAX_SCRIPT

class JavaScriptUpload(unittest.TestCase):
    def test_non_lx_javascript_accepted(self):
        for raw in (b'const source = {};', b'export default {};', b'module.exports = {};', b'// plain source file', b'/* @name Custom Source */\nconst test = 1;'):
            value = validate_script(raw, 'example.js')
            self.assertEqual(64,len(value['sha256']))

    def test_utf8_bom_and_non_ascii_filename(self):
        self.assertEqual('example',validate_script(b'\xef\xbb\xbfconst demo = 1;', 'example.js')['name'])

    def test_invalid_or_oversized_upload_rejected(self):
        for raw,name in ((b'', 'empty.js'),(b'a'*(MAX_SCRIPT+1),'large.js'),(b'\xff','bad.js'),(b'<html>','bad.js'),(b'a\x00b','bad.js'),(b'const x=1','../path.js'),(b'const x=1','source.txt')):
            with self.assertRaises(ValueError):validate_script(raw,name)
