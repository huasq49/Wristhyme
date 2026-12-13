# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/plugin_routes.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Gateway adapter: only server-known tracks are passed to unprivileged LX workers."""
import json,urllib.request,urllib.error,time,secrets,threading,re,os
from collections import OrderedDict
from safenet import open_public,target
import admin_gateway
from media_validation import prepare_audio,InvalidAudio
RUNNER=os.getenv('LX_URL','http://watch-music-lx:8770').rstrip('/')
SLOTS=threading.BoundedSemaphore(2);LOCK=threading.Lock();TICKETS=OrderedDict();RATE={};MEDIA_STATUS={}
DEFAULT_ALIAS='0000000000000000'
MAP={'netease':'wy','qq':'tx','kugou':'kg','kuwo':'kw','migu':'mg','jamendo':'jamendo'}
def runtime(path,payload=None):
    req=urllib.request.Request(RUNNER+path,data=json.dumps(payload).encode() if payload else None,headers={'Content-Type':'application/json'})
    with urllib.request.urlopen(req,timeout=32) as r:return json.loads(r.read(2*1024*1024))
def handle(h,path,q,get_song,audio_mime):
    if path not in ('/api/plugins','/api/plugin_probe','/api/plugin_resolve','/api/plugin_media','/api/plugin_lyric'):return False
    if path=='/api/plugins':
        try:
            catalog=runtime('/plugins')
            with LOCK:
                catalog['plugins']=[p for p in catalog.get('plugins',[]) if admin_gateway.plugin_enabled(p['id'])]
                for item in catalog.get('plugins',[]):
                    if item['id'] in MEDIA_STATUS:item.update(MEDIA_STATUS[item['id']])
            default=admin_gateway.default_plugin()
            catalog['default_plugin']=default
            chosen=next((p for p in catalog['plugins'] if p['id']==default),None)
            if chosen:
                catalog['plugins'].insert(0,dict(chosen,id=DEFAULT_ALIAS,name='跟随后台默认 · '+chosen['name'],is_default=True,target_plugin=default))
            h.send_json(200,catalog)
        except Exception:h.send_json(503,{'error':'插件运行服务暂不可用','plugins':[]})
        return True
    if not SLOTS.acquire(False):h.send_json(429,{'error':'插件服务繁忙，请稍后重试'});return True
    try:
        if path=='/api/plugin_media':
            with LOCK:item=TICKETS.get(q.get('ticket',''))
            if not item or item['expiry']<time.time():h.send_json(410,{'error':'播放链接已过期，请重新选择歌曲'});return True
            if not admin_gateway.plugin_enabled(item['plugin']) or not admin_gateway.source_enabled(item['source']):h.send_json(403,{'error':'插件或音源已禁用'});return True
            headers={}
            if h.headers.get('Range'):
                if not re.fullmatch(r'bytes=\d*-\d*',h.headers['Range']):h.send_json(416,{'error':'无效 Range'});return True
                headers['Range']=h.headers['Range']
            with open_public(item['url'],headers=headers,timeout=15) as r:
                if r.status not in (200,206):
                    with LOCK:MEDIA_STATUS[item['plugin']]={'status':'failed','detail':'上次实际取流被第三方拒绝；可重新检测或换源'}
                    h.send_json(502,{'error':'第三方拒绝音频访问','upstream_status':r.status});return True
                try:
                    kind,prefix=prepare_audio(r,item['source'],audio_mime,
                        lambda:open_public(item['url'],headers={'Range':'bytes=0-511'},timeout=15))
                except InvalidAudio as exc:
                    print('media_validation_failed plugin',item['source'],str(exc),flush=True)
                    h.send_json(502,{'error':'插件返回的不是有效音频，或续传资源已变化'});return True
                extra={k:r.getheader(k) for k in ('Content-Range','Accept-Ranges','ETag','Last-Modified') if r.getheader(k)}
                h.headers_out(r.status,kind,r.getheader('Content-Length'),extra);h._stream_started=True
                with LOCK:MEDIA_STATUS[item['plugin']]={'status':'initialized','detail':'已验证本次音频取流；不保证其他曲目可播'}
                h.wfile.write(prefix)
                while True:
                    block=r.read(65536)
                    if not block:break
                    h.wfile.write(block)
            return True
        if q.get('consent')!='1':h.send_json(400,{'error':'请先同意第三方服务提示'});return True
        ip=admin_gateway.real_ip(h)
        with LOCK:
            recent=[t for t in RATE.get(ip,[]) if t>time.time()-60]
            if len(recent)>=24:h.send_json(429,{'error':'操作频繁，请稍后重试'});return True
            RATE[ip]=recent+[time.time()]
            if len(RATE)>2048:RATE.clear()
        plugin=q.get('plugin','')
        if plugin in ('', 'default', DEFAULT_ALIAS):
            plugin=admin_gateway.default_plugin()
            if not plugin:h.send_json(503,{'error':'未设置默认解析插件或没有已启用插件，请在后台设置或手动选择'});return True
        if not re.fullmatch('[a-f0-9]{16}',plugin):h.send_json(400,{'error':'插件标识无效'});return True
        if not admin_gateway.plugin_enabled(plugin):h.send_json(403,{'error':'插件已禁用或不存在'});return True
        if path=='/api/plugin_probe':
            with LOCK:MEDIA_STATUS.pop(plugin,None)
            answer=runtime('/run',{'plugin':plugin,'action':'probe'})
            h.send_json(200 if answer.get('ok') else 422,answer);return True
        song=get_song(q.get('key',''))
        if not song:h.send_json(410,{'error':'歌曲结果已过期，请重新搜索'});return True
        if not admin_gateway.source_enabled(song['source']):h.send_json(403,{'error':'音源已禁用'});return True
        source=MAP.get(song['source'])
        if not source:h.send_json(400,{'error':'该平台不支持 LX 插件，请选择默认解析'});return True
        try:extra=json.loads(song.get('extra') or '{}')
        except ValueError:extra={}
        info={'name':song['name'],'singer':song['artist'],'songmid':song['id'],'id':song['id'],'albumName':song.get('album',''),'interval':song.get('duration','')}
        if source=='kg':info['hash']=song['id']
        if source=='mg':info['copyrightId']=song['id']
        if isinstance(extra,dict):
            for key in ('albumId','albumMid','strMediaMid','albumAudioId','_types','types','hash','songmid','copyrightId'):
                if key in extra:info[key]=extra[key]
        action='lyric' if path.endswith('_lyric') else 'musicUrl'
        answer=runtime('/run',{'plugin':plugin,'source':source,'action':action,'quality':q.get('quality','128k'),'musicInfo':info})
        if not answer.get('ok'):h.send_json(422,{'error':answer.get('detail','插件执行失败')});return True
        value=answer.get('value')
        if action=='lyric':h.send_json(200,{'lyric':value.get('lyric','') if isinstance(value,dict) else value if isinstance(value,str) else ''});return True
        url=value.get('url') if isinstance(value,dict) else value
        if not isinstance(url,str) or not url:raise ValueError('插件未返回音频地址')
        target(url)
        ticket=secrets.token_urlsafe(24)
        with LOCK:
            TICKETS[ticket]={'url':url,'source':song['source'],'plugin':plugin,'expiry':time.time()+3600}
            while len(TICKETS)>512:TICKETS.popitem(last=False)
        h.send_json(200,{'url':'/api/plugin_media?ticket='+ticket,'plugin':plugin,'state':'resolved','expires_in':3600})
    except Exception:
        if not getattr(h,'_stream_started',False):h.send_json(502,{'error':'插件服务或第三方接口失败，请查看插件详情或切换解析'})
    finally:SLOTS.release()
    return True
