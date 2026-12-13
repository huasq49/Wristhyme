# Wristhyme 独立 API 与后台

支持作者：[爱发电 · miaomiaoAssistant](https://afdian.com/a/miaomiaoAssistant)。自愿支持，不影响开源许可或功能使用。

整理/修改日期：2026-10-01。源码来自只读提取的现有运行服务，提取前哈希见PROVENANCE.json；本包是新实例部署包，不是直接覆盖旧服务器的自动迁移脚本。

## 包含内容

- `gateway/`：公开音乐API、搜索、歌单/轻量列表、热榜、歌词、媒体、动态来源与设备策略。
- `admin/`：独立管理服务、SQLite存储、受保护的管理API及原有后台网页。
- `lx-runtime/`：隔离的QuickJS工作进程、插件注册表和网络限制。
- `compose.yaml`、`deploy/`、`scripts/`：Docker部署、HTTPS反向代理、初始化、测试与打包工具。
- `vendor/`、`licenses/`：精确版本上游源码、原始许可证与依赖版权文件。
- `docs/api/`：完整API说明；`docs/LOCAL_DEPLOY.md`、`docs/SERVER_DEPLOY.md`、`docs/OPERATIONS.md`：部署与维护。

API与后台是不同服务进程/容器，外部由同一个HTTPS入口按`/api/*`和`/admin/*`路由。保持同源是现有安全合同，**不是把后台鉴权放到公开API上**。上游/运行时/后台内部接口不映射宿主机公网端口。

## 从哪里开始

| 文档 | 用途 |
| --- | --- |
| [本地部署](docs/LOCAL_DEPLOY.md) | Windows/macOS/Linux，Docker Desktop或Engine，HTTPS证书与初始化 |
| [服务器部署](docs/SERVER_DEPLOY.md) | Linux、域名/证书、端口、防火墙、构建、验收 |
| [运维与迁移](docs/OPERATIONS.md) | 备份/恢复、现有数据迁移、升级/回滚、密钥、源码发布 |
| [API文档](docs/api/README.md) | 参数、响应、鉴权、错误、生命周期及接入 |
| [第三方版权声明](THIRD_PARTY_NOTICES.md) | 作者、版本、许可原文位置及AGPL源码提供义务 |
| [修改说明](CHANGELOG.md) | 独立部署适配与生产快照差异 |

## 快速命令

在本目录运行，先安装Docker与Compose v2：

```sh
cp .env.example .env
docker compose --profile setup build init
docker compose --profile setup run --rm init
docker compose build admin gateway lx
docker compose up -d --wait --wait-timeout 180
```

初始化交互输入**全新的管理员密码**，用户名admin；不是SSH密码。首次初始化只做一次，存在配置即拒绝覆盖。详细操作和Windows命令见本地文档。

本地入口 `https://localhost:8443/admin`，API健康 `https://localhost:8443/api/health`。需要信任Caddy本地根证书；不要为生产关闭证书验证。

## 特别说明

- 当前完整版增加发布管理（分块上传、更新渠道）、API维护模式和中英文后台；具体协议见docs/api/admin.md。
- 指定示例域名使用public/admin静态模拟后台，任意非空密码可进入，公网真实管理API与音乐API均403；普通自建部署仍要求真实管理员密码，不启用此演示入口。

- 不含生产密码、数据库、ref签名密钥、设备签名密钥、平台Cookies、证书私钥、原有LX脚本或音乐文件。
- 初次plugins/default_plugin为空，原平台解析仍可用；如需插件，取得相应许可后安装，不能保证所有曲目可播放。
- 独立域名部署不会使现有硬编码官方域名的Android/iOS/桌面客户端自动切换；需改客户端基地址并重新发布。
- 默认Compose拉取固定摘要的上游镜像；源码构建覆盖文件为`deploy/compose.source.yaml`。
- 不覆盖或停止现有服务。迁移前必须私有备份，保留密钥；新密钥不能恢复旧签名引用。
- 本代码按AGPL提供，原作者声明和不同第三方许可保留。网络部署必须公开**运行版本**的对应源码，源码包链接已包含，后续修改需更新。

验收边界和本次测试结果见`VERIFICATION.md`，不要把离线测试或容器健康等同于完整歌曲/插件播放验收。
