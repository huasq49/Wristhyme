# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: admin-app/admin_import.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Bounded, non-executing JavaScript import. Runtime compatibility is checked separately."""
import re,hashlib,urllib.parse,base64
from admin_store import atomic,text
from safenet import open_public
MAX_SCRIPT=1024*1024


def github_url(url):
    if not isinstance(url,str) or len(url)>1500:raise ValueError('GitHub地址过长')
    u=urllib.parse.urlsplit(url)
    if u.scheme!='https' or u.username or u.password or u.port not in (None,443) or u.query or u.fragment:raise ValueError('仅允许无参数的HTTPS GitHub文件地址')
    bits=u.path.strip('/').split('/')
    if u.hostname=='github.com':
        if len(bits)<5 or bits[2]!='blob':raise ValueError('使用 GitHub blob 文件链接，不支持仓库、压缩包或目录')
        bits=bits[:2]+bits[3:]
    elif u.hostname!='raw.githubusercontent.com':raise ValueError('仅允许 github.com / raw.githubusercontent.com')
    if len(bits)<4 or not all(re.fullmatch(r'[A-Za-z0-9_.-]{1,100}',x) and x not in ('.','..') for x in bits):raise ValueError('路径只允许普通ASCII名称，不允许转义或路径穿越')
    if not re.fullmatch('[a-fA-F0-9]{40}',bits[2]):raise ValueError('请用40位完整commit SHA固定版本；不接受main/master等可变分支')
    if not bits[-1].lower().endswith('.js'):raise ValueError('仅导入单个.js脚本')
    return 'https://raw.githubusercontent.com/'+'/'.join(bits)


def validate_script(raw,filename):
    if not isinstance(raw,bytes) or not 1<=len(raw)<=MAX_SCRIPT:raise ValueError('脚本必须为1字节至1MiB')
    if not isinstance(filename,str) or not re.fullmatch(r'[^/\\\x00-\x1f]{1,160}\.js',filename,re.I):raise ValueError('文件名必须为普通.js文件')
    try:script=raw.decode('utf-8-sig')
    except UnicodeError:raise ValueError('仅支持UTF-8 JavaScript')
    if '\x00' in script or script.lstrip().lower().startswith(('<!doctype','<html','<?xml')):raise ValueError('不是JavaScript脚本')
    def meta(key):
        m=re.search(r'@'+key+r'\s+([^\r\n]+)',script[:3000]);return m.group(1).strip()[:80] if m else ''
    return {'name':meta('name') or filename[:-3][:80],'version':meta('version'),'sha256':hashlib.sha256(raw).hexdigest()}


def import_script(store,raw,filename,origin,expected=''):
    info=validate_script(raw,filename)
    if expected and (not re.fullmatch('[a-fA-F0-9]{64}',expected) or expected.lower()!=info['sha256']):raise ValueError('SHA256校验不一致')
    uid=info['sha256'][:16];dest=store.managed/(info['sha256']+'.js')
    with store.lock,store.db() as c:
        old=c.execute('SELECT id,sha256,enabled FROM plugins WHERE id=?',(uid,)).fetchone()
        if old:
            if old['sha256']!=info['sha256']:raise ValueError('短ID冲突，拒绝覆盖')
            return {'id':uid,'sha256':info['sha256'],'duplicate':True,'enabled':bool(old['enabled'])}
        if c.execute('SELECT count(*) FROM plugins').fetchone()[0]>=100:raise ValueError('插件数量上限100')
        if dest.exists() and dest.read_bytes()!=raw:raise ValueError('已有文件校验不符，拒绝覆盖')
        if not dest.exists():atomic(dest,raw,0o644)
        c.execute('INSERT INTO plugins VALUES(?,?,?,?,?,?,?,?,?)',(uid,info['name'],info['version'],info['sha256'],dest.name,1,0,origin,store.now()))
        store.audit(c,'plugin_import',uid,origin)
    store.project()
    return {'id':uid,**info,'enabled':False,'duplicate':False,'validation':'仅UTF-8、大小、文件格式和哈希检查，未执行脚本；任意JS可上传，运行仍需兼容LX协议'}


def import_payload(store,data):
    if data.get('method')=='github':
        url=github_url(data.get('url'))
        # Fixed HTTPS host, pinned public DNS from safenet, no redirects, no credentials.
        with open_public(url,timeout=8,redirects=0) as r:
            if r.status!=200:raise ValueError('GitHub未返回文件：HTTP '+str(r.status))
            if r.getheader('Content-Encoding','identity') not in ('','identity'):raise ValueError('不接受压缩响应')
            raw=r.read(MAX_SCRIPT+1)
        return import_script(store,raw,url.rsplit('/',1)[1],url,data.get('sha256',''))
    if data.get('method')=='upload':
        value=data.get('content_base64','')
        if not isinstance(value,str) or len(value)>1400000:raise ValueError('上传数据过大')
        try:raw=base64.b64decode(value,validate=True)
        except Exception:raise ValueError('Base64编码无效')
        return import_script(store,raw,data.get('filename'),'local-upload',data.get('sha256',''))
    raise ValueError('导入方式无效')
