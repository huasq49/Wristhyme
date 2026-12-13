# 完整本地部署

适用Windows 10/11 + Docker Desktop（Linux containers/WSL2）、macOS Docker Desktop、Linux Docker Engine。推荐4GB可用内存、10GB以上磁盘；镜像/上游源码构建可能需更多空间。初次部署需要联网下载官方容器和Python依赖，ZIP不是离线镜像包。

## 1. 前置检查

```sh
docker version
docker compose version
```

要求Compose v2，支持depends_on service_healthy、profiles、`up --wait`；旧`docker-compose` v1不作为支持目标。Docker Desktop必须已启动，Windows选择Linux containers。本机不要求安装Go、QuickJS或Python；Dockerfile内构建网易云helper及QuickJS。

ZIP解压到独立目录，例如Windows `D:\apps\wristhyme-backend`、Linux/macOS `~/apps/wristhyme-backend`。Windows推荐ASCII、不含`#`的路径；不要解压到旧生产项目并覆盖文件。

## 2. 配置

Windows PowerShell：

```powershell
Set-Location D:\apps\wristhyme-backend
Copy-Item -LiteralPath .env.example -Destination .env
```

Linux/macOS：

```sh
cd ~/apps/wristhyme-backend
cp .env.example .env
```

`.env`使用以下本地默认值：

```dotenv
COMPOSE_PROJECT_NAME=wristhyme-backend
ADMIN_ORIGIN=https://localhost:8443
SITE_ADDRESS=https://localhost
TLS_DIRECTIVE=tls internal
BIND_IP=127.0.0.1
HTTP_PORT=8080
HTTPS_PORT=8443
BACKEND_SUBNET=172.30.86.0/24
CADDY_IP=172.30.86.10
TRUSTED_PROXY_IPS=172.30.86.10
DENIED_PUBLIC_IPS=
```

ADMIN_ORIGIN是**浏览器实际访问的完整origin**，本地包含8443；SITE_ADDRESS仅用于Caddy站点主机，内部HTTPS监听固定8443，不要把不同的宿主机端口写进站点地址导致容器监听错位。

HTTP 8080跳转到ADMIN_ORIGIN；仅127.0.0.1绑定，不暴露局域网。本地保留TLS，不关闭Secure Cookie或CSRF。端口被占用时同时修改HTTPS_PORT和ADMIN_ORIGIN；修改HTTP_PORT不改变HTTPS origin。

网络段与VPN/Docker现有网络冲突时，修改BACKEND_SUBNET、CADDY_IP、TRUSTED_PROXY_IPS三项，使固定代理IP处于新子网。网关/后台仅信任该明确代理IP，不任意信任X-Forwarded-For。

如果本地测试主机有公网地址，也将其IPv4/IPv6写到DENIED_PUBLIC_IPS，逗号分隔。私网/loopback/元数据地址仍由网络安全逻辑拒绝；不能为了某插件访问本机而放开此限制。

检查展开配置：

```sh
docker compose config --quiet
```

不在.env放密码、root SSH口令、token或平台Cookie。密码由初始化输入，密钥保存在私有named volumes。

## 3. 首次初始化

```sh
docker compose --profile setup build init
docker compose --profile setup run --rm init
```

两次交互输入全新16..128字符管理员密码。用户名admin。不会显示明文、不会预置弱口令、不会复用SSH密码。脚本生成scrypt密码哈希、设备/内部共享密钥和持久ref签名密钥，并设置Linux uid/gid 1000权限。

named volumes：admin-data、policy、managed、keys、upstream-data；真实名称带Compose项目名前缀。项目名不要启动后随意更改，否则会指向另一组空卷。

已有config或部分密钥文件时初始化拒绝覆盖。这是保护行为；不要用删除全部卷来“修复”仍需保留的数据。遇到中断的部分初始化，先停服务并私有检查/备份，按运维文档处理。

## 4. 构建与启动

```sh
docker compose build admin gateway lx
docker compose up -d --wait --wait-timeout 180
docker compose ps
```

默认拉固定摘要go-music-dl上游镜像。首次构建gateway需要Go基础镜像，lx需要编译quickjs；网络失败时保留日志并重试，不改成未知镜像或不固定版本。

从随包上游源码构建的可选方式：

```sh
docker compose -f compose.yaml -f deploy/compose.source.yaml build
docker compose -f compose.yaml -f deploy/compose.source.yaml up -d --wait --wait-timeout 180
```

两次命令使用相同覆盖文件。上游原Dockerfile/go.mod未修改；可能因锁定依赖要求更新的Go工具链或网络环境而较慢。默认固定镜像是首先支持的启动路径，不应声称源码重建产物与原镜像位级一致。

## 5. HTTPS根证书

Caddy本地TLS使用私有CA。先导出公有根证书（**不要复制根私钥**）：

```sh
docker compose cp caddy:/data/caddy/pki/authorities/local/root.crt ./caddy-local-root.crt
```

