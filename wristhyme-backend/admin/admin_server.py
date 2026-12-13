# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: admin-app/admin_server.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from pathlib import Path
from http.cookies import SimpleCookie
from collections import OrderedDict
import json,time,threading,hmac,ipaddress,urllib.parse,os
from admin_store import Store
from admin_import import import_payload
from admin_releases import Releases, CHUNK

ORIGIN=os.getenv('ADMIN_ORIGIN','https://localhost:8443').rstrip('/')
TRUSTED_PROXIES=set(os.getenv('TRUSTED_PROXY_IPS','127.0.0.1,::1').split(','))
if urllib.parse.urlsplit(ORIGIN).scheme!='https':raise ValueError('ADMIN_ORIGIN must use HTTPS')
COOKIE='__Secure-wristhyme_admin'
LIMIT=1450000
SLOTS=threading.BoundedSemaphore(12);IMPORT=threading.BoundedSemaphore(1)
STORE=None
RELEASES=None


class Rate:
    def __init__(self):self.rows=OrderedDict();self.lock=threading.Lock()
    def allow(self,key,limit,seconds):
        now=time.monotonic()
        with self.lock:
            old=[x for x in self.rows.pop(key,[]) if x>now-seconds]
            ok=len(old)<limit
            if ok:old.append(now)
            self.rows[key]=old
            while len(self.rows)>4096:self.rows.popitem(last=False)
            return ok
RATE=Rate()


def client_ip(h):
    # Only the host gateway/loopback reverse proxy may supply real-IP. Never trust XFF.
    peer=ipaddress.ip_address(h.client_address[0]);trusted=TRUSTED_PROXIES
    value=h.headers.get('X-Real-IP','') if str(peer) in trusted else str(peer)
    try:return str(ipaddress.ip_address(value))
    except ValueError:return str(peer)


