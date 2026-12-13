# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/worker.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
import sys,json,time,hashlib,base64,os
import quickjs
from safenet import open_public
from pathlib import Path

def run(data):
    from plugin_registry import load_script
    verified_script,_=load_script(data.get('plugin'))
    from plugin_registry import ORIGINAL
    paths={hashlib.sha256(p.read_bytes()).hexdigest()[:16]:p for p in ORIGINAL.glob('*.js')}
    p=paths.get(data.get('plugin'))
    if not p:
        from plugin_registry import rows,ROOT
        entry=next(x for x in rows() if x['id']==data.get('plugin') and x['enabled'] and x['managed'])
        p=ROOT/entry['filename']
    script=verified_script;ctx=quickjs.Context();ctx.set_memory_limit(40*1024*1024);ctx.set_max_stack_size(1024*1024)
    requests=0
    def http(raw):
        nonlocal requests
        requests+=1
        if requests>14:return json.dumps({'error':'请求数量超限'})
        try:
            args=json.loads(raw);opt=args.get('options') or {};method=str(opt.get('method','GET')).upper()
            if method not in ('GET','POST','HEAD'):raise ValueError('不支持的请求方法')
            headers=opt.get('headers') or {};body=opt.get('body');form=opt.get('form')
            if form is not None:
                import urllib.parse
                body=urllib.parse.urlencode(form);headers['Content-Type']='application/x-www-form-urlencoded'
            elif isinstance(body,(dict,list)):
                body=json.dumps(body);headers.setdefault('Content-Type','application/json')
            if body is not None:body=str(body).encode();assert len(body)<128*1024
            with open_public(args['url'],method,headers,body,timeout=min(8,max(1,int(opt.get('timeout',5000))/1000))) as r:
                rawbody=r.read(2*1024*1024+1)
                if len(rawbody)>2*1024*1024:raise ValueError('响应过大')
                text=rawbody.decode('utf8',errors='replace')
                try:body=json.loads(text)
                except ValueError:body=text
                return json.dumps({'statusCode':r.status,'headers':dict(r.headers),'body':body},ensure_ascii=False)
        except Exception as e:return json.dumps({'error':type(e).__name__+': 第三方请求失败或被网络策略拒绝'})
    def util(raw):
        a=json.loads(raw);op=a[0]
        def bs(x,enc='utf-8'):
            if isinstance(x,list):return bytes(x)
            if enc in ('hex','base64'):return bytes.fromhex(str(x)) if enc=='hex' else base64.b64decode(x)
            return str(x).encode()
        if op=='from':out=list(bs(a[1],a[2]))
        elif op=='string':
            b=bs(a[1]);out=b.hex() if a[2]=='hex' else base64.b64encode(b).decode() if a[2]=='base64' else b.decode(errors='replace')
        elif op in ('md5','sha256'):out=hashlib.new(op,bs(a[1])).hexdigest()
        elif op=='random':out=list(os.urandom(min(int(a[1]),4096)))
        else:raise ValueError('不支持的工具接口')
        return json.dumps(out)
    ctx.add_callable('__net',http);ctx.add_callable('__util',util)
    ctx.eval('''
    globalThis.console={log(){},error(){},warn(){},info(){}};
    var timers=[],eventHandler=null,initData=null,resultData=null,jobError=null;
    globalThis.setTimeout=(f,n,...a)=>{timers.push(()=>f(...a));return timers.length};
    globalThis.clearTimeout=()=>{};globalThis.setInterval=()=>0;globalThis.clearInterval=()=>{};
    const helper=(...a)=>JSON.parse(__util(JSON.stringify(a)));
    const buf={from:(x,e='utf-8')=>helper('from',x,e),bufToString:(x,e='utf-8')=>helper('string',Array.from(x),e)};
    globalThis.Buffer={from:buf.from,isBuffer:Array.isArray};
    globalThis.btoa=x=>buf.bufToString(buf.from(x),'base64');globalThis.atob=x=>buf.bufToString(buf.from(x,'base64'));
    if(!Promise.any)Promise.any=ps=>new Promise((resolve,reject)=>{let n=ps.length;ps.forEach(p=>Promise.resolve(p).then(resolve,e=>{if(!--n)reject(e)}))});
    globalThis.lx={EVENT_NAMES:{request:'request',inited:'inited',updateAlert:'updateAlert'},env:'desktop',version:'2.9.0',
      utils:{buffer:buf,crypto:{md5:x=>helper('md5',x),sha256:x=>helper('sha256',x),randomBytes:n=>helper('random',n)}},
      on:(event,fn)=>{if(event==='request')eventHandler=fn},
      send:(event,payload)=>{if(event==='inited')initData=payload;return Promise.resolve()},
      request:(url,options,callback)=>{if(typeof options==='function'){callback=options;options={}}const r=JSON.parse(__net(JSON.stringify({url,options})));Promise.resolve().then(()=>callback(r.error?new Error(r.error):null,r,r.body));return ()=>{}},
      currentScriptInfo:{}};
    ''')
    settings={}
    try:
        settings_path=Path(os.getenv('LX_PLUGIN_SETTINGS_FILE','/plugin-settings/settings.json'))
        if settings_path.is_file() and settings_path.stat().st_size<=65536:
            key=json.loads(settings_path.read_text(encoding='utf-8')).get(p.name,'')
            if isinstance(key,str) and len(key)<=512:
                settings['apiKey']=key
    except (OSError,ValueError,TypeError,AttributeError):
        pass
    ctx.eval('lx.currentScriptInfo='+json.dumps({'name':p.stem,'version':'local','rawScript':script,'settings':settings},ensure_ascii=False))
    ctx.eval(script)
    deadline=time.monotonic()+15
    for i in range(1000):
        if ctx.eval('initData!==null'):break
        if time.monotonic()>deadline:break
        if not ctx.execute_pending_job():
            if ctx.eval('timers.length>0'):ctx.eval('timers.shift()()')
            else:break
    raw=ctx.eval('JSON.stringify(initData)');init=json.loads(raw)
    if not init or init.get('status') is False or not ctx.eval('typeof eventHandler==="function"'):raise ValueError('插件未完成初始化')
    sources=init.get('sources') or {}
    if data.get('action')=='probe':return {'state':'initialized','sources':sources,'detail':'初始化通过；不代表每首歌曲可播放'}
    source=data.get('source');action=data.get('action')
    if source not in sources or action not in sources[source].get('actions',[]):raise ValueError('插件不支持该平台或操作')
    quality=data.get('quality','128k');qualities=sources[source].get('qualitys',[])
    if action=='musicUrl' and quality not in qualities:raise ValueError('插件未声明此音质')
    ctx.eval('var payload='+json.dumps({'source':source,'action':action,'info':{'type':quality,'musicInfo':data.get('musicInfo',{})}},ensure_ascii=False))
    ctx.eval("Promise.resolve().then(()=>eventHandler(payload)).then(v=>{resultData=JSON.stringify({value:v??null})},e=>{jobError=String(e).slice(0,240)})")
    for i in range(2000):
        if ctx.eval('resultData!==null || jobError!==null'):break
        if not ctx.execute_pending_job():
            if ctx.eval('timers.length>0'):ctx.eval('timers.shift()()')
            else:break
    if ctx.eval('jobError!==null'):raise ValueError(ctx.eval('jobError'))
    result=ctx.eval('resultData')
    if result is None:raise ValueError('插件未返回结果')
    return json.loads(result)
if __name__=='__main__':
    try:print(json.dumps({'ok':True,**run(json.loads(sys.stdin.read(32768)))},ensure_ascii=False))
    except BaseException as e:
        # Do not leak script tokens or embedded API URLs to clients.
        print(json.dumps({'ok':False,'error':type(e).__name__,'detail':'插件执行失败，可能是接口离线、授权限制或不兼容的 LX 扩展'},ensure_ascii=False))