Windows当前用户安装：

```powershell
certutil -user -addstore Root .\caddy-local-root.crt
```

macOS：钥匙串访问导入到当前用户/系统，确认是本机生成的根后设为SSL信任；需要系统修改权限时按系统提示操作。Linux Debian/Ubuntu示例：

```sh
sudo cp caddy-local-root.crt /usr/local/share/ca-certificates/wristhyme-local.crt
sudo update-ca-certificates
```

Firefox可能使用独立证书库，需导入同一根或开启系统根支持。只信任你自己生成的本地CA；这种私有CA不适合公网服务器。取消本地测试后可移除根信任。

## 6. 验收

浏览器打开 `https://localhost:8443/admin`，使用初始化的新账号登录。API：

Windows：

```powershell
curl.exe --cacert .\caddy-local-root.crt https://localhost:8443/api/health
curl.exe --cacert .\caddy-local-root.crt https://localhost:8443/api/sources
curl.exe --cacert .\caddy-local-root.crt https://localhost:8443/api/plugins
```

Linux/macOS用curl同样的参数。不要长期使用-k跳过校验；证书导入/--cacert是完整路径。

预期health.status=ok、sources有启用平台、plugins为空/default为空；初始后台会种子化12个内置平台，和旧生产仅启用7个平台的设置不同，**不会复制旧策略**。在后台禁用不需要的平台。没有插件时按原平台解析。

隐私/统计、封禁、默认插件等应通过文档中的受保护接口调用。搜索和榜单会访问外网；真实歌曲播放需要平台可用且有相应权利，健康检查不证明所有音乐可播。

## 7. 插件

取得合法/授权脚本后放plugins目录，保留原始注释、许可、文件内容；然后：

```sh
docker compose restart admin lx gateway
```

原始目录中新脚本按现有seed语义默认启用，部署者应先审计再放入。后台设置默认插件。禁用项不在公开目录，默认禁用后可回退；详细合同见API文档。

后台插件管理支持本地上传及GitHub固定提交导入；音源目录支持新增平台别名。导入到managed卷的脚本默认禁用，启用必须trust=true；它们也有独立版权义务。

## 8. 测试与停止

### 发布管理与 API 运维

真实后台新增发布管理：支持ASCII版本文件名、最多512MiB、4MiB分块上传，独立releases卷持久化；上传不自动发布。发布phone/watch会校验文件名与版本合同，但管理员仍须自行核对签名/包名，系统不替你证明文件安全。普通Caddy代理分块上限5MB，源码下载优先于发行文件路径。

API运维可保存全局或指定接口维护模式，返回503与Retry-After；健康检查、隐私及撤回保持可用。后台菜单/提示可切换中文或English，用户填写的名称/说明不会翻译。

升级已有部署先备份，重新build init，再用init执行`python -c "import os;os.makedirs('/releases',exist_ok=True);os.chown('/releases',1000,1000);os.chmod('/releases',0o755)"`初始化新增空卷权限；不要再次运行bootstrap覆盖原密钥。新部署init已自动创建此卷。备份工具新增releases卷；旧备份不含该卷，恢复后单独初始化。发行文件目录为公开读取755，私有临时上传为700，密钥卷仍750。

离线测试无外网、临时合成数据：

```sh
docker run --rm --network none -v "${PWD}:/work:ro" -w /work python:3.12-alpine python -B scripts/run_tests.py
```

PowerShell `$PWD`也可插值，路径有特殊字符时建议用`${PWD}`形式。源码语法/API文档检查另见scripts与文档说明。

```sh
docker compose logs --tail 100 admin gateway lx caddy
docker compose stop
docker compose start
docker compose down
```

down不带-v保留私有卷。**不要执行down -v，除非明确要永久销毁数据且已确认备份**。不要公开贴出完整生产日志/配置；只有必要错误类型和路径可分享。

## 9. 常见问题

| 现象 | 检查 |
| --- | --- |
| 登录403 | 浏览器origin与ADMIN_ORIGIN完全一致，包括端口；不要从HTTP或另一域名调用 |
| 登录成功后仍401 | 根证书/HTTPS/Secure Cookie、时钟和Cookie路径；不要禁用安全属性 |
| policy服务503 | init已完成，admin健康、policy/managed卷权限和项目名一致 |
| ref-secret缺失报错 | bootstrap或迁移密钥步骤，不能随机替换旧密钥 |
| plugins空 | 正常无随包脚本；自行获得许可后安装 |
| 默认插件解析503 | 未配置有效默认或全部插件禁用；不是Cookie问题 |
| Docker网络冲突 | 修改子网和代理固定IP三项，停旧测试网络后重建 |
| 历史客户端仍访问官方域名 | 本包不改客户端硬编码base，需要改客户端并重新构建 |
| 内部端口不能宿主机直连 | 设计如此；用docker compose exec诊断，不公开8770/8780/8080上游 |
