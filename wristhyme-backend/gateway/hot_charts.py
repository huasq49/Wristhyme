# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/hot_charts.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Additive public hot-chart metadata endpoint. No background work or media fetching."""
import json,re,time,threading,urllib.request,urllib.parse
from collections import OrderedDict
SIZE=10
PATH='/api/charts/hot'
TTL=300
CACHE=OrderedDict()
CACHE_LOCK=threading.Lock()
LOCKS={s:threading.Lock() for s in ('qq','netease')}
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):raise ValueError('不允许榜单接口跳转')
def get_json(url,referer):
    # Only the two fixed official hosts; no arbitrary URLs supplied by clients.
    u=urllib.parse.urlsplit(url)
    if u.scheme!='https' or u.hostname not in ('u.y.qq.com','music.163.com') or u.username or u.password or u.port not in (None,443):raise ValueError('非法榜单地址')
    req=urllib.request.Request(url,headers={'User-Agent':'Mozilla/5.0','Referer':referer,'Accept':'application/json'})
    with urllib.request.build_opener(NoRedirect).open(req,timeout=15) as r:raw=r.read(2*1024*1024+1)
    if len(raw)>2*1024*1024:raise ValueError('榜单响应过大')
    obj=json.loads(raw)
    if not isinstance(obj,dict):raise ValueError('榜单响应无效')
    return obj
def text(v):return str(v or '')[:300]
def qq_page(data,page):
    req=data.get('req_0',{})
    if data.get('code')!=0 or req.get('code')!=0:raise ValueError('QQ榜单暂不可用')
    body=req.get('data',{});meta=body.get('data',{})
    if meta.get('topId')!=26 or '热歌榜' not in meta.get('title',''):raise ValueError('QQ榜单标识不符')
    ranks=meta.get('song',[])
    infos={str(x.get('id')):x for x in body.get('songInfoList',[]) if isinstance(x,dict)}
    start=(page-1)*SIZE;songs=[]
    for entry in ranks[:SIZE]:
        rank=int(entry['rank'])
        if not start<rank<=start+SIZE:raise ValueError('QQ返回重复或错位分页')
        x=infos.get(str(entry['songId']),{});mid=x.get('mid','');name=x.get('name')
        if not re.fullmatch('[A-Za-z0-9]{1,80}',mid) or not name:raise ValueError('QQ曲目信息不完整')
        album=x.get('album',{});album_mid=album.get('mid','');extra={'songmid':mid,'song_id':str(x['id'])}
        songs.append({'id':mid,'source':'qq','name':text(name),'artist':'、'.join(text(s.get('name')) for s in x.get('singer',[]))[:500],'album':text(album.get('name')),'duration':str(max(0,int(x.get('interval',0)))),'extra':json.dumps(extra),'cover':('https://y.gtimg.cn/music/photo_new/T002R300x300M000'+album_mid+'.jpg') if re.fullmatch('[A-Za-z0-9]{1,80}',album_mid) else '', 'original':False})
    total=max(0,min(1000,int(meta.get('totalNum',0))))
    if not songs and start<total:raise ValueError('QQ榜单未返回本页歌曲')
    return {'songs':songs,'total':total,'has_more':start+SIZE<total and len(songs)==SIZE,'period':text(meta.get('updateTime') or meta.get('period'))}
def netease_rows(data):
    meta=data.get('result',{})
    if data.get('code')!=200 or meta.get('id')!=3778678 or '热歌榜' not in meta.get('name',''):raise ValueError('网易云榜单标识不符')
    rows=[];seen=set()
    for x in meta.get('tracks',[])[:1000]:
        sid=str(x.get('id',''));name=x.get('name')
        if not sid.isdigit() or not name:raise ValueError('网易云曲目信息不完整')
        if sid in seen:continue
        seen.add(sid);album=x.get('album',{});cover=text(album.get('picUrl','')).replace('http://','https://',1)
        rows.append({'id':sid,'source':'netease','name':text(name),'artist':'、'.join(text(s.get('name')) for s in x.get('artists',[]))[:500],'album':text(album.get('name')),'duration':str(max(0,int(x.get('duration',0))//1000)),'extra':json.dumps({'song_id':sid}),'cover':cover if urllib.parse.urlsplit(cover).hostname and urllib.parse.urlsplit(cover).hostname.endswith('.music.126.net') else '', 'original':False})
    if not rows:raise ValueError('网易云榜单暂未返回曲目')
    stamp=int(meta.get('trackUpdateTime') or meta.get('updateTime') or 0)
    return {'songs':rows,'period':time.strftime('%Y-%m-%d',time.gmtime(stamp/1000)) if stamp else '', 'total':len(rows)}
def fetch_page(source,page,refresh=False):
    now=time.monotonic();key=(source,page if source=='qq' else 0)
    with CACHE_LOCK:
        if refresh:
            for k in list(CACHE):
                if k[0]==source:CACHE.pop(k,None)
        hit=CACHE.get(key)
    if hit and now-hit[0]<TTL:result=hit[1]
    else:
        if source=='qq':
            data={'comm':{'ct':24,'cv':0},'req_0':{'module':'musicToplist.ToplistInfoServer','method':'GetDetail','param':{'topid':26,'offset':(page-1)*SIZE,'num':SIZE}}}
            result=qq_page(get_json('https://u.y.qq.com/cgi-bin/musicu.fcg?'+urllib.parse.urlencode({'data':json.dumps(data,separators=(',',':'))}),'https://y.qq.com/'),page)
        else:result=netease_rows(get_json('https://music.163.com/api/playlist/detail?id=3778678','https://music.163.com/'))
        with CACHE_LOCK:
            CACHE[key]=(time.monotonic(),result)
            while len(CACHE)>48:CACHE.popitem(last=False)
    if source=='qq':return result
    start=(page-1)*SIZE
    return dict(result,songs=result['songs'][start:start+SIZE],has_more=start+SIZE<len(result['songs']))
def handle(h,path,q,remember,policy):
    if path!=PATH:return False
    source=q.get('source','')
    try:
        page=int(q.get('page','1'))
        if source not in LOCKS or not 1<=page<=100 or q.get('refresh','0') not in ('0','1'):raise ValueError()
    except (ValueError,TypeError):h.send_json(400,{'error':'仅支持QQ或网易云热歌榜，页码为1至100'});return True
    if not policy.source_enabled(source):h.send_json(403,{'error':'该音源已禁用'});return True
    lock=LOCKS[source]
    if not lock.acquire(False):h.send_json(429,{'error':'榜单加载中，请稍后重试'});return True
    try:
        result=fetch_page(source,page,q.get('refresh')=='1' and page==1)
        if not policy.source_enabled(source):h.send_json(403,{'error':'该音源已禁用'});return True
        title=('QQ音乐' if source=='qq' else '网易云')+'热歌榜'
        h.send_json(200,dict(result,songs=[remember(s) for s in result['songs'][:SIZE]],source=source,title=title,chart_id='26' if source=='qq' else '3778678',page=page,page_size=SIZE,note='官方公开热歌榜 · '+(result['period'] or '以平台更新为准')))
    except Exception:h.send_json(502,{'error':'平台热歌榜暂不可用或请求超时，请点击重试'})
    finally:lock.release()
    return True