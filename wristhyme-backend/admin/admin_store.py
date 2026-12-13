# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: admin-app/admin_store.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Private admin state. No hardware IDs, music keywords, media URLs or client cookies stored."""
from pathlib import Path
import sqlite3,contextlib,hashlib,hmac,secrets,time,json,os,ipaddress,re,threading

SCHEMA='''
CREATE TABLE IF NOT EXISTS statistics_optouts(id_hash TEXT PRIMARY KEY,expires INTEGER);
CREATE TABLE IF NOT EXISTS settings(key TEXT PRIMARY KEY,value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS sessions(token TEXT PRIMARY KEY,csrf TEXT,expires INTEGER);
CREATE TABLE IF NOT EXISTS visits(kind TEXT,id TEXT,ip TEXT,first INTEGER,last INTEGER,requests INTEGER,version TEXT,variant TEXT,PRIMARY KEY(kind,id));
CREATE TABLE IF NOT EXISTS bans(id TEXT PRIMARY KEY,kind TEXT,target TEXT,reason TEXT,created INTEGER,expires INTEGER);
CREATE TABLE IF NOT EXISTS plugins(id TEXT PRIMARY KEY,name TEXT,version TEXT,sha256 TEXT,filename TEXT,managed INTEGER,enabled INTEGER,origin TEXT,created INTEGER);
CREATE TABLE IF NOT EXISTS sources(id TEXT PRIMARY KEY,name TEXT,backend TEXT,plugin TEXT,enabled INTEGER,builtin INTEGER);
CREATE TABLE IF NOT EXISTS audit(id INTEGER PRIMARY KEY AUTOINCREMENT,at INTEGER,action TEXT,target TEXT,detail TEXT);
'''
BUILTINS={'netease':'网易云音乐','qq':'QQ音乐','kugou':'酷狗音乐','kuwo':'酷我音乐','bilibili':'哔哩哔哩 · 视频音频','soda':'汽水音乐','migu':'咪咕','qianqian':'千千音乐','joox':'JOOX','jamendo':'Jamendo','fivesing':'5sing','apple':'Apple Music'}


def text(value,limit=80,required=True):
    if not isinstance(value,str) or len(value)>limit or any(ord(c)<32 for c in value):raise ValueError('文本格式或长度不正确')
    value=value.strip()
    if required and not value:raise ValueError('必填字段不能为空')
    return value


def atomic(path,data,mode=0o640):
    path=Path(path);p=path.with_name(path.name+'.tmp-'+secrets.token_hex(5))
    try:
        with p.open('xb') as f:f.write(data);f.flush();os.fsync(f.fileno())
        p.chmod(mode);os.replace(p,path)
    finally:
        if p.exists():p.unlink()


def digest_password(password,salt):
    return hashlib.scrypt(password.encode(),salt=bytes.fromhex(salt),n=16384,r=8,p=1).hex()