class Handler(BaseHTTPRequestHandler):
    server_version='WristhymeAdmin';sys_version=''
    def setup(self):super().setup();self.connection.settimeout(12)
    def log_message(self,*args):pass # never log passwords, tokens or request payloads
    def reply(self,status,obj=None,kind='application/json; charset=utf-8',headers=None):
        raw=json.dumps(obj,ensure_ascii=False).encode() if not isinstance(obj,bytes) else obj
        self.send_response(status)
        for k,v in {'Content-Type':kind,'Content-Length':str(len(raw)),'Cache-Control':'no-store','X-Content-Type-Options':'nosniff','X-Frame-Options':'DENY','Referrer-Policy':'no-referrer','Content-Security-Policy':"default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'",**(headers or {})}.items():self.send_header(k,v)
        self.end_headers();self.wfile.write(raw)
    def body(self,maxsize=LIMIT):
        if self.headers.get('Transfer-Encoding'):raise ValueError('不支持分块上传')
        if len(self.headers.get_all('Content-Length',[]))!=1:raise ValueError('需要明确请求长度')
        n=int(self.headers['Content-Length'])
        if not 1<=n<=maxsize:raise ValueError('请求体大小不合法')
        if self.headers.get('Content-Type','').split(';')[0].lower()!='application/json':raise ValueError('仅支持JSON')
        data=json.loads(self.rfile.read(n))
        if not isinstance(data,dict):raise ValueError('JSON必须是对象')
        return data
    def binary(self):
        if self.headers.get('Transfer-Encoding') or len(self.headers.get_all('Content-Length',[]))!=1:raise ValueError('Explicit Content-Length required')
        n=int(self.headers['Content-Length'])
        if not 1<=n<=CHUNK or self.headers.get('Content-Type','').split(';')[0]!='application/octet-stream':raise ValueError('Invalid upload chunk')
        self.connection.settimeout(60)
        raw=self.rfile.read(n)
        if len(raw)!=n:raise ValueError('Incomplete chunk')
        return raw
    def cookie(self):
        try:
            jar=SimpleCookie();jar.load(self.headers.get('Cookie',''));return jar[COOKIE].value if COOKIE in jar else ''
        except Exception:return ''
    def session(self,write=False):
        row=STORE.session(self.cookie())
        if not row:self.reply(401,{'error':'请登录管理后台'});return None
        if write and (self.headers.get('Origin')!=ORIGIN or not hmac.compare_digest(self.headers.get('X-CSRF-Token',''),row['csrf'])):
            self.reply(403,{'error':'跨站请求或CSRF校验失败'});return None
        return row
    def do_GET(self):self.dispatch(False)
    def do_POST(self):self.dispatch(True)
    def dispatch(self,write):
        if not SLOTS.acquire(False):return self.reply(429,{'error':'后台繁忙'})
        try:self.route(write)
        except (ValueError,KeyError,TypeError,OverflowError):self.reply(400,{'error':'请求参数无效，请核对格式、期限、脚本地址或校验值'})
        except (BrokenPipeError,ConnectionResetError,TimeoutError):pass
        except Exception:self.reply(503,{'error':'操作未完成，请查看私有服务日志或稍后重试'})
        finally:SLOTS.release()
    def route(self,write):
        parts=urllib.parse.urlsplit(self.path);path=parts.path;ip=client_ip(self)
        if path in ('/downloads/latest-phone.json','/downloads/latest-watch.json','/downloads/latest-desktop.json','/downloads/latest-ios.json') and not write:
            channel=path.removeprefix('/downloads/latest-').removesuffix('.json')
            feed=(RELEASES.inventory()['feeds'].get(channel) if RELEASES else None)
            if not feed:return self.reply(404,{'error':'No published release'})
            feed=dict(feed)
            for key in ('url','apkUrl'):
                if key in feed:feed[key]=ORIGIN+feed[key]
            return self.reply(200,feed)
        if path.startswith('/internal/'):
            supplied=self.headers.get('X-Admin-Internal','')
            if not write or not hmac.compare_digest(supplied,STORE.config['internal_secret']):return self.reply(404,{'error':'不存在'})
            data=self.body(65536)
            if path=='/internal/events':STORE.record(data.get('events'));return self.reply(200,{'ok':True})
            if path=='/internal/register':
                address=str(ipaddress.ip_address(data.get('ip','')))
                if data.get('consent') is not True:return self.reply(400,{'error':'需要同意匿名设备统计'})
                if STORE.banned(address):return self.reply(403,{'error':'访问受限'})
                if not RATE.allow('register:'+address,5,3600):return self.reply(429,{'error':'注册频率过高'})
                token=STORE.device_token();STORE.record([{'device':STORE.verify_device(token),'ip':address,'version':data.get('version',''),'variant':data.get('variant','')}])
                return self.reply(200,{'token':token,'device_id':STORE.verify_device(token),'online_window_seconds':300,'retention_days':30})
            if path=='/internal/forget':
                uid=STORE.verify_device(data.get('token'))
                if not uid:return self.reply(400,{'error':'设备凭证无效'})
                STORE.optout(uid);return self.reply(200,{'ok':True})
            return self.reply(404,{'error':'不存在'})
        if path in ['/admin','/admin/','/admin/app.js','/admin/i18n.js','/admin/demo.js','/admin/style.css'] and not write:
            name={'/admin':'index.html','/admin/':'index.html','/admin/app.js':'app.js','/admin/i18n.js':'i18n.js','/admin/demo.js':'demo.js','/admin/style.css':'style.css'}[path]
            kind='text/css; charset=utf-8' if name.endswith('.css') else 'text/javascript; charset=utf-8' if name.endswith('.js') else 'text/html; charset=utf-8'
            return self.reply(200,(Path(__file__).parent/'web'/name).read_bytes(),kind)
        if not path.startswith('/admin/api/'):return self.reply(404,{'error':'不存在'})
        if path=='/admin/api/login' and write:
            if self.headers.get('Origin')!=ORIGIN:return self.reply(403,{'error':'登录来源不正确'})
            if not RATE.allow('login:'+ip,8,900) or not RATE.allow('login:global',80,900):return self.reply(429,{'error':'尝试过多，15分钟后重试'})
            data=self.body(4096);login=STORE.login(data.get('username',''),data.get('password',''))
            if not login:return self.reply(401,{'error':'账号或密码不正确'})
            token,csrf=login
            return self.reply(200,{'csrf':csrf,'username':STORE.config['username']},headers={'Set-Cookie':COOKIE+'='+token+'; Path=/admin; Secure; HttpOnly; SameSite=Strict; Max-Age=28800'})
        session=self.session(write)
        if session is None:return
        if not write:
            if path=='/admin/api/session':return self.reply(200,{'csrf':session['csrf'],'username':STORE.config['username']})
            if path=='/admin/api/dashboard':return self.reply(200,STORE.dashboard(urllib.parse.parse_qs(parts.query).get('page',['1'])[0]))
            if path=='/admin/api/catalog':return self.reply(200,STORE.listing())
            if path=='/admin/api/maintenance':return self.reply(200,STORE.maintenance())
            if path=='/admin/api/releases':return self.reply(200,RELEASES.inventory())
            return self.reply(404,{'error':'不存在'})
        if path=='/admin/api/releases/chunk':
            if not RATE.allow('upload:'+hash(self.cookie()).__str__(),1024,60):return self.reply(429,{'error':'Upload rate limited'})
            q=urllib.parse.parse_qs(parts.query)
            return self.reply(200,RELEASES.chunk(q.get('id',[''])[0],int(q.get('offset',['-1'])[0]),self.binary()))
        if not RATE.allow('write:'+hash(self.cookie()).__str__(),80,60):return self.reply(429,{'error':'操作太频繁'})
        data=self.body()
        # Domain errors intentionally shown only after authenticated same-origin validation.
        try:
            if path=='/admin/api/logout':STORE.logout(self.cookie());return self.reply(200,{'ok':True},headers={'Set-Cookie':COOKIE+'=; Path=/admin; Secure; HttpOnly; SameSite=Strict; Max-Age=0'})
            if path=='/admin/api/password':STORE.change_password(data.get('old'),data.get('new'));return self.reply(200,{'ok':True,'relogin':True})
            if path=='/admin/api/ban':STORE.ban(data)
            elif path=='/admin/api/unban':STORE.unban(data.get('id'))
            elif path=='/admin/api/default-plugin':STORE.set_default_plugin(data)
            elif path=='/admin/api/plugin':STORE.edit_plugin(data)
            elif path=='/admin/api/source':STORE.save_source(data)
            elif path=='/admin/api/source/delete':STORE.delete_source(data.get('id'))
            elif path=='/admin/api/forget':STORE.forget(data.get('kind'),data.get('id'))
            elif path=='/admin/api/maintenance':STORE.set_maintenance(data)
            elif path=='/admin/api/releases/begin':return self.reply(200,RELEASES.begin(data))
            elif path=='/admin/api/releases/finish':
                result=RELEASES.finish(data.get('upload_id'))
                with STORE.db() as c:STORE.audit(c,'release_upload',result['file']['filename'],result['file']['sha256'])
                return self.reply(200,result)
            elif path=='/admin/api/releases/cancel':return self.reply(200,RELEASES.cancel(data.get('upload_id')))
            elif path=='/admin/api/releases/publish':
                result=RELEASES.publish(data)
                with STORE.db() as c:STORE.audit(c,'release_publish',data.get('channel',''),data.get('versionName',''))
                return self.reply(200,result)
            elif path=='/admin/api/releases/delete':
                result=RELEASES.delete(data.get('filename'))
                with STORE.db() as c:STORE.audit(c,'release_delete',data.get('filename',''))
                return self.reply(200,result)
            elif path=='/admin/api/import':
                if not IMPORT.acquire(False):return self.reply(429,{'error':'已有导入任务，请稍后再试'})
                try:return self.reply(200,import_payload(STORE,data))
                finally:IMPORT.release()
            else:return self.reply(404,{'error':'不存在'})
            self.reply(200,{'ok':True})
        except ValueError as exc:self.reply(400,{'error':str(exc)[:200]})


if __name__=='__main__':
    os.umask(0o077)
    STORE=Store(os.getenv('ADMIN_DATA','/data'),os.getenv('POLICY_DIR','/policy'),os.getenv('MANAGED_DIR','/managed'),os.getenv('ORIGINALS_DIR','/originals'))
    RELEASES=Releases(os.getenv('RELEASES_DIR','/releases'),os.getenv('UPLOADS_DIR','/data/uploads'))
    def cleanup_loop():
        while True:
            try:STORE.cleanup()
            except Exception:pass
            time.sleep(3600)
    threading.Thread(target=cleanup_loop,daemon=True).start()
    class Server(ThreadingHTTPServer):daemon_threads=True;request_queue_size=32
    Server((os.getenv('BIND_ADDRESS','0.0.0.0'),int(os.getenv('PORT','8780'))),Handler).serve_forever()
