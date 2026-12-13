# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/test_lyric_normalize.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
import unittest,re
from lyric_normalize import normalize_lyric
class NormalizerTests(unittest.TestCase):
 def test_square_words_no_sentence_duplication(self):
  raw='[00:00.00]测试[00:00.16]标题[00:00.32]\n[00:12.00]甲[00:12.30]乙[00:13.00]'
  got=normalize_lyric(raw)
  self.assertEqual('[00:00.00]<00:00.00>测试<00:00.16>标题<00:00.32>\n[00:12.00]<00:12.00>甲<00:12.30>乙<00:13.00>',got)
  self.assertEqual(2,len(re.findall(r'\[\d+:\d+\.\d+\]',got)))
 def test_repeated_line_tags_preserved(self):
  raw='[00:01][00:20]重复副歌';self.assertEqual(raw,normalize_lyric(raw))
 def test_plain_line_lrc_preserved(self):
  raw='[offset:200]\n[00:01]甲\n[00:02]乙';self.assertEqual(raw,normalize_lyric(raw))
 def test_end_marker_is_not_repeated_line(self):
  self.assertEqual('[00:01]<00:01>第一句<00:05>',normalize_lyric('[00:01]第一句[00:05]'))
 def test_enhanced_unchanged(self):
  raw='[00:01]<00:01>甲<00:02>乙';self.assertEqual(raw,normalize_lyric(raw))
 def test_whitespace_and_idempotence(self):
  raw='\ufeff [00:01]甲[00:02]乙\r\n[00:03]丙';got=normalize_lyric(raw);self.assertEqual(got,normalize_lyric(got));self.assertNotIn('\r',got)
 def test_adjacent_prefix_not_lost(self):
  raw='[00:01][00:10]甲[00:11]乙';self.assertEqual(raw,normalize_lyric(raw))
 def test_literal_brackets_preserved(self):
  raw='[00:01]hello [world]';self.assertEqual(raw,normalize_lyric(raw))
if __name__=='__main__':unittest.main(verbosity=2)