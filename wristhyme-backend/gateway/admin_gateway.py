# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: app/admin_gateway.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Read-only policy enforcement + bounded asynchronous API-activity reporting."""
from pathlib import Path
from collections import OrderedDict
import json,time,threading,queue,urllib.request,urllib.error,ipaddress,hmac,hashlib,re,os
POLICY=Path(os.getenv('POLICY_FILE','/app/admin-policy/policy.json'));SECRET_FILE=Path(os.getenv('ADMIN_SECRET_FILE','/keys/admin-internal.json'))
ADMIN_URL=os.getenv('ADMIN_URL','http://watch-music-admin:8780').rstrip('/')
TRUSTED_PROXIES=set(os.getenv('TRUSTED_PROXY_IPS','127.0.0.1,::1').split(','))
LOCK=threading.RLock();CACHE=None;STAMP=None;SECRET=None;STARTED=False
EVENTS=queue.Queue(1024);RECENT=OrderedDict()


def config():
    global SECRET
    if SECRET is None:SECRET=json.loads(SECRET_FILE.read_text())['internal_secret']
    return SECRET


def policy():
    global CACHE,STAMP
    with LOCK:
        stat=POLICY.stat();stamp=(stat.st_mtime_ns,stat.st_size)
        if stamp!=STAMP:
            data=json.loads(POLICY.read_text())
            if data.get('schema')!=1 or not isinstance(data.get('bans'),list) or not isinstance(data.get('sources'),list) or not isinstance(data.get('plugins'),dict):raise ValueError('Invalid policy')
            CACHE=data;STAMP=stamp
        return CACHE


def real_ip(h):
    peer=str(ipaddress.ip_address(h.client_address[0]))
    raw=h.headers.get('X-Real-IP',peer) if peer in TRUSTED_PROXIES else peer
    try:return str(ipaddress.ip_address(raw))
    except ValueError:return peer


def device_id(token):
    if not isinstance(token,str) or not re.fullmatch(r'[a-f0-9]{32}\.[a-f0-9]{64}',token):return None
    uid,signature=token.split('.')
    want=hmac.new(bytes.fromhex(config()),('device:'+uid).encode(),hashlib.sha256).hexdigest()
    return uid if hmac.compare_digest(want,signature) else None


def is_banned(data,ip,uid):
    address=ipaddress.ip_address(ip);now=time.time()
    for ban in data['bans']:
        if ban['expires'] and ban['expires']<=now:continue
        if ban['kind']=='device' and uid==ban['target']:return True
        if ban['kind']=='ip' and address in ipaddress.ip_network(ban['target']):return True
    return False


def internal(path,data):
    req=urllib.request.Request(ADMIN_URL+'/internal/'+path,data=json.dumps(data).encode(),headers={'Content-Type':'application/json','X-Admin-Internal':config()})
    try:
        with urllib.request.urlopen(req,timeout=2) as r:return r.status,json.loads(r.read(65536))
    except urllib.error.HTTPError as exc:
        return exc.code,json.loads(exc.read(65536))


def worker():
    while True:
        first=EVENTS.get();batch=[first]
        for _ in range(63):
            try:batch.append(EVENTS.get_nowait())
            except queue.Empty:break
        try:internal('events',{'events':batch})
        except Exception:pass # reporting loss must not hang media requests; no unbounded retries
        finally:
            for _ in batch:EVENTS.task_done()


def observe(h,ip,uid):
    global STARTED
    version=h.headers.get('X-Wristhyme-Version','')[:32];variant=h.headers.get('X-Wristhyme-Variant','')[:16]
    key=uid or ip;now=time.monotonic()
    with LOCK:
        if key in RECENT and now-RECENT[key]<30:return
        RECENT[key]=now;RECENT.move_to_end(key)
        while len(RECENT)>4096:RECENT.popitem(last=False)
        if not STARTED:threading.Thread(target=worker,daemon=True).start();STARTED=True
    try:EVENTS.put_nowait({'ip':ip,'device':uid,'version':version,'variant':variant})
    except queue.Full:pass


