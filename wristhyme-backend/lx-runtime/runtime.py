# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/runtime.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from pathlib import Path
import json,hashlib,re,subprocess,sys,threading,time,resource,os
from plugin_registry import catalog
SLOTS=threading.BoundedSemaphore(2);STATE={};LOCK=threading.Lock()
def limits():
    resource.setrlimit(resource.RLIMIT_CPU,(8,8));resource.setrlimit(resource.RLIMIT_AS,(180*1024*1024,180*1024*1024));resource.setrlimit(resource.RLIMIT_FSIZE,(1024*1024,1024*1024));resource.setrlimit(resource.RLIMIT_NOFILE,(32,32))
class Handler(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def reply(self,status,obj):
        b=json.dumps(obj,ensure_ascii=False).encode();self.send_response(status);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(b)));self.end_headers();self.wfile.write(b)
    def do_GET(self):
        if self.path!='/plugins':return self.reply(404,{'error':'not found'})
        with LOCK:items=[dict(p,**STATE.get(p['id'],{'status':'imported','detail':'已导入服务器，尚未运行检测','sources':{}})) for p in catalog()]
        self.reply(200,{'plugins':items,'runtime':'quickjs-isolated-process','notice':'启用后第三方将获得服务器IP和当前歌曲信息；不读取或上传设备本地音乐库。'})
    def do_POST(self):
        if self.path!='/run':return self.reply(404,{'error':'not found'})
        if not SLOTS.acquire(False):return self.reply(429,{'ok':False,'detail':'插件繁忙，请稍后重试'})
        try:
            length=int(self.headers.get('Content-Length','0'))
            if not 0<length<=32768:return self.reply(400,{'ok':False,'detail':'请求过大'})
            data=json.loads(self.rfile.read(length));id=data.get('plugin')
            if id not in [p['id'] for p in catalog()] or data.get('action') not in ('probe','musicUrl','lyric','pic'):return self.reply(400,{'ok':False,'detail':'请求无效'})
            result=subprocess.run([sys.executable,str(Path(__file__).with_name('worker.py'))],input=json.dumps(data),capture_output=True,text=True,timeout=28,preexec_fn=limits,env={k:v for k,v in os.environ.items() if k in ('PATH','PYTHONDONTWRITEBYTECODE','MANAGED_DIR','ORIGINALS_DIR','DENIED_PUBLIC_IPS')})
            answer=json.loads(result.stdout) if result.returncode==0 else {'ok':False,'detail':'插件进程异常或资源超限'}
            with LOCK:
                state=STATE.setdefault(id,{})
                state.update(status='initialized' if answer.get('ok') else 'failed',detail=answer.get('detail','本次解析成功；具体播放以播放器为准'),checked_at=int(time.time()))
                if 'sources' in answer:state['sources']=answer['sources']
            self.reply(200,answer)
        except subprocess.TimeoutExpired:
            with LOCK:STATE[data['plugin']]={'status':'failed','detail':'插件运行超时','sources':{}}
            self.reply(200,{'ok':False,'detail':'插件运行超时'})
        except Exception:self.reply(500,{'ok':False,'detail':'插件运行服务异常'})
        finally:SLOTS.release()
if __name__=='__main__':ThreadingHTTPServer((os.getenv('BIND_ADDRESS','0.0.0.0'),int(os.getenv('PORT','8770'))),Handler).serve_forever()
