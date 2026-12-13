# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/catalog_dedup.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Conservative search display grouping, not proof of identical audio.
Only collapse same platform/title/artist and <=1s duration-span reissues.
Never merge across performers or explicit variants; unknown duration stays.
The first upstream hit is retained unchanged; playback rights are not inferred.
"""
import re
import unicodedata

VERSION = re.compile(r'\blive\b|现场|演唱会|音乐会|演奏会|音乐节|concert|混音|remix|\bdj\b|伴奏|instrumental|karaoke|重制|重录|remaster|re-record|加速|减速|sped|slowed|acoustic|不插电|钢琴|piano|翻唱|cover|radio\s*edit|extended|纯音乐|独奏|合唱|demo|单声道|立体声|mono|stereo|r\s*&\s*b|爵士|jazz|摇滚|rock|版本|版|version|edit', re.I)


def normalized(value):
    return ' '.join(unicodedata.normalize('NFKC', str(value or '')).casefold().split())


def positive_int(value):
    if isinstance(value, bool):
        return 0
    try:
        return max(0, int(value))
    except (TypeError, ValueError, OverflowError):
        return 0


def identity(item):
    title = normalized(item.get('name'))
    artists = item.get('ar', item.get('artists', []))
    if not title or not isinstance(artists, list) or not artists:
        return None
    identities = []
    for artist in artists:
        if not isinstance(artist, dict) or not normalized(artist.get('name')):
            return None
        identities.append((positive_int(artist.get('id')), normalized(artist['name'])))
    album = item.get('al', item.get('album', {}))
    album = album if isinstance(album, dict) else {}
    album_name = normalized(album.get('name'))
    aliases = []
    for field in ('alia', 'tns', 'alias', 'transNames'):
        values = item.get(field) or []
        if isinstance(values, str):
            values = [values]
        if isinstance(values, list):
            aliases.extend(normalized(v) for v in values if isinstance(v, str) and VERSION.search(v))
    # For live, DJ, remastered etc. require matching release context too.
    explicit_version = bool(VERSION.search(title) or VERSION.search(album_name) or aliases)
    return (title, tuple(sorted(set(identities))), tuple(sorted(set(aliases))),
            album_name if explicit_version else '')


def deduplicate_catalog(items):
    kept, groups, ids = [], {}, set()
    removed_ids, removed_reissues = 0, 0
    for item in items:
        if not isinstance(item, dict):
            continue
        sid = positive_int(item.get('id'))
        if not sid or not isinstance(item.get('name'), str) or not item['name'].strip():
            continue
        if sid in ids:
            removed_ids += 1
            continue
        ids.add(sid)
        key = identity(item)
        duration = positive_int(item.get('dt', item.get('duration', 0)))
        # Compare the whole group span to avoid transitive merging of different lengths.
        match = None
        if key is not None and duration > 0:
            for group in groups.get(key, []):
                if max(group[1], duration) - min(group[0], duration) <= 1000:
                    match = group
                    break
        if match is not None:
            match[0], match[1] = min(match[0], duration), max(match[1], duration)
            removed_reissues += 1
            continue
        kept.append(item)
        if key is not None and duration > 0:
            groups.setdefault(key, []).append([duration, duration])
    return kept, {'duplicate_ids_removed': removed_ids, 'duplicate_reissues_collapsed': removed_reissues,
                  'policy': 'same-title-artist-version-duration-span-1000ms',
                  'scope': 'current-page', 'raw_count': len(items), 'display_count': len(kept)}