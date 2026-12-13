# 指定域名实例配置

目标域名：`wristhyme.api.ad.tolike.com.cn`。这是独立实例，不是原`wristhyme.tolike.cn`的数据迁移。

此域名作为示例网站：宿主机Caddy对公网`/api/*`统一返回403和`demo_api_disabled`，无论Origin、Referer或客户端类型。网站首页不调用音乐接口。自建完整服务需使用普通Caddyfile，真实管理后台需有效管理会话及CSRF，不能将文档示例理解成本站开放服务。

示例后台已改为纯静态浏览器模拟：`/admin`任意非空密码可进入，`/admin/api/*`服务器统一403，访客不能接触真实管理服务。模拟数据仅内存保存，刷新清空；不发送密码，不上传文件、不拉GitHub、不启停真实API。自建普通部署仍使用真实管理员密码/CSRF，发布管理/维护模式可实际写入。

- 安装目录：`/opt/wristhyme-api-ad/app`。
- Compose项目：`wristhyme-api-ad`，使用`compose.yaml`与`deploy/compose.host.yaml`。
- 后台origin：`https://wristhyme.api.ad.tolike.com.cn`。
- 宿主机Caddy提供公网HTTPS，公开网站`/`，API`/api/*`，管理后台`/admin`。
- 仅回环暴露28766网关、28780后台；上游/LX不暴露宿主机端口。
- 独立Docker子网`172.30.88.0/24`；信任宿主机代理经Docker转发的`172.30.88.1`及loopback，不信任任意外来IP头。
- SSRF排除本机公网IP。`.env`仅部署参数，不含密码。
- 示例后台用户名可任意填写、任意非空密码可进入；原真实管理员凭据仍只供服务器私有管理，不能通过此示例域名调用。
- 无旧设备统计/封禁/默认插件/歌曲引用密钥，未附第三方LX脚本；未安装插件时走原平台解析。

维护命令（在app目录执行）：

```sh
/opt/wristhyme-api-ad/tools/docker-compose -f compose.yaml -f deploy/compose.host.yaml ps
/opt/wristhyme-api-ad/tools/docker-compose -f compose.yaml -f deploy/compose.host.yaml logs --tail 100 admin gateway lx upstream
/opt/wristhyme-api-ad/tools/docker-compose -f compose.yaml -f deploy/compose.host.yaml restart gateway
```

备份/恢复沿用OPERATIONS.md，但命令始终加两个`-f`覆盖参数并使用安装的Compose工具。不要停止宿主机Caddy或旧项目来维护这个实例。

修改后重新生成对应源码`python3 scripts/package.py`。公开地址`/downloads/backend-source.zip`，版权全文`/LICENSE`，第三方声明`/THIRD_PARTY_NOTICES.md`。不得把private目录、运行卷或.env放public。

配置模板不包含运行凭据。部署状态以另附实际回执为准；此文件本身不是宣称已完成部署。
