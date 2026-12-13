# Wristhyme contributors; existing authors retain their copyrights.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Source: lx-runtime/safenet.py; Packaging modifications: 2026-10-01.
# Upstream: guohuiyuan/go-music-dl and music-lib (AGPL-3.0); see THIRD_PARTY_NOTICES.md.
"""Public HTTP only, with DNS pinning, redirect revalidation and bounded reads."""
import http.client, socket, ssl, ipaddress, urllib.parse, os
DENIED={x.strip() for x in os.getenv('DENIED_PUBLIC_IPS','').split(',') if x.strip()}
def target(url):
    p=urllib.parse.urlsplit(url)
    if p.scheme not in ('http','https') or p.username or p.password or not p.hostname or p.port not in (None,80,443):
        raise ValueError('只允许公共 HTTP(S) 服务')
    host=p.hostname
    addresses=[a[4][0] for a in socket.getaddrinfo(host,p.port or (443 if p.scheme=='https' else 80),type=socket.SOCK_STREAM)]
    if not addresses or any(not ipaddress.ip_address(a).is_global or a in DENIED for a in addresses):
        raise ValueError('禁止访问内网、设备或本服务器')
    return p,addresses[0]
class PinnedTLS(http.client.HTTPSConnection):
    def __init__(self,host,ip,port,timeout):
        super().__init__(host,port,timeout=timeout,context=ssl.create_default_context());self.ip=ip
    def connect(self):
        self.sock=self._context.wrap_socket(socket.create_connection((self.ip,self.port),self.timeout),server_hostname=self.host)
def open_public(url,method='GET',headers=None,body=None,timeout=8,redirects=3):
    p,ip=target(url)
    port=p.port or (443 if p.scheme=='https' else 80)
    conn=PinnedTLS(p.hostname,ip,port,timeout) if p.scheme=='https' else http.client.HTTPConnection(ip,port,timeout=timeout)
    h={k:str(v) for k,v in (headers or {}).items() if k.lower() not in ('host','connection','content-length','transfer-encoding','proxy-authorization','proxy-connection') and '\n' not in str(v) and '\r' not in str(v)}
    h['Host']=p.netloc;h['Accept-Encoding']='identity';h.setdefault('User-Agent','Wristhyme/2.1')
    try:
        conn.request(method,urllib.parse.urlunsplit(('', '', p.path or '/',p.query,'')),body=body,headers=h)
        r=conn.getresponse()
        if r.status in (301,302,303,307,308) and r.getheader('Location'):
            if redirects<=0:raise ValueError('重定向过多')
            nexturl=urllib.parse.urljoin(url,r.getheader('Location'));r.close();conn.close()
            nh={k:v for k,v in h.items() if k.lower() not in ('authorization','cookie','x-card-key','x-token')}
            return open_public(nexturl,'GET' if r.status==303 else method,nh,None if r.status==303 else body,timeout,redirects-1)
        # HTTPResponse owns the socket until closed.
        return r
    except Exception:
        conn.close();raise
