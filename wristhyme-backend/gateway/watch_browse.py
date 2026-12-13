# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/watch_browse.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Watch-only, on-demand ten-item catalogue routes. No background recommendation fetch."""
import json,re,time,threading
from collections import OrderedDict
SIZE=10
CACHE=OrderedDict();LOCK=threading.Lock();TTL=300;SLOTS=threading.BoundedSemaphore(2)
PATHS=('/api/watch/search','/api/watch/recommend','/api/watch/playlist')
def read_html(upstream,route,params):
    with upstream(route,params,timeout=18) as r:
        raw=r.read(2*1024*1024+1)
    if len(raw)>2*1024*1024:raise ValueError('响应过大，请稍后重试')
    return raw.decode('utf8','replace')
def metadata(html,page,count):
    def number(name):
        m=re.search(r'data-'+name+r'="(\d+)"',html)
        return int(m.group(1)) if m else None
    actual=number('current-page');total=number('total-pages')
    if actual is not None and actual!=page:return False,False
    return True,(page<total if total is not None else count>=SIZE)
def cached(key,fetch,refresh=False):
    now=time.monotonic()
    with LOCK:
        hit=CACHE.get(key)
        if hit and not refresh and now-hit[0]<TTL:return hit[1]
    result=fetch()
    with LOCK:
        CACHE[key]=(time.monotonic(),result);CACHE.move_to_end(key)
        while len(CACHE)>40:CACHE.popitem(last=False)
    return result
def handle(h,path,q,upstream,SongParser,PlaylistParser,remember,bilibili_search,sources,policy):
    if path not in PATHS:return False
    try:
        source=q.get('source','');page=int(q.get('page','1'));refresh=q.get('refresh')=='1'
        if source not in sources or not 1<=page<=100:raise ValueError('音源或分页参数无效')
        if not policy.source_enabled(source):h.send_json(403,{'error':'音源已禁用'});return True
        if path!='/api/watch/search' and source not in ('qq','netease'):raise ValueError('推荐歌单仅支持QQ和网易云')
        if not SLOTS.acquire(False):h.send_json(429,{'error':'列表加载繁忙，请稍后重试'});return True
        try:
            if path=='/api/watch/recommend':
                def fetch():
                    parser=PlaylistParser();parser.feed(read_html(upstream,'recommend',{'sources':source}))
                    unique={}
                    for x in parser.items:
                        if x['source']==source:unique.setdefault(x['id'],x)
                    if not unique:raise ValueError('平台暂未返回公开推荐歌单，请稍后重试')
                    return list(unique.values())[:100]
                rows=cached(('recommend',source),fetch,refresh and page==1)
                start=(page-1)*SIZE
                if not policy.source_enabled(source):h.send_json(403,{'error':'音源已禁用'});return True
                h.send_json(200,{'playlists':rows[start:start+SIZE],'source':source,'page':page,'page_size':SIZE,'has_more':start+SIZE<len(rows),'note':'平台公开推荐歌单，非登录账号个性化日推；仅进入后加载。'})
                return True
            if path=='/api/watch/playlist':
                uid=q.get('id','')
                if not re.fullmatch('[A-Za-z0-9_-]{1,180}',uid):raise ValueError('歌单ID无效')
                def fetch():
                    html=read_html(upstream,'playlist',{'source':source,'id':uid,'page':page,'page_size':SIZE})
                    parser=SongParser();parser.feed(html);valid,more=metadata(html,page,len(parser.songs))
                    return {'songs':[s for s in parser.songs[:SIZE] if s['source']==source] if valid else [],'has_more':valid and more}
                if refresh and page==1:
                    with LOCK:
                        for key in list(CACHE):
                            if key[:3]==('playlist',source,uid):CACHE.pop(key,None)
                result=cached(('playlist',source,uid,page),fetch,refresh)
            else:
                keyword=' '.join(q.get('q','').split())
                if not 1<=len(keyword)<=100 or keyword.lower().startswith(('http:','https:')):raise ValueError('请输入1至100字关键词')
                def fetch():
                    if source=='netease':
                        from netease_catalog import search_catalog
                        if page>20:return {'songs':[],'has_more':False}
                        r=search_catalog(keyword,page,page_size=SIZE)
                        if page>=20:r['has_more']=False
                        return r
                    if source=='bilibili':
                        # Existing official video search metadata, sliced from a bounded cached snapshot.
                        rows=cached(('bilibili',keyword),lambda:bilibili_search(keyword),refresh and page==1)
                        start=(page-1)*SIZE
                        return {'songs':rows[start:start+SIZE],'has_more':start+SIZE<len(rows)}
                    html=read_html(upstream,'search',{'q':keyword,'sources':source,'type':'song','page_size':SIZE,'page':page})
                    parser=SongParser();parser.feed(html);valid,more=metadata(html,page,len(parser.songs))
                    return {'songs':[s for s in parser.songs[:SIZE] if s['source']==source] if valid else [],'has_more':valid and more}
                if refresh and page==1:
                    with LOCK:
                        for key in list(CACHE):
                            if key[:3]==('search',source,keyword):CACHE.pop(key,None)
                result=cached(('search',source,keyword,page),fetch,refresh)
            # Recheck after slow upstream work; newly disabled sources cannot leak stale results.
            if not policy.source_enabled(source):h.send_json(403,{'error':'音源已禁用'});return True
            answer=dict(result,songs=[remember(s) for s in result['songs'][:SIZE]],source=source,page=page,page_size=SIZE)
            if path.endswith('/search'):answer['query']=keyword
            h.send_json(200,answer)
        finally:SLOTS.release()
    except (ValueError,TypeError) as e:h.send_json(400,{'error':str(e)[:160]})
    except Exception:h.send_json(502,{'error':'平台列表暂不可用或请求超时，请点击重试'})
    return True
