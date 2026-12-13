# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/netease_signals.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Search metadata only. No network, entitlement, singer, or recording inference."""
import re
import unicodedata

POLICY = 'netease-signals-221'


def norm(value):
    return ' '.join(unicodedata.normalize('NFKC', value if isinstance(value, str) else '').casefold().split())


# ASCII boundaries also recognise Live版 / DJ版 without matching olive / discover.
PATTERNS = {
    'live': re.compile(r'现场|(?<![a-z])live(?![a-z])', re.I),
    'cover': re.compile(r'翻唱|翻自|(?<![a-z])cover(?![a-z])', re.I),
    'remix': re.compile(r'混音|(?<![a-z])(?:remix|dj)(?![a-z])', re.I),
    'instrumental': re.compile(r'伴奏|纯音乐|(?<![a-z])(?:instrumental|karaoke)(?![a-z])', re.I),
    'piano': re.compile(r'钢琴|(?<![a-z])piano(?![a-z])', re.I),
    'sped_up': re.compile(r'加速|(?<![a-z])sped[ -]?up(?![a-z])', re.I),
    'slowed': re.compile(r'减速|降速|(?<![a-z])slowed(?![a-z])', re.I),
    'acoustic': re.compile(r'不插电|(?<![a-z])acoustic(?![a-z])', re.I),
    'remaster': re.compile(r'重制|重录|(?<![a-z])(?:remaster(?:ed)?|re-record(?:ed)?)(?![a-z])', re.I),
    'interlude': re.compile(r'间奏|(?<![a-z])interlude(?![a-z])', re.I),
    'rnb': re.compile(r'(?<![a-z])r\s*&\s*b(?![a-z])', re.I),
}
PENALTY = {'live': 1, 'acoustic': 1, 'remaster': 1, 'rnb': 1, 'cover': 2,
           'remix': 3, 'instrumental': 3, 'piano': 3, 'sped_up': 3, 'slowed': 3, 'interlude': 3}
BRACKETS = re.compile(r'\([^)]*\)|\[[^]]*\]')
ORIGINAL_REFERENCE = re.compile(r'原唱\s*[:：]\s*([^()\[\]，,；;。]+)')
# Merely retain candidate field observations; names alone do not establish semantics.
HEAT_CANDIDATES = ('pop', 'popularity', 'hot', 'hotScore', 'playCount', 'playcount', 'score')
ORIGIN_CANDIDATES = ('originCoverType', 'originSongSimpleData', 'original', 'is_original', 'original_singer')


def kinds(text):
    return [kind for kind, pattern in PATTERNS.items() if pattern.search(norm(text))]


def title_parts(title):
    """Only explicit suffixes/parentheses, not words inside a normal song title."""
    title = norm(title)
    evidence = []
    def bracket(match):
        if kinds(match.group()):
            evidence.append(match.group())
            return ' '
        return match.group()
    base = BRACKETS.sub(bracket, title)
    # Recognised trailing version descriptors; do not strip Live Forever.
    suffix = re.search(r'(?:\s+|[-–—])([^\[\]()]+)$', base)
    if suffix:
        descriptor = suffix.group(1).strip()
        stripped = descriptor
        for pattern in PATTERNS.values():
            stripped = pattern.sub('', stripped)
        if kinds(descriptor) and not re.sub(r'[\s.\-版]', '', stripped):
            evidence.append(descriptor)
            base = base[:suffix.start()]
    return norm(base), evidence


def extract_signals(item, upstream_index):
    evidence = []
    references = []
    _, descriptors = title_parts(item.get('name', ''))
    fields = [('name', s) for s in descriptors]
    for field in ('alia', 'alias'):
        values = item.get(field) or []
        if isinstance(values, str):
            values = [values]
        if isinstance(values, list):
            fields.extend((field, value[:500]) for value in values[:12] if isinstance(value, str))
    # Album names, translations and artist names are NOT reliable per-recording version tags.
    for field, text in fields:
        for kind in kinds(text):
            record = {'kind': kind, 'field': field, 'text': text, 'confidence': 'metadata_hint'}
            if record not in evidence:
                evidence.append(record)
        for match in ORIGINAL_REFERENCE.finditer(unicodedata.normalize('NFKC', text)):
            references.append({'artist_text': match.group(1).strip(), 'field': field,
                               'text': text, 'confidence': 'reference_only_not_recording_proof'})
    return {
        'policy': POLICY,
        'original_recording': {'status': 'unknown', 'rank': 0,
            'references': references,
            'candidate_fields': {k: item[k] for k in ORIGIN_CANDIDATES if k in item}},
        'popularity': {'status': 'unknown', 'value': None, 'metric': None,
            'reason': 'No audited numeric popularity metric in saved response schema',
            'candidate_fields': {k: item[k] for k in HEAT_CANDIDATES if k in item}},
        'version': {'status': 'metadata_hint' if evidence else 'unmarked_not_original',
                    'kinds': sorted({e['kind'] for e in evidence}), 'evidence': evidence},
        'upstream_index': upstream_index,
        'upstream_order_role': 'stable_tiebreak_only_not_popularity',
    }


def relevance(query, title, artist):
    if not query:
        return 0
    q, t, a = (s.replace(' ', '') for s in (query, title, artist))
    if q == t + a or q == a + t:
        return 1100
    if q == t:
        return 1000
    if q == a:
        return 950
    tokens = query.split()
    if len(tokens) > 1 and all(x in title or x in artist for x in tokens):
        return 900
    if title.startswith(query):
        return 700
    if query in title:
        return 600
    if query in artist:
        return 400
    return sum(x in title or x in artist for x in tokens) * 50


def rank_catalog(songs, query):
    q = norm(query)
    if not q:
        return list(songs)
    # Exact full title queries take precedence over incidental words such as 'Live Forever'.
    exact_title = any(norm(song.get('name')) == q for song in songs)
    requested = [] if exact_title else kinds(q)
    core = q
    for kind in requested:
        core = PATTERNS[kind].sub(' ', core)
    core = norm(re.sub(r'(?:^|\s)版(?=\s|$)|[()\[\]]', ' ', core)) or q
    def key(song):
        signal = song['search_signals']
        title, artist = norm(song.get('name')), norm(song.get('artist'))
        base, _ = title_parts(title)
        versions = signal['version']['kinds']
        rel = max(relevance(core, base, artist), relevance(q, title, artist))
        misses = sum(kind not in versions for kind in requested)
        penalty = max((PENALTY[k] for k in versions if k not in requested), default=0)
        # Original/heat are separate, neutral signals until their semantics can be verified.
        # No synthetic scores, no popularity derived from index, title or privilege.
        signal['ranking'] = {'relevance': rel, 'version_intent_misses': misses,
            'original_rank': 0, 'popularity_rank': None, 'version_penalty': penalty}
        return (-rel, misses, 0, 0, penalty, signal['upstream_index'])
    return sorted(songs, key=key)
