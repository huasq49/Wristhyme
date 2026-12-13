# 完整服务器部署

推荐Ubuntu 24.04/Debian 12或其他Docker支持的Linux，amd64或arm64。至少2GB可用内存、20GB磁盘；源码构建更多资源。需域名、DNS管理权、公开80/443入站和正常外网DNS/HTTPS。以下为新实例部署，不自动覆盖现有`/opt/watch-music`。

## 1. 基础安全

- root可用于安装Docker，但日常运维建议使用有sudo权限的独立用户、SSH密钥及受控权限。加入docker组等价较高主机权限，勿给不可信用户。
- SSH密码仅用于登录服务器，**不要写进.env、Compose、部署脚本或后台密码配置**。
- 对话中已传输的密码应按已共享凭据处理，完成操作后轮换并改用密钥。本文不记录真实服务器账号/口令。
- 系统安全更新、正确NTP、磁盘监控与私有备份需由部署者维护；不一键关闭防火墙或安装未知“面板”。

## 2. 安装Docker/Compose

使用Docker官方对应发行版的签名仓库安装Engine、CLI、containerd、Buildx及Compose插件，不建议不经核验直接管道执行远程安装脚本。官方说明：

- https://docs.docker.com/engine/install/ubuntu/
- https://docs.docker.com/engine/install/debian/
- https://docs.docker.com/compose/install/linux/

安装后：

```sh
sudo systemctl enable --now docker
docker version
docker compose version
```

文档命令默认当前用户有Docker权限；否则每条docker命令加sudo。Compose要求v2并支持--wait；生产建议使用已评估版本，不让未经测试更新自动替换。

## 3. 上传与核验

从本地上传ZIP和`.sha256`到服务器，用户名/IP使用你自己的值：

```sh
scp Wristhyme-Backend-20261001.zip Wristhyme-Backend-20261001.zip.sha256 USER@SERVER:/tmp/
```

服务器：

```sh
cd /tmp
sha256sum -c Wristhyme-Backend-20261001.zip.sha256
sudo mkdir -p /opt/wristhyme-backend
sudo unzip Wristhyme-Backend-20261001.zip -d /opt/wristhyme-backend
cd /opt/wristhyme-backend/wristhyme-backend
cp .env.example .env
chmod 600 .env
```

ZIP带wristhyme-backend顶层目录。不覆盖旧目录，不提前停旧服务，不将生产秘密复制到public或vendor。

## 4. DNS/公网TLS配置

示例域名`music.example.com`替换为你真正拥有的域名；设置A记录至服务器IPv4，只有服务器IPv6确实可达时才加AAAA。错误AAAA会导致证书验证/客户端请求失败。

编辑.env：

```dotenv
COMPOSE_PROJECT_NAME=wristhyme-backend-prod
ADMIN_ORIGIN=https://music.example.com
SITE_ADDRESS=https://music.example.com
TLS_DIRECTIVE=
BIND_IP=0.0.0.0
HTTP_PORT=80
HTTPS_PORT=443
BACKEND_SUBNET=172.30.86.0/24
CADDY_IP=172.30.86.10
TRUSTED_PROXY_IPS=172.30.86.10
DENIED_PUBLIC_IPS=YOUR_SERVER_PUBLIC_IPV4,YOUR_SERVER_PUBLIC_IPV6
```

最后一行填**实际全部自有公网地址**，没有IPv6就只写IPv4，不保留占位符。此值用于阻止插件/导入网络请求通过服务器公网地址访问自己；域名解析到这些地址也会被拒绝。不能只拒绝私网而忽略自有公网。

TLS_DIRECTIVE留空表示Caddy公开ACME证书。不要生产使用tls internal或跳过验证。内部CaddyHTTPS端口8443映射宿主机443，HTTP80用于证书验证/跳转。ADMIN_ORIGIN无显式443，必须和用户地址完全一致。

若接已有主机Caddy/Nginx、80/443已占用，应使用独立测试端口先验收，或按运维文档部署在已有反向代理后。**不要直接停止已有Web服务抢占端口**。本包默认配置是单入口同源，后台域名与API不同域名不是无需修改即可支持的模式。

公网端口允许80/443和你实际SSH端口；上游、LX、后台内部不开放宿主机端口。防火墙修改前确保SSH规则与云安全组均正确，避免锁死登录。Docker发布端口可能绕过某些UFW规则，不能只靠UFW声称所有容器端口受保护。

## 5. 初始化与启动

```sh
docker compose config --quiet
docker compose --profile setup build init
docker compose --profile setup run --rm init
docker compose build admin gateway lx
docker compose up -d --wait --wait-timeout 180
docker compose ps
```

交互输入新的16..128字符后台密码；admin用户名。init只运行一次，秘密保存在私有卷，不是源码目录。named volume根/文件初始化为uid1000，使只读代码和可写状态分离。

首次没有任何LX插件，后端保持原平台解析，不继承旧默认/封禁/统计配置。安装授权脚本后按本地文档及API后台设置默认。

如固定摘要镜像拉取不支持目标架构，先检查manifest/镜像支持，不无条件退回latest。可用源码覆盖文件重建上游：

```sh
docker compose -f compose.yaml -f deploy/compose.source.yaml build
docker compose -f compose.yaml -f deploy/compose.source.yaml up -d --wait --wait-timeout 180
```

部署ZIP不含所有容器离线镜像，首次需要网络。代理/镜像加速须校验原始版本与哈希，保留第三方版权；不要依赖不明镜像替代原作者发布。

## 6. 分级验收

只读健康/目录：

```sh
curl --fail-with-body https://music.example.com/api/health
curl --fail-with-body https://music.example.com/api/sources
curl --fail-with-body https://music.example.com/api/plugins
curl -I https://music.example.com/LICENSE
curl -I https://music.example.com/downloads/backend-source.zip
```

后两个是Caddy静态文件，支持HEAD；PythonAPI没有通用HEAD合同。证书应由浏览器/curl正常验证，无-k。

浏览器`https://music.example.com/admin`登录，确认session/catalog、CSRF写保护、平台启停；管理写操作会改状态，执行前确认这是新实例。测试内部隐藏：

```sh
curl -i https://music.example.com/internal/events
curl -i https://music.example.com/run
```

应404且不透露内部协议。再按需要用有权使用的曲目测搜索、歌词、媒体、Range和插件真实取流，区分健康、解析与完整播放。本包验证结果不等于你新部署的在线音乐验收。

## 7. 客户端和更新feed

当前历史客户端将`https://wristhyme.tolike.cn`写在代码里，部署新域名不会自动改变它。接入自建实例需修改客户端base URL、官方路径允许策略、设备头发送白名单、更新feed策略并重新构建/签名；不应DNS劫持官方域名。

本包是API/后台，不含原Android安装包/网站营销页/更新feed；`public/downloads/`只有后端源码提供功能。需要自己的客户端下载时，另按发行流程构建并配置feed与签名，不能复制旧feed指向其他包。

## 8. 持续维护

```sh
docker compose logs --tail 100 admin gateway lx caddy
docker compose restart gateway
docker compose stop
docker compose start
```

正式升级、数据迁移、备份/恢复和回滚见OPERATIONS.md。每次修改后更新对应源码ZIP；公开代码不包含运行秘密/用户数据。保证开源声明和原项目许可证随发行一起保留，不将第三方代码改署名。
