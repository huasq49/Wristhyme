# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/lyric_normalize.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Lossless timing adapter for square-tag karaoke -> enhanced LRC.
Leading adjacent timestamps remain repeat-line LRC; timestamps after text are words/end markers.
"""
import re
STAMP=re.compile(r'\[(\d{1,3}:\d{2}(?:[.:]\d{1,3})?)\]')
def normalize_lyric(raw):
    if not isinstance(raw,str):return ''
    raw=raw[:131072].lstrip('\ufeff').replace('\r\n','\n').replace('\r','\n')
    output=[]
    for line in raw.split('\n'):
        row=line.lstrip('\ufeff \t')
        tags=list(STAMP.finditer(row))
        if len(tags)<2 or tags[0].start()!=0:
            output.append(line);continue
        # There must be nonblank text before a later timestamp. Adjacent prefix
        # tags mean the same line repeats and must not become word markers.
        prefix=1
        while prefix<len(tags) and not row[tags[prefix-1].end():tags[prefix].start()].strip():prefix+=1
        if prefix==len(tags):output.append(line);continue
        if prefix!=1:
            # Ambiguous mixed repeat + karaoke: retain data for future adapters.
            output.append(line);continue
        first=tags[0]
        converted=STAMP.sub(lambda m:'<'+m.group(1)+'>',row)
        output.append(first.group(0)+converted)
    return '\n'.join(output)