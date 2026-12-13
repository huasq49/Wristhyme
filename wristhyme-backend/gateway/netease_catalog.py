# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/netease_catalog.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Public metadata only. Search visibility is not a playback entitlement check."""
import json
import subprocess
from pathlib import Path
from catalog_dedup import deduplicate_catalog
from netease_signals import extract_signals, rank_catalog, POLICY

LIMIT = 20
HELPER = Path(__file__).with_name('netease-search')


def parse_catalog(payload, page=1, query='', page_size=LIMIT):
    if page_size not in (10,20):raise ValueError('分页大小无效')
    if not isinstance(payload, dict) or payload.get('code') != 200:
        raise ValueError('网易云搜索返回错误，未视为无结果')
    result = payload.get('result')
    if not isinstance(result, dict) or not isinstance(result.get('songs', []), list):
        raise ValueError('网易云搜索响应格式异常')
    raw_items = result.get('songs', [])[:page_size]
    raw_positions = {id(item): i for i, item in enumerate(raw_items)}
    candidates, dedup = deduplicate_catalog(raw_items)
    songs, seen = [], set()
    for item in candidates:
        if not isinstance(item, dict):
            continue
        sid = str(item.get('id', ''))
        name = item.get('name')
        if not sid.isdigit() or int(sid) <= 0 or sid in seen or not isinstance(name, str) or not name:
            continue
        seen.add(sid)
        artists = item.get('ar', item.get('artists', []))
        album = item.get('al', item.get('album', {}))
        album = album if isinstance(album, dict) else {}
        artists = artists if isinstance(artists, list) else []
        privilege = item.get('privilege')
        extra = {'song_id': sid}
        if isinstance(privilege, dict):
            for field in ('fl', 'pl', 'fee'):
                if field in privilege:
                    extra[field] = privilege[field]
        try:
            duration = str(max(0, int(item.get('dt', item.get('duration', 0))) // 1000))
        except (ValueError, TypeError):
            duration = '0'
        songs.append(dict(id=sid, source='netease', name=name,
            artist='、'.join(a['name'] for a in artists if isinstance(a, dict) and isinstance(a.get('name'), str)),
            album=str(album.get('name') or ''), cover=str(album.get('picUrl') or ''),
            duration=duration, extra=json.dumps(extra, ensure_ascii=False), original=False,
            search_signals=extract_signals(item, (page - 1) * page_size + raw_positions[id(item)])))
    songs = rank_catalog(songs, query)
    try:
        total = max(0, int(result['songCount'])) if 'songCount' in result else None
    except (ValueError, TypeError):
        total = None
    more = page * page_size < total if total is not None else len(result.get('songs', [])) >= page_size
    return {'songs': songs, 'page': page, 'page_size': page_size, 'total': total,
            'has_more': more, 'search_adapter': POLICY, 'ranking_scope': 'current_page', 'ranking_note': '原版和热度缺乏已验证字段时为未知；版本仅依标题/别名线索，平台次序只作稳定兜底。', 'dedup': dedup,
            'note': '同歌手、同名、时长相近的重复收录已合并；不同版本及播放权限仍以平台为准。'}


def search_catalog(query, page=1, page_size=LIMIT):
    if page_size not in (10,20):raise ValueError("分页大小无效")
    if not isinstance(page, int) or not 1 <= page <= 20 or not 1 <= len(query) <= 100:
        raise ValueError('搜索参数无效')
    try:
        process = subprocess.run([str(HELPER)], input=json.dumps({'query': query, 'page': page, 'page_size': page_size}).encode(),
                                 stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=12)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise ValueError('网易云目录搜索不可用或超时') from exc
    if process.returncode != 0 or len(process.stdout) > 2 * 1024 * 1024:
        raise ValueError('网易云目录搜索失败')
    try:
        payload = json.loads(process.stdout)
    except (ValueError, UnicodeError) as exc:
        raise ValueError('网易云目录搜索响应无效') from exc
    return parse_catalog(payload, page, query, page_size)
