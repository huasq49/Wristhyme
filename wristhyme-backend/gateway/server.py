#!/usr/bin/env python3
# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/server.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Watch Music: restricted, public-access adapter for unmodified go-music-dl.
SPDX-License-Identifier: AGPL-3.0-or-later
"""
import watch_browse
import hot_charts
import plugin_routes
import admin_gateway
from media_validation import prepare_audio,InvalidAudio
from lyric_normalize import normalize_lyric
import base64
import hmac
import secrets
import hashlib
import json
import os
import re
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor
from html.parser import HTMLParser
from html import unescape
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

UPSTREAM = os.getenv('UPSTREAM', 'http://watch-music-upstream:8080/music').rstrip('/')
WEB = Path(__file__).parent / 'web'
SOURCES = dict(netease='网易云', qq='QQ音乐', kugou='酷狗', kuwo='酷我',
               bilibili='哔哩哔哩 · 视频音频', soda='汽水音乐', migu='咪咕', qianqian='千千音乐',
               joox='JOOX', jamendo='Jamendo', fivesing='5sing', apple='Apple Music')
LOCK = threading.Lock()
SLOTS = threading.BoundedSemaphore(6)
SONGS = OrderedDict()
CACHE = OrderedDict()
PLAYBACK = OrderedDict()
REF_SECRET = os.getenv('WATCH_REF_SECRET', '').encode()
if not REF_SECRET:
    secret_file = Path(os.getenv('WATCH_REF_SECRET_FILE', '/keys/ref-secret'))
    if secret_file.exists(): REF_SECRET = secret_file.read_bytes().strip()
    else: raise RuntimeError('Persistent reference secret missing; run bootstrap first')

class SongParser(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.songs = []
    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag == 'li' and 'song-card' in a.get('class', '').split():
            song = {k: a.get('data-' + k, '') for k in
                    ('id', 'source', 'name', 'artist', 'album', 'duration', 'extra', 'cover')}
            if song['id'] and song['source'] in SOURCES:
                try:
                    extra=json.loads(song.get('extra') or '{}')
                    marker=extra.get('is_original',extra.get('original',extra.get('original_singer',False))) if isinstance(extra,dict) else False
                    song['original']=marker is True or str(marker).strip().lower() in ('1','true','yes','original')
                except (ValueError,TypeError): song['original']=False
                self.songs.append(song)

class PlaylistParser(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.items=[]
    def handle_starttag(self,tag,attrs):
        a=dict(attrs)
        if tag=='button' and a.get('data-content-type')=='playlist' and a.get('data-source') in SOURCES and a.get('data-external-id'):
            self.items.append({'id':a['data-external-id'],'source':a['data-source'],
                               'name':a.get('data-name','歌单'),'creator':a.get('data-creator',''),
                               'track_count':a.get('data-track-count','')})

def sign_song(song):
    raw=json.dumps(song,ensure_ascii=False,separators=(',',':')).encode()
    data=base64.urlsafe_b64encode(raw).decode().rstrip('=')
    return data+'.'+hmac.new(REF_SECRET,data.encode(),hashlib.sha256).hexdigest()

def restore_song(token):
    try:
        if len(token)>12000:return None
        data,sig=token.rsplit('.',1)
        if not hmac.compare_digest(sig,hmac.new(REF_SECRET,data.encode(),hashlib.sha256).hexdigest()):return None
        song=json.loads(base64.urlsafe_b64decode(data+'='*(-len(data)%4)))
        if song.get('source') not in SOURCES or not song.get('id'):return None
        if not admin_gateway.source_enabled(song.get('source')):return None
        return song
    except (ValueError,TypeError,KeyError,AttributeError):return None

def playlist_from_link(link):
    """Parse IDs only, never HTTP fetch arbitrary user-provided URLs/redirects."""
    try:
        u=urllib.parse.urlsplit(link.strip())
        if u.scheme not in ('http','https') or u.username or u.password or u.port not in (None,80,443):return None
        host=(u.hostname or '').lower()
        query=urllib.parse.parse_qs(u.query)
        fragment=urllib.parse.urlsplit(u.fragment)
        query.update(urllib.parse.parse_qs(fragment.query))
        path=u.path+'/'+fragment.path
        if host in ('music.163.com','y.music.163.com') and 'playlist' in path:
            value=query.get('id',[''])[0]
            if value.isdigit():return ('netease',value)
        if host in ('y.qq.com','i.y.qq.com'):
            m=re.search(r'/(?:playlist|taoge)/(\d+)',path)
            value=(m.group(1) if m else query.get('disstid',query.get('id',['']))[0])
            if value.isdigit():return ('qq',value)
        if host in ('www.kugou.com','m.kugou.com'):
            m=re.search(r'/songlist/(gcid_[A-Za-z0-9]+)',path)
            if m:return ('kugou',m.group(1))
            m=re.search(r'/special/(?:single/)?(\d+)',path)
            value=m.group(1) if m else query.get('specialid',[''])[0]
            if value.isdigit():return ('kugou',value)
    except (ValueError,IndexError):pass
    return None

def remember(song):
    search_signals = song.get('search_signals') if song.get('source') == 'netease' else None
    if search_signals is not None:
        song = {k: v for k, v in song.items() if k != 'search_signals'}
    key = hashlib.sha256(json.dumps(song, sort_keys=True).encode()).hexdigest()[:32]
    with LOCK:
        SONGS[key] = (time.time() + 21600, song)
        SONGS.move_to_end(key)
        while len(SONGS) > 1200:
            SONGS.popitem(last=False)
    result = {'key':key, 'ref':sign_song(song), **{k:song[k] for k in ('name','artist','album','duration','source')}, 'original':bool(song.get('original',False)), 'cover':song.get('cover','')}
    if isinstance(search_signals, dict):
        result['search_signals'] = search_signals
    try:
        extra = json.loads(song.get('extra') or '{}') or {}
        if song['source']=='kugou' and str(extra.get('privilege')) in ('8','10'):
            result['access_hint'] = '可能需要平台授权'
    except (ValueError,TypeError):
        pass
    return result

def get_song(key):
    with LOCK:
        item = SONGS.get(key)
    if not item or item[0] < time.time():
        return None
    if not admin_gateway.source_enabled(item[1].get('source')):return None
    return item[1]

def upstream(route, params=None, headers=None, timeout=22):
    url = UPSTREAM + '/' + route
    if params:
        url += '?' + urllib.parse.urlencode(params)
    req = urllib.request.Request(url, headers=headers or {})
    return urllib.request.urlopen(req, timeout=timeout)

def audio_mime(kind, prefix, source):
    base = kind.split(';')[0].strip().lower()
    if prefix.startswith(b'fLaC'): return 'audio/flac'
    if prefix[4:8] == b'ftyp': return 'audio/mp4'
    if prefix.startswith(b'OggS'): return 'audio/ogg'
    if prefix.startswith(b'RIFF') and prefix[8:12] == b'WAVE': return 'audio/wav'
    if prefix.startswith(b'ID3'): return 'audio/mpeg'
    if base in ('audio/x-m4a', 'video/mp4'): return 'audio/mp4'
    if base in ('audio/mp3','audio/mpeg3','audio/x-mp3'): return 'audio/mpeg'
    if base in ('audio/x-aac','audio/aacp'): return 'audio/aac'
    if base.startswith('audio/'): return base
    if source == 'soda': return 'audio/mp4'
    # Detect AAC/MPEG from bytes below, not from the platform name.
    if len(prefix)>1 and prefix[0]==255 and (prefix[1]&0xe0)==0xe0:
        return 'audio/aac' if (prefix[1]&0xf6)==0xf0 else 'audio/mpeg'
    return base or 'application/octet-stream'

def playback_state(key, data):
    with LOCK:
        PLAYBACK[key] = (time.time(), data)
        PLAYBACK.move_to_end(key)
        while len(PLAYBACK)>1200: PLAYBACK.popitem(last=False)

def playback_error(code):
    if code in (401,403): return '平台拒绝访问，可能需要有效登录或授权；请换源'
    if code == 404: return '该平台未返回可用音频地址（搜索结果不代表可播放）；请换源'
    if code == 429: return '平台请求过于频繁，请稍后重试或换源'
    if code == 416: return '该来源不支持此次进度请求，请从头播放'
    return '音源连接失败或超时，请重试或换源'

def kugou_unavailable_reason(song):
    """Read official denial reason; never override entitlement or use alternate VIP endpoints."""
    song_hash = song.get('id', '')
    if not re.fullmatch(r'[A-Fa-f0-9]{32}', song_hash):
        return None
    query = urllib.parse.urlencode({'cmd':'playInfo','hash':song_hash})
    try:
        req = urllib.request.Request('https://m.kugou.com/app/i/getSongInfo.php?'+query,headers={
            'User-Agent':'Mozilla/5.0 (iPhone; CPU iPhone OS 13_2_3 like Mac OS X) AppleWebKit/605.1.15 Version/13.0.3 Mobile/15E148 Safari/604.1',
            'Referer':'https://m.kugou.com/'})
        with urllib.request.urlopen(req,timeout=5) as response:
            payload=json.loads(response.read(65536))
        reason=str(payload.get('error',''))
        if any(word in reason for word in ('付费','会员','购买','权限')):
            return '酷狗官方返回“需要付费/授权”。当前登录状态未取得此曲权限，需有效账号授权或选择其他可用来源。'
        if '频繁' in reason or str(payload.get('errcode'))=='1002':
            return '酷狗接口限制了请求频率，请稍后重试。'
        if '版权' in reason or '地区' in reason:
            return '酷狗当前账号或地区没有此曲的可用权限。'
    except Exception:
        pass
    return None


def bilibili_search(keyword):
    # Public metadata only. No cookies, login bypass or media URL substitution.
    def request(route, params):
        url = ('https://api.bilibili.com/x/player/pagelist' if route=='../player/pagelist' else 'https://api.bilibili.com/x/web-interface/' + route) + '?' + urllib.parse.urlencode(params)
        req = urllib.request.Request(url, headers={'User-Agent':'Mozilla/5.0', 'Referer':'https://www.bilibili.com/'})
        with urllib.request.urlopen(req, timeout=5) as r:
            raw = r.read(2097153)
        if len(raw)>2097152: raise ValueError('Bilibili response too large')
        payload = json.loads(raw)
        if payload.get('code') != 0: raise ValueError('Bilibili API unavailable')
        return payload.get('data') or {}
    data = request('search/type', {'search_type':'video','keyword':keyword,'page':1})
    def resolve(item):
        bvid=item.get('bvid','')
        if not re.fullmatch(r'BV[A-Za-z0-9]{10}',bvid): return None
        try:
            pages=request('../player/pagelist', {'bvid':bvid})
            if not isinstance(pages,list) or not pages: return None
            video=pages[0]
            cid=video.get('cid')
            if not isinstance(cid,int) or cid<=0: return None
            return {'id':bvid+'|'+str(cid),'source':'bilibili',
                'name':unescape(re.sub(r'<[^>]*>', '', str(item.get('title') or video.get('part') or bvid))),
                'artist':str(item.get('author','')),
                'album':bvid,'duration':str(video.get('duration',0)),
                'extra':'{}','original':False,'cover':('https:'+str(item.get('pic',''))) if str(item.get('pic','')).startswith('//') else str(item.get('pic',''))}
        except (ValueError, OSError): return None
    # All video categories, including ordinary uploaders. No music-zone filter.
    with ThreadPoolExecutor(max_workers=4) as pool:
        songs=[song for song in pool.map(resolve,data.get('result', [])[:20]) if song]
    if data.get('result') and not songs:
        raise ValueError('Bilibili metadata unavailable; not an empty search')
    return songs

class Handler(BaseHTTPRequestHandler):
    server_version = 'WatchMusic'
    def log_message(self, fmt, *args):
        # Do not log passwords, session cookies, keywords or media query strings.
        print(time.strftime('%Y-%m-%d %H:%M:%S'), self.command, urllib.parse.urlsplit(self.path).path, getattr(self, 'response_status', '-'), flush=True)
    def headers_out(self, code, kind, length=None, extra=None):
        self.response_status = code
        self.send_response(code)
        self.send_header('Content-Type', kind)
        self.send_header('Cache-Control', 'no-store')
        self.send_header('X-Content-Type-Options', 'nosniff')
        self.send_header('Referrer-Policy', 'no-referrer')
        self.send_header('X-Frame-Options', 'DENY')
        self.send_header('Content-Security-Policy', "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; media-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
        if length is not None:
            self.send_header('Content-Length', str(length))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
    def send_json(self, code, data, extra=None):
        raw = json.dumps(data, ensure_ascii=False).encode()
        self.headers_out(code, 'application/json; charset=utf-8', len(raw), extra)
        self.wfile.write(raw)
    def do_POST(self):
        if admin_gateway.device_post(self,urllib.parse.urlsplit(self.path).path):return
        self.send_json(404, {'error': '不存在的接口'})
    def do_GET(self):
        try:
            self.handle_get()
        except (BrokenPipeError, ConnectionResetError):
            pass
        except Exception as exc:
            print('request failed:', type(exc).__name__, flush=True)
            if not getattr(self, '_stream_started', False):
                self.send_json(502, {'error': '音源暂时不可用或请求超时，请换源重试'})
    def handle_get(self):
        parts = urllib.parse.urlsplit(self.path)
        path = parts.path
        q = {k: v[0] for k, v in urllib.parse.parse_qs(parts.query).items()}
        if admin_gateway.before(self,path,q):return
        if path.startswith('/downloads/'):
            name=path.removeprefix('/downloads/')
            allowed={'Wristhyme-2.1.0.apk':'application/vnd.android.package-archive','Wristhyme-2.1.0.apk.sha256':'text/plain; charset=utf-8','Wristhyme-2.1.0-source.zip':'application/zip','release21-tests.json':'application/json'}
            file=Path('/app/releases')/name
            if name not in allowed or not file.is_file(): return self.send_json(404,{'error':'安装包尚未发布'})
            self.headers_out(200,allowed[name],file.stat().st_size,{'Content-Disposition':'attachment; filename="'+name+'"'})
            self._stream_started=True
            with file.open('rb') as f:
                while True:
                    b=f.read(65536)
                    if not b:break
                    self.wfile.write(b)
            return
        if hot_charts.handle(self,path,q,remember,admin_gateway):return
        if watch_browse.handle(self,path,q,upstream,SongParser,PlaylistParser,remember,bilibili_search,SOURCES,admin_gateway):return
        if plugin_routes.handle(self,path,q,get_song,audio_mime): return
        static = {'/': ('index.html', 'text/html; charset=utf-8'), '/LICENSE': ('LICENSE', 'text/plain; charset=utf-8')}
        if path in static:
            name, kind = static[path]
            data = (WEB / name).read_bytes()
            self.headers_out(200, kind, len(data))
            return self.wfile.write(data)
        if path == '/api/health':
            return self.send_json(200, {'status': 'ok', 'app': 'Wristhyme', 'version': '2.1.1', 'access': 'public'})
        if path == '/api/plugins':
            return self.send_json(200, json.loads((Path(__file__).parent / 'plugin-catalog.json').read_text()))
        if path == '/api/sources':
            return self.send_json(200, {'sources': [{'id': k, 'name': v} for k, v in SOURCES.items()]})
        if path == '/api/restore':
            song=restore_song(q.get('ref',''))
            if not song:return self.send_json(400, {'error':'歌单条目无效或签名过期，请重新搜索收藏'})
            return self.send_json(200, remember(song))
        if path == '/api/playback_status':
            key = q.get('key', '')
            if not get_song(key):
                return self.send_json(410, {'error': '结果已过期，请重新搜索'})
            with LOCK:
                state = PLAYBACK.get(key)
            return self.send_json(200, state[1] if state and time.time()-state[0]<180 else {'state':'unknown'})
        if not SLOTS.acquire(blocking=False):
            return self.send_json(429, {'error': '服务繁忙，请稍后重试'})
        try:
            if path == '/api/playlist_search':
                source=q.get('source','netease')
                if not admin_gateway.source_enabled(source):return self.send_json(403,{'error':'音源已禁用'})
                keyword=' '.join(q.get('q','').split())
                if source not in SOURCES or not 1<=len(keyword)<=100 or keyword.lower().startswith(('http:','https:')):
                    return self.send_json(400,{'error':'请选择来源并输入歌单名称'})
                with upstream('search',{'q':keyword,'sources':source,'type':'playlist','page_size':20}) as response:
                    html=response.read(2*1024*1024).decode('utf8','replace')
                parser=PlaylistParser();parser.feed(html)
                return self.send_json(200,{'playlists':parser.items[:20],'source':source})
            if path == '/api/playlist':
                source=q.get('source','');playlist_id=q.get('id','')
                if q.get('link'):
                    parsed=playlist_from_link(q['link'])
                    if not parsed:return self.send_json(400,{'error':'请用网易云/QQ/酷狗完整歌单链接，不支持短链；也可搜索歌单名'})
                    source,playlist_id=parsed
                if not admin_gateway.source_enabled(source):return self.send_json(403,{'error':'音源已禁用'})
                if source not in SOURCES or not re.fullmatch(r'[A-Za-z0-9_-]{1,180}',playlist_id):
                    return self.send_json(400,{'error':'歌单ID或来源无效'})
                try:page=max(1,min(100,int(q.get('page','1'))))
                except ValueError:return self.send_json(400,{'error':'分页参数无效'})
                with upstream('playlist',{'source':source,'id':playlist_id,'page_size':100,'page':page}) as response:
                    html=response.read(4*1024*1024).decode('utf8','replace')
                parser=SongParser();parser.feed(html)
                total_match=re.search(r'data-total-pages="(\d+)"',html)
                total=int(total_match.group(1)) if total_match else (page+1 if len(parser.songs)>=100 else page)
                return self.send_json(200,{'songs':[remember(song) for song in parser.songs[:100]],'source':source,'id':playlist_id,'page':page,'has_more':page<total,'note':'' if parser.songs else '该歌单无可读取曲目，可能为空、私密或平台受限'})
            if path == '/api/search':
                src, keyword = q.get('source', ''), ' '.join(q.get('q', '').split())
                if src not in SOURCES or not 1 <= len(keyword) <= 100 or keyword.lower().startswith(('http:', 'https:')):
                    return self.send_json(400, {'error': '请选择音源并输入 1–100 字关键词，不接受链接'})
                if src == 'netease':
                    try:
                        page = int(q.get('page', '1'))
                        if not 1 <= page <= 20: raise ValueError()
                    except ValueError:
                        return self.send_json(400, {'error':'搜索分页参数无效'})
                    cache_key = ('netease-signals-221', keyword, page)
                    with LOCK:
                        hit = CACHE.get(cache_key)
                    if hit and q.get('refresh') != '1' and time.time() - hit[0] < 90:
                        return self.send_json(200, hit[1])
                    from netease_catalog import search_catalog
                    try:
                        catalog = search_catalog(keyword, page)
                    except ValueError as exc:
                        return self.send_json(502, {'source':src, 'songs':[], 'state':'error', 'error':str(exc)})
                    result = dict(catalog, songs=[remember(s) for s in catalog['songs']],
                                  source=src, query=keyword, state='ok' if catalog['songs'] else 'empty')
                    if result['songs']:
                        with LOCK:
                            CACHE[cache_key] = (time.time(), result)
                            while len(CACHE) > 100: CACHE.popitem(last=False)
                    return self.send_json(200, result)
                key = (src, keyword)
                with LOCK:
                    hit = CACHE.get(key)
                if hit and q.get('refresh') != '1' and time.time() - hit[0] < 90:
                    return self.send_json(200, hit[1])
                parser = SongParser()
                if src == 'bilibili':
                    try:
                        parser.songs = bilibili_search(keyword)
                    except (ValueError, OSError):
                        return self.send_json(502, {'source':src, 'songs':[], 'state':'error', 'error':'哔哩哔哩视频搜索暂不可用，请稍后重试'})
                else:
                    with upstream('search', {'q': keyword, 'sources': src, 'type': 'song', 'page_size': 60}) as r:
                        html = r.read(2 * 1024 * 1024).decode('utf-8', 'replace')
                    parser.feed(html)
                result = {'source': src, 'songs': [remember(s) for s in parser.songs[:60]],
                          'note': '本源未返回结果，可能是关键词、平台登录/地区限制或接口异常；可单独重试或扩展音源' if not parser.songs else '', 'query': keyword, 'state': 'ok' if parser.songs else 'empty'}
                with LOCK:
                    CACHE[key] = (time.time() if parser.songs else time.time()-90, result)
                    while len(CACHE) > 100:
                        CACHE.popitem(last=False)
                return self.send_json(200, result)
            if path not in ('/api/inspect', '/api/media', '/api/lyric', '/api/snapshot'):
                return self.send_json(404, {'error': '不存在的接口'})
            song = get_song(q.get('key', ''))
            if not song:
                return self.send_json(410, {'error': '结果已过期，请重新搜索'})
            if path == '/api/snapshot':
                snapshot = {k: song.get(k, '') for k in ('name','artist','album','duration','source')}
                snapshot.update(key=q.get('key',''), captured_at=int(time.time()*1000), lyric='', lyric_state='unavailable', lyric_note='未保存歌词：下载时平台未提供')
                try:
                    with upstream('lyric', dict(song, format='lrc'), timeout=12) as r:
                        raw = r.read(131073)
                        kind = r.headers.get('Content-Type','').lower()
                    lyric = raw.decode('utf-8','replace').strip()
                    if len(raw)>131072:
                        snapshot['lyric_note']='未保存歌词：内容超过大小限制'
                    elif lyric and 'html' not in kind and 'json' not in kind and not lyric.lstrip().startswith(('<html','<!DOCTYPE','{')):
                        snapshot.update(lyric=normalize_lyric(lyric), lyric_state='saved', lyric_note='下载时保存的歌词')
                except Exception:
                    snapshot['lyric_note']='未保存歌词：下载时获取失败或超时'
                return self.send_json(200, snapshot)
            if path == '/api/inspect':
                with upstream('inspect', song) as r:
                    result = json.loads(r.read(65536))
                url = result.pop('url', '')
                ext = Path(urllib.parse.urlsplit(url).path).suffix.lower().lstrip('.')
                result['format'] = ext.upper() if ext in ('flac', 'mp3', 'm4a', 'aac', 'ogg', 'wav') else '未知'
                result['quality_note'] = '格式由上游地址标识；码率为估算值，不代表无损认证'
                return self.send_json(200, result)
            if path == '/api/lyric':
                with upstream('lyric', dict(song, format='lrc')) as r:
                    lyric = r.read(131072).decode('utf-8', 'replace')
                return self.send_json(200, {'lyric': normalize_lyric(lyric), 'source': song['source'], 'key': q.get('key'), 'lyric_adapter':'square-karaoke-1'})
            params = dict(song, stream='1')
            headers = {}
            if self.headers.get('Range'):
                if not re.fullmatch(r'bytes=\d*-\d*', self.headers['Range']):
                    return self.send_json(416, {'error': '不支持的 Range'})
                headers['Range'] = self.headers['Range']
            media_key = q.get('key', '')
            try:
                response = upstream('download', params, headers, timeout=35)
            except urllib.error.HTTPError as exc:
                code = exc.code
                exc.close()
                error = playback_error(code)
                if song['source']=='kugou' and code in (400,401,403,404):
                    error = kugou_unavailable_reason(song) or error
                playback_state(media_key, {'state':'error','error':error,'upstream_status':code,'source':song['source']})
                return self.send_json(502, {'error':error,'upstream_status':code,'source':song['source']})
            except Exception:
                error = playback_error(0)
                playback_state(media_key, {'state':'error','error':error,'source':song['source']})
                return self.send_json(504, {'error':error})
            with response as r:
                extra = {k: r.headers[k] for k in ('Content-Range', 'Accept-Ranges', 'ETag', 'Last-Modified') if k in r.headers}
                try:
                    kind,prefix=prepare_audio(r,song['source'],audio_mime,
                        lambda:upstream('download',params,{'Range':'bytes=0-511'},timeout=35))
                except InvalidAudio as exc:
                    print('media_validation_failed default',song['source'],str(exc),flush=True)
                    return self.send_json(502,{'error':'平台返回的不是有效音频，或续传资源已变化'})
                if q.get('download') == '1':
                    ext = {'audio/mpeg': 'mp3', 'audio/flac': 'flac', 'audio/x-flac': 'flac', 'audio/mp4': 'm4a', 'audio/x-m4a': 'm4a', 'audio/aac': 'aac', 'audio/ogg': 'ogg', 'audio/wav': 'wav'}.get(kind.split(';')[0].lower(), 'audio')
                    filename = re.sub(r'[\\/:*?"<>|\x00-\x1f]', '_', song['name'] + ' - ' + song['artist'])[:100] + '.' + ext
                    extra['Content-Disposition'] = "attachment; filename=\"music." + ext + "\"; filename*=UTF-8''" + urllib.parse.quote(filename)
                self.headers_out(r.status, kind, r.headers.get('Content-Length'), extra)
                self._stream_started = True
                playback_state(media_key, {'state':'streaming','content_type':kind,'source':song['source']})
                if prefix:
                    self.wfile.write(prefix)
                    self.wfile.flush()
                while True:
                    chunk = r.read(65536)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
        finally:
            SLOTS.release()

if __name__ == '__main__':
    server = ThreadingHTTPServer((os.getenv('BIND_ADDRESS','0.0.0.0'), int(os.getenv('PORT','8766'))), Handler)
    server.daemon_threads = True
    print('Watch gateway listening on 8766', flush=True)
    server.serve_forever()
