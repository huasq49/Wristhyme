# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/media_validation.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Validate audio without treating a non-zero byte range as a file header.

Unknown MIME on a continuation requires a bounded offset-zero probe of the same
resource. Never relabel HTML/JSON or ignore upstream status/Range metadata.
"""
import re

class InvalidAudio(ValueError):
    pass

_RANGE = re.compile(r'bytes (\d+)-(\d+)/(\d+|\*)')

def _range(response):
    raw = response.getheader('Content-Range', '')
    if response.status == 200:
        if raw:
            raise InvalidAudio('unexpected Content-Range on 200')
        return 0, None
    if response.status != 206:
        raise InvalidAudio('upstream HTTP %s' % response.status)
    match = _RANGE.fullmatch(raw)
    if not match:
        raise InvalidAudio('missing or invalid Content-Range')
    start, end = int(match[1]), int(match[2])
    total = None if match[3] == '*' else int(match[3])
    if end < start or (total is not None and end >= total):
        raise InvalidAudio('inconsistent Content-Range')
    length = response.getheader('Content-Length')
    if length is not None and (not length.isdigit() or int(length) != end-start+1):
        raise InvalidAudio('Content-Length differs from range')
    return start, total

def _kind(response, prefix, source, audio_mime):
    raw = response.getheader('Content-Type', '').split(';')[0].strip().lower()
    if raw.startswith('text/') or 'json' in raw or 'html' in raw:
        raise InvalidAudio('upstream returned text/JSON')
    if prefix.lstrip().startswith((b'<', b'{', b'[')):
        raise InvalidAudio('upstream returned an error document')
    # Do not infer an audio format solely from the platform name (e.g. soda).
    kind = audio_mime(raw, prefix, '')
    if not kind.startswith('audio/'):
        raise InvalidAudio('unrecognized audio content MIME='+raw[:80])
    return kind

def prepare_audio(response, source, audio_mime, probe):
    """Return (validated MIME, consumed prefix); caller must forward prefix once."""
    start, total = _range(response)
    if start == 0:
        prefix = response.read(512)
        if not prefix:
            raise InvalidAudio('empty audio response')
        return _kind(response, prefix, source, audio_mime), prefix
    raw = response.getheader('Content-Type', '').split(';')[0].strip().lower()
    if raw.startswith('text/') or any(t in raw for t in ('json','html','xml')):
        raise InvalidAudio('upstream returned text/JSON/XML')
    if audio_mime(raw, b'', '').startswith('audio/'):
        return _kind(response, b'', source, audio_mime), b''
    # Middle bytes need not resemble ID3/ftyp/fLaC. Inspect byte zero instead;
    # only 512 bytes are read, even if a server ignores Range and returns 200.
    with probe() as head:
        head_start, head_total = _range(head)
        if head_start != 0:
            raise InvalidAudio('audio probe did not start at zero')
        if head_total is None and head.status == 200:
            length = head.getheader('Content-Length', '')
            head_total = int(length) if length.isdigit() else None
        if total is not None and head_total is not None and total != head_total:
            raise InvalidAudio('audio resource length changed')
        for header in ('ETag', 'Last-Modified'):
            current, original = response.getheader(header), head.getheader(header)
            if current and original and current != original:
                raise InvalidAudio('audio resource validator changed')
        prefix = head.read(512)
        if not prefix:
            raise InvalidAudio('empty audio probe')
        kind = _kind(head, prefix, source, audio_mime)
    return kind, b''