def before(h,path,q):
    if not path.startswith('/api/'):return False
    try:
        data=policy();ip=real_ip(h);uid=device_id(h.headers.get('X-Wristhyme-Device',''))
        if path not in ['/api/device/privacy','/api/device/forget'] and is_banned(data,ip,uid):h.send_json(403,{'error':'设备或IP已被管理员限制访问','code':'access_blocked'});return True
        maintenance=data.get('maintenance',{})
        if path not in ('/api/health','/api/device/privacy','/api/device/forget') and maintenance.get('enabled') and (not maintenance.get('paths') or path in maintenance['paths']):
            h.send_json(503,{'error':maintenance.get('message','Service under maintenance'),'code':'maintenance'}, {'Retry-After':str(maintenance.get('retry_after',300))});return True
        if path not in ['/api/health','/api/device/privacy','/api/device/forget','/api/device/register']:observe(h,ip,uid)
        if path=='/api/device/privacy':
            h.send_json(200,{'consent_required':True,'fields':['random_installation_id','last_ip','app_version','variant','last_activity'],'retention_days':30,'online_seconds':300,'legacy_ip_statistics':True,'note':'不采集硬件标识、音乐内容或关键词。匿名ID不是物理设备身份；清除数据可改变。'});return True
        if path=='/api/sources':
            h.send_json(200,{'sources':[{'id':x['id'],'name':x['name'],'backend':x['backend'],'plugin':x['plugin'] if plugin_enabled(x['plugin']) else ''} for x in sorted(data['sources'],key=lambda x: ['qq','netease','kugou','kuwo','migu','soda','bilibili'].index(x['id']) if x['id'] in ['qq','netease','kugou','kuwo','migu','soda','bilibili'] else 99) if x['enabled'] and source_enabled(x['backend'])], 'catalog_revision':data['updated'],'default_plugin':default_plugin()});return True
        if q.get('source'):
            entry=next((x for x in data['sources'] if x['id']==q['source']),None)
            if entry:
                if not entry['enabled']:h.send_json(403,{'error':'该音源已禁用'});return True
                q['source']=entry['backend']
            if not source_enabled(q['source']):h.send_json(403,{'error':'该平台已禁用'});return True
        return False
    except Exception:
        h.send_json(503,{'error':'访问策略暂不可用，请稍后重试'});return True


def source_enabled(source):
    entry=next((x for x in policy()['sources'] if x['id']==source and x.get('builtin')),None)
    return bool(entry['enabled']) if entry else True


def default_plugin():
    data=policy();uid=data.get('effective_default_plugin','')
    return uid if uid and data['plugins'].get(uid,{}).get('enabled') else ''
def plugin_enabled(uid):return bool(policy()['plugins'].get(uid,{}).get('enabled',False))


def device_post(h,path):
    if path not in ['/api/device/register','/api/device/heartbeat','/api/device/forget']:return False
    try:
        if before(h,path,{}):return True
        if h.headers.get('Transfer-Encoding') or len(h.headers.get_all('Content-Length',[]))!=1:raise ValueError()
        n=int(h.headers.get('Content-Length','0'))
        if not 1<=n<=4096 or h.headers.get('Content-Type','').split(';')[0]!='application/json':raise ValueError()
        h.connection.settimeout(8);data=json.loads(h.rfile.read(n))
        if not isinstance(data,dict):raise ValueError()
        token=h.headers.get('X-Wristhyme-Device','');uid=device_id(token)
        if path.endswith('/register'):
            code,result=internal('register',{'ip':real_ip(h),'consent':data.get('consent') is True,'version':str(data.get('version',''))[:32],'variant':str(data.get('variant',''))[:16]})
            h.send_json(code,result)
        elif not uid:h.send_json(401,{'error':'需要有效匿名设备凭证'})
        elif path.endswith('/forget'):
            code,result=internal('forget',{'token':token});h.send_json(code,result)
        else:
            observe(h,real_ip(h),uid);h.send_json(200,{'ok':True,'online_seconds':300})
    except (ValueError,TypeError):h.send_json(400,{'error':'请求参数无效'})
    except Exception:h.send_json(503,{'error':'设备统计服务暂不可用'})
    return True