class Store:
    def __init__(self,data,policy,managed,originals,clock=time.time):
        self.data=Path(data);self.policy=Path(policy);self.managed=Path(managed);self.originals=Path(originals);self.clock=clock
        self.lock=threading.RLock()
        for p in [self.data,self.policy,self.managed]:p.mkdir(parents=True,exist_ok=True)
        self.config=json.loads((self.data/'config.json').read_text())
        self.secret=bytes.fromhex(self.config['internal_secret'])
        with self.db() as c:
            c.executescript(SCHEMA)
            for k,v in BUILTINS.items():c.execute('INSERT OR IGNORE INTO sources VALUES(?,?,?,?,?,?)',(k,v,k,'',1,1))
            c.execute('DELETE FROM sessions WHERE expires<=?',(self.now(),))
        self.seed();self.project()
    def cleanup(self):
        with self.db() as c:
            c.execute('DELETE FROM visits WHERE last<?',(self.now()-30*86400,))
            c.execute('DELETE FROM sessions WHERE expires<=?',(self.now(),))
            c.execute('DELETE FROM statistics_optouts WHERE expires<=?',(self.now(),))
            c.execute('DELETE FROM audit WHERE at<?',(self.now()-30*86400,))
    def now(self):return int(self.clock())
    @contextlib.contextmanager
    def db(self):
        c=sqlite3.connect(self.data/'admin.sqlite3',timeout=4);c.row_factory=sqlite3.Row
        try:
            c.execute('PRAGMA busy_timeout=4000');yield c;c.commit()
        except Exception:c.rollback();raise
        finally:c.close()
    def audit(self,c,action,target='',detail=''):
        c.execute('INSERT INTO audit(at,action,target,detail) VALUES(?,?,?,?)',(self.now(),action,target[:160],detail[:300]))
        c.execute('DELETE FROM audit WHERE id NOT IN (SELECT id FROM audit ORDER BY id DESC LIMIT 10000)')
    def seed(self):
        # Read original files only; importing metadata does not execute scripts.
        with self.db() as c:
            for p in sorted(self.originals.glob('*.js')):
                if p.is_symlink() or p.stat().st_size>2*1024*1024:continue
                raw=p.read_bytes();sha=hashlib.sha256(raw).hexdigest();head=raw.decode('utf-8-sig','replace')[:3000]
                def meta(key):
                    m=re.search(r'@'+key+r'\s+([^\r\n]+)',head);return m.group(1).strip()[:80] if m else ''
                c.execute('INSERT OR IGNORE INTO plugins VALUES(?,?,?,?,?,?,?,?,?)',(sha[:16],meta('name') or p.stem[:80],meta('version'),sha,p.name,0,1,'original-local',self.now()))
    def project(self):
        with self.lock,self.db() as c:
            bans=[dict(x) for x in c.execute('SELECT * FROM bans WHERE expires=0 OR expires>?',(self.now(),))]
            plugins=[dict(x) for x in c.execute('SELECT * FROM plugins ORDER BY created,id')]
            sources=[dict(x) for x in c.execute('SELECT * FROM sources ORDER BY builtin DESC,id')]
            configured=self._default(c)
            enabled=[p['id'] for p in plugins if p['enabled']]
            effective=(configured if configured in enabled else next(iter(enabled),'')) if configured else ''
            runtime={'schema':1,'plugins':plugins,'updated':self.now()}
            policy={'schema':1,'bans':bans,'sources':sources,'plugins':{p['id']:{'name':p['name'],'enabled':bool(p['enabled'])} for p in plugins},'updated':self.now()}
            policy.update(default_plugin=configured,effective_default_plugin=effective)
            policy['maintenance']=self.maintenance(c)
            atomic(self.managed/'registry.json',json.dumps(runtime,ensure_ascii=False).encode(),0o644)
            atomic(self.policy/'policy.json',json.dumps(policy,ensure_ascii=False).encode(),0o644)
    def login(self,user,password):
        if not isinstance(password,str) or not 12<=len(password)<=256:password='invalid-password'
        valid=hmac.compare_digest(digest_password(password,self.config['salt']),self.config['password_hash'])
        if not valid or not hmac.compare_digest(str(user),self.config['username']):return None
        token=secrets.token_urlsafe(32);csrf=secrets.token_urlsafe(32)
        with self.db() as c:
            c.execute('DELETE FROM sessions WHERE expires<=?',(self.now(),))
            c.execute('INSERT INTO sessions VALUES(?,?,?)',(hashlib.sha256(token.encode()).hexdigest(),csrf,self.now()+8*3600))
            c.execute('DELETE FROM sessions WHERE token NOT IN (SELECT token FROM sessions ORDER BY expires DESC LIMIT 20)')
            self.audit(c,'login')
        return token,csrf
    def session(self,token):
        if not isinstance(token,str) or len(token)>100:return None
        with self.db() as c:
            row=c.execute('SELECT csrf,expires FROM sessions WHERE token=? AND expires>?',(hashlib.sha256(token.encode()).hexdigest(),self.now())).fetchone()
            return dict(row) if row else None
    def logout(self,token):
        with self.db() as c:c.execute('DELETE FROM sessions WHERE token=?',(hashlib.sha256(token.encode()).hexdigest(),));self.audit(c,'logout')
    def change_password(self,old,new):
        if not isinstance(new,str) or not 16<=len(new)<=128:raise ValueError('新密码需16至128字符')
        if not isinstance(old,str) or len(old)>256 or not hmac.compare_digest(digest_password(old,self.config['salt']),self.config['password_hash']):raise ValueError('原密码不正确')
        with self.lock:
            cfg=dict(self.config,salt=secrets.token_hex(16));cfg['password_hash']=digest_password(new,cfg['salt'])
            atomic(self.data/'config.json',json.dumps(cfg).encode(),0o600);self.config=cfg
            with self.db() as c:c.execute('DELETE FROM sessions');self.audit(c,'password_changed')
    def device_token(self):
        uid=secrets.token_hex(16);mac=hmac.new(self.secret,('device:'+uid).encode(),hashlib.sha256).hexdigest();return uid+'.'+mac
    def verify_device(self,token):
        if not isinstance(token,str) or not re.fullmatch(r'[a-f0-9]{32}\.[a-f0-9]{64}',token):return None
        uid,mac=token.split('.');want=hmac.new(self.secret,('device:'+uid).encode(),hashlib.sha256).hexdigest()
        return uid if hmac.compare_digest(want,mac) else None
    def banned(self,ip,device=None):
        address=ipaddress.ip_address(ip)
        with self.db() as c:
            for row in c.execute('SELECT kind,target FROM bans WHERE expires=0 OR expires>?',(self.now(),)):
                if row['kind']=='ip' and address in ipaddress.ip_network(row['target']):return True
                if row['kind']=='device' and device==row['target']:return True
        return False
    def record(self,events):
        if not isinstance(events,list) or len(events)>128:raise ValueError('事件批次无效')
        with self.db() as c:
            for e in events:
                if not isinstance(e,dict):continue
                try:ip=str(ipaddress.ip_address(e.get('ip','')))
                except ValueError:continue
                device=e.get('device') if re.fullmatch(r'[a-f0-9]{32}',str(e.get('device',''))) else None
                if device and c.execute('SELECT 1 FROM statistics_optouts WHERE id_hash=? AND expires>?',(hashlib.sha256(device.encode()).hexdigest(),self.now())).fetchone():continue
                kind='device' if device else 'legacy_ip';uid=device or hmac.new(self.secret,('ip:'+ip).encode(),hashlib.sha256).hexdigest()[:32]
                now=self.now();version=str(e.get('version',''))[:32];variant=str(e.get('variant',''))[:16]
                c.execute('''INSERT INTO visits VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(kind,id) DO UPDATE SET ip=excluded.ip,last=excluded.last,requests=visits.requests+1,version=CASE WHEN excluded.version='' THEN visits.version ELSE excluded.version END,variant=CASE WHEN excluded.variant='' THEN visits.variant ELSE excluded.variant END''',(kind,uid,ip,now,now,1,version,variant))
            c.execute('DELETE FROM visits WHERE last<?',(self.now()-30*86400,))
            c.execute('DELETE FROM visits WHERE rowid NOT IN (SELECT rowid FROM visits ORDER BY last DESC LIMIT 50000)')
    def dashboard(self,page=1):
        page=max(1,min(1000,int(page)));now=self.now()
        with self.db() as c:
            rows=[dict(x) for x in c.execute('SELECT * FROM visits WHERE last>? ORDER BY last DESC LIMIT 100 OFFSET ?',(now-30*86400,(page-1)*100))]
            stats={}
            for kind in ['device','legacy_ip']:
                stats[kind]={k:c.execute('SELECT count(*) FROM visits WHERE kind=? AND last>?',(kind,now-age)).fetchone()[0] for k,age in [('retained',30*86400),('today_active',86400),('online',300)]}
            for row in rows:row['online']=row['last']>now-300
            return {'stats':stats,'devices':rows,'page':page,'online_window_seconds':300,'retention_days':30,'notice':'设备=自愿注册的匿名安装实例，不是人数/物理设备；旧客户端仅记录独立IP，不能据此统计用户。在线=最近5分钟API活动。无硬件指纹、关键词或播放内容采集。'}
    def listing(self):
        with self.db() as c:
            return {'default_plugin':self._default(c),'effective_default_plugin':self._effective_default(c),'plugins':[dict(x) for x in c.execute('SELECT * FROM plugins ORDER BY created DESC')],'sources':[dict(x) for x in c.execute('SELECT * FROM sources ORDER BY builtin DESC,id')],'bans':[dict(x) for x in c.execute('SELECT * FROM bans ORDER BY created DESC LIMIT 500')],'audit':[dict(x) for x in c.execute('SELECT * FROM audit ORDER BY id DESC LIMIT 100')]}
    def _default(self,c):
        row=c.execute("SELECT value FROM settings WHERE key='default_plugin'").fetchone()
        return row[0] if row else ''
    def maintenance(self,c=None):
        if c is None:
            with self.db() as conn:return self.maintenance(conn)
        row=c.execute("SELECT value FROM settings WHERE key='maintenance'").fetchone()
        return json.loads(row[0]) if row else {'enabled':False,'message':'服务维护中，请稍后重试','retry_after':300,'paths':[]}
    def set_maintenance(self,data):
        enabled=data.get('enabled');message=text(data.get('message','服务维护中，请稍后重试'),200)
        retry=data.get('retry_after',300);paths=data.get('paths',[])
        allowed={'/api/search','/api/playlist_search','/api/playlist','/api/watch/search','/api/watch/recommend','/api/watch/playlist','/api/charts/hot','/api/media','/api/lyric','/api/inspect','/api/snapshot','/api/restore','/api/playback_status','/api/plugins','/api/plugin_probe','/api/plugin_resolve','/api/plugin_media','/api/plugin_lyric','/api/sources'}
        if not isinstance(enabled,bool) or isinstance(retry,bool) or not isinstance(retry,int) or not 30<=retry<=86400:raise ValueError('Invalid maintenance settings')
        if not isinstance(paths,list) or len(paths)>len(allowed) or any(not isinstance(p,str) or p not in allowed for p in paths):raise ValueError('Invalid maintenance paths')
        value={'enabled':enabled,'message':message,'retry_after':retry,'paths':list(dict.fromkeys(paths))}
        with self.lock,self.db() as c:
            c.execute("INSERT INTO settings VALUES('maintenance',?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",(json.dumps(value,ensure_ascii=False),))
            self.audit(c,'maintenance','api','enabled='+str(enabled))
        self.project()
    def _effective_default(self,c):
        configured=self._default(c)
        if not configured:return ''
        row=c.execute('SELECT id FROM plugins WHERE id=? AND enabled=1',(configured,)).fetchone()
        if not row:row=c.execute('SELECT id FROM plugins WHERE enabled=1 ORDER BY created,id LIMIT 1').fetchone()
        return row[0] if row else ''
    def set_default_plugin(self,data):
        uid=text(data.get('id',''),16,False)
        with self.lock,self.db() as c:
            if uid:
                row=c.execute('SELECT * FROM plugins WHERE id=? AND enabled=1',(uid,)).fetchone()
                if not row:raise ValueError('只能设置已启用的插件')
                p=(self.managed if row['managed'] else self.originals)/row['filename']
                if p.is_symlink() or not p.is_file() or hashlib.sha256(p.read_bytes()).hexdigest()!=row['sha256']:raise ValueError('插件文件缺失或哈希不一致')
            c.execute("INSERT INTO settings VALUES('default_plugin',?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",(uid,))
            self.audit(c,'default_plugin',uid,'设置默认解析插件' if uid else '清除默认解析插件')
        self.project()
    def ban(self,data):
        kind=data.get('kind');target=text(data.get('target'),100)
        if kind=='ip':
            network=ipaddress.ip_network(target,strict=False)
            if network.prefixlen<(16 if network.version==4 else 32):raise ValueError('封禁网段过大：IPv4至少/16，IPv6至少/32')
            target=str(network)
        elif kind=='device':
            if not re.fullmatch('[a-f0-9]{32}',target):raise ValueError('设备ID无效')
        else:raise ValueError('封禁类型无效')
        reason=text(data.get('reason',''),200,False);hours=data.get('hours',24)
        if isinstance(hours,bool) or not isinstance(hours,int) or not 0<=hours<=8760:raise ValueError('期限为0（永久）至8760小时')
        with self.lock,self.db() as c:
            if c.execute('SELECT count(*) FROM bans').fetchone()[0]>=2000:raise ValueError('封禁条数已达上限，请清理')
            c.execute('DELETE FROM bans WHERE kind=? AND target=?',(kind,target));c.execute('INSERT INTO bans VALUES(?,?,?,?,?,?)',(secrets.token_hex(8),kind,target,reason,self.now(),self.now()+hours*3600 if hours else 0));self.audit(c,'ban_'+kind,target,reason)
        self.project()
    def unban(self,uid):
        uid=text(uid,32)
        with self.lock,self.db() as c:c.execute('DELETE FROM bans WHERE id=?',(uid,));self.audit(c,'unban',uid)
        self.project()
    def edit_plugin(self,data):
        uid=text(data.get('id'),16);name=text(data.get('name'),80);enabled=data.get('enabled')
        if not isinstance(enabled,bool):raise ValueError('启用状态无效')
        with self.lock,self.db() as c:
            row=c.execute('SELECT * FROM plugins WHERE id=?',(uid,)).fetchone()
            if not row:raise ValueError('插件不存在')
            if enabled and not row['enabled'] and data.get('trust') is not True:raise ValueError('启用前必须确认信任第三方脚本')
            if enabled:
                p=(self.managed if row['managed'] else self.originals)/row['filename']
                if not p.is_file() or p.is_symlink() or hashlib.sha256(p.read_bytes()).hexdigest()!=row['sha256']:raise ValueError('插件文件缺失或哈希不一致')
            c.execute('UPDATE plugins SET name=?,enabled=? WHERE id=?',(name,int(enabled),uid));self.audit(c,'plugin_update',uid,'enabled='+str(enabled)+' name='+name)
        self.project()
    def save_source(self,data):
        uid=data.get('id') or 'custom_'+secrets.token_hex(6);uid=text(uid,48)
        if not re.fullmatch('[a-z0-9_]{1,48}',uid):raise ValueError('音源ID无效')
        name=text(data.get('name'),80);backend=data.get('backend');plugin=data.get('plugin','');enabled=data.get('enabled')
        if backend not in BUILTINS or not isinstance(enabled,bool):raise ValueError('只支持现有平台适配器；未知平台需要另写适配代码')
        with self.lock,self.db() as c:
            old=c.execute('SELECT builtin,backend FROM sources WHERE id=?',(uid,)).fetchone()
            if old and old['builtin'] and old['backend']!=backend:raise ValueError('不能替换内置平台身份')
            if not old and c.execute('SELECT count(*) FROM sources').fetchone()[0]>=100:raise ValueError('音源上限100')
            if plugin and not c.execute('SELECT 1 FROM plugins WHERE id=?',(plugin,)).fetchone():raise ValueError('关联插件不存在')
            c.execute('INSERT INTO sources VALUES(?,?,?,?,?,0) ON CONFLICT(id) DO UPDATE SET name=excluded.name,backend=excluded.backend,plugin=excluded.plugin,enabled=excluded.enabled',(uid,name,backend,plugin,int(enabled)));self.audit(c,'source_save',uid,name)
        self.project()
    def delete_source(self,uid):
        with self.lock,self.db() as c:
            row=c.execute('SELECT builtin FROM sources WHERE id=?',(uid,)).fetchone()
            if row and row['builtin']:raise ValueError('内置音源只能禁用或改名')
            c.execute('DELETE FROM sources WHERE id=?',(uid,));self.audit(c,'source_delete',uid)
        self.project()
    def forget(self,kind,uid):
        if kind not in ['device','legacy_ip'] or not re.fullmatch('[a-f0-9]{32}',str(uid)):raise ValueError('记录无效')
        with self.db() as c:c.execute('DELETE FROM visits WHERE kind=? AND id=?',(kind,uid));self.audit(c,'forget_statistics',uid,kind)
    def optout(self,uid):
        if not re.fullmatch('[a-f0-9]{32}',str(uid)):raise ValueError('设备凭证无效')
        # Keep only a one-way tombstone for 30 days, to discard queued/in-flight events.
        with self.lock,self.db() as c:
            c.execute('DELETE FROM statistics_optouts WHERE expires<=?',(self.now(),))
            c.execute('INSERT OR REPLACE INTO statistics_optouts VALUES(?,?)',(hashlib.sha256(uid.encode()).hexdigest(),self.now()+30*86400))
            c.execute('DELETE FROM visits WHERE kind=? AND id=?',('device',uid))
            self.audit(c,'device_statistics_optout')
