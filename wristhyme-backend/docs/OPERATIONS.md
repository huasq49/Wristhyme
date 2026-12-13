# 运维、备份、迁移与源码发布

## 1. 状态与权限

源码/镜像只读；状态存在Compose named volumes，服务用户uid/gid1000。源码ZIP不包含这些卷。

| 卷 | 内容 | 是否私有 |
| --- | --- | --- |
| admin-data | config.json密码哈希/内部密钥、admin.sqlite3、统计/封禁/审计/目录/默认配置 | 是 |
| keys | admin-internal.json、ref-secret | 是，不能公开 |
| managed | 管理导入脚本、registry.json | 是，脚本可能含第三方秘密/独立版权 |
| policy | policy.json派生策略，含封禁信息 | 是，不放public |
| upstream-data | go-music-dl配置、平台cookies/本地上游数据 | 是 |
| caddy-data/config | TLS证书和私有CA/证书状态 | 是，含私钥 |
| releases | 公开发行文件与原子manifest渠道记录 | 文件可公开，发布与删除须管理员认证 |

`plugins/`为运维者自行取得许可的原始脚本只读挂载目录，必须单独私有备份；目录不会被源码打包工具自动公开。Caddy卷由证书服务维护；迁移时可重新签发或安全备份，绝不公开私钥。

## 2. 停机一致性备份

本包备份工具对应用状态卷（包括新增releases卷）生成一个私有tar和SHA256；为避免SQLite/注册表/共享密钥不同步，**先停全组服务**。不要把备份放public/downloads。旧版本备份不含releases，恢复到新版本后按本地部署文档初始化该卷权限。

Linux/macOS：

```sh
mkdir -p private-backups
chmod 700 private-backups
docker compose stop
docker compose --profile setup run --rm --no-deps --entrypoint python -v "$PWD/private-backups:/backup" init /admin/backup.py backup
docker compose start
```

PowerShell：

```powershell
New-Item -ItemType Directory -Path private-backups -Force
docker compose stop
docker compose --profile setup run --rm --no-deps --entrypoint python -v "${PWD}/private-backups:/backup" init /admin/backup.py backup
docker compose start
```

备份输出名称`wristhyme-private-UTC时间.tar.gz`，里面有密码哈希、密钥、IP、统计和可能的平台登录凭证。文件权限在Windows需另用NTFS ACL保护，chmod不代替Windows权限。建议使用组织认可的加密工具和独立离线副本，保留恢复演练。

当前工具不备份plugins bind目录、Caddy证书卷、源码/.env；分别做私有备份。检查SHA256，再执行恢复演练。checksum只校验完整性，不提供加密/真实性认证。

源码更新后首次使用备份工具前重新运行`docker compose --profile setup build init`；init辅助镜像不会因admin镜像重新构建就自动更新。不要用旧init镜像读取新格式状态。

## 3. 恢复到全新项目

恢复工具仅允许空目标卷，拒绝覆盖已有数据、路径穿越、链接/设备文件和校验不一致。先使用**新Compose项目名**创建空目标，不初始化密码：

1. 解压相同/兼容版本源码到新的目录。
2. `.env`设置新COMPOSE_PROJECT_NAME，测试阶段使用不同的宿主机端口/子网/代理IP，避免冲突。
3. 将私有备份tar及.sha256放private-backups。
4. build init；run restore会创建空卷并恢复，不需要bootstrap。

```sh
docker compose --profile setup build init
docker compose --profile setup run --rm --no-deps --entrypoint python -v "$PWD/private-backups:/backup" init /admin/backup.py restore wristhyme-private-YYYYMMDD-HHMMSS.tar.gz
docker compose build admin gateway lx
docker compose up -d --wait --wait-timeout 180
```

Windows使用`${PWD}`路径形式。恢复用备份中的原管理员密码，而非新密码。保留所有共享密钥；旧ref/设备token才能继续验证。目录/注册表投影在admin启动时更新。确认恢复新实例功能后，再安排域名流量切换。

原实例不删除、原卷不销毁。不要为了让恢复通过就对计算路径做递归删除或down -v；需要重试时换另一个新项目名并先核实状态。停机切换后保留私有回滚副本。

## 4. 从原服务器目录迁移

本次交付**没有导出生产秘密/数据库**，也没有执行这一节的迁移。需要迁移旧收藏、默认配置、封禁、统计或插件时，由有权的运维者在维护窗口私下执行，不能把秘密加入公开ZIP。

对应映射：

| 原部署路径 | 新卷/目录 |
| --- | --- |
| `/opt/watch-music/admin-data/` | admin-data卷 |
| `/opt/watch-music/app/admin-internal.json` | keys卷admin-internal.json |
| `/opt/watch-music/app/ref-secret` | keys卷ref-secret |
| `/opt/watch-music/lx-runtime/managed/` | managed卷 |
| `/opt/watch-music/app/admin-policy/` | policy卷；可由admin重新投影，但先留私有备份 |
| `/opt/watch-music/data/` | upstream-data卷 |
| `/opt/watch-music/lx-sources/*.js` | 新plugins目录，仅在许可/使用权明确时迁移 |

停旧admin及会写上游数据的服务后再备份，保证SQLite/密码配置/shared internal_secret一致。复制原config.json和admin-internal.json时两者internal_secret必须一致。保留原ref-secret**字节内容**，不要生成新的替代它。数据库文件和密码配置一起回滚，不能只恢复其中一个。

managed注册表、文件内容及数据库SHA256必须匹配。原脚本路径只保留文件名，不保留原绝对根路径；新容器挂载位置由Compose提供。新用户uid1000必须能读写状态；原root-only文件复制后合理修复权限，不可chmod777。

原目录转入本包五卷格式可由运维者在停机维护时准备具有`data/ policy/ managed/ keys/ upstream-data/`顶层结构的私有归档，再按空卷恢复流程运行；要求归档内都是普通文件/目录，校验文件与tar一致。不要使用公开source打包命令来制作这种私有归档。

服务新启动后，旧key/ticket/播放状态是内存数据不会迁移；旧ref可恢复歌曲，票据需重新解析。管理员Cookie会话也可能随数据库恢复继续存在，安全迁移后建议管理员改密码令所有会话失效；设备签名密钥不应因此随意改动。

## 5. 升级与回滚

每次升级前备份五状态卷、plugins、.env/源码版本及镜像摘要，记录受控版本。先在新测试项目用恢复副本演练，不能拿生产统计/秘密做公开截图。

正式升级：停组、私有备份、替换已审查源码、保留.env与项目名、构建并up。避免同时启动两套admin写同一卷；Compose不同目录使用相同项目名时也可能操作同一实例，务必核对。

回滚必须用兼容代码/镜像及对应数据库备份；schema变更后不能保证简单旧镜像能读新库。本文当前schema含settings/statistics_optouts等，后续变更需要额外迁移说明。

不要`docker system prune`或删除整台主机的镜像/网络来清理本项目，那可能影响其他服务。只清理已经确认属于测试项目的资源；正式数据删除须明确确认并有备份。

## 6. 已有主机反向代理

推荐继续使用包内Caddy并仅在127.0.0.1绑定不同端口，然后由已有代理按明确HTTPS上游转发，或停用包内Caddy后将现有代理接入新Docker网络。

第二种需要现有代理可达gateway/admin服务网络，不能为方便直接在公网映射8766/8780/8770。可信代理IP须与实际peer一致，外层覆盖X-Real-IP并移除外来X-Admin-Internal；多级代理须显式配置，不盲信所有私网网段。

ADMIN_ORIGIN必须是最终浏览器origin，保留HTTPS/Secure/同源/CSRF。包内Caddy禁止internal/run/plugins公网入口；复用外层代理时也复制这条安全边界。管理body、上游超时与媒体流处理需按API文档，不缓存或记录Cookie/关键词/ticket查询。

## 7. 密钥/密码

- 管理密码忘记：停止admin，私有备份config/db，使用同样scrypt参数生成新salt/hash，并保留internal_secret；重新启动后主动清理旧sessions。不要重新bootstrap覆盖全部密钥。
- ref-secret轮换：旧歌曲ref失效，用户要重新搜索收藏；这是可见兼容损失，应有计划与告知。
- internal_secret轮换：config.json与keys/admin-internal.json同步更改，并使缓存该密钥的网关重启；旧设备签名token会失效，匿名统计需重新注册。不是普通密码修改必需步骤。
- 设备forget删除统计/写撤回标记，不等于撤销HMAC密钥或解除封禁。

## 8. AGPL对应源码

包内`public/downloads/backend-source.zip`包含此运行源码、构建/部署、上游原源码、许可证与说明，不含秘密。主页及后台可点击，网络用户应能实际下载。

后续修改代码、依赖或配置模板后在源码目录运行（需Python3.10+）：

```sh
python3 scripts/package.py
```

Windows：

```powershell
py -3.10 scripts/package.py
```

生成源码提供ZIP与外层交付ZIP、MANIFEST和外层SHA256。该工具只允许源码清单，主动排除.env、SQLite、签名密钥、所有plugins/*.js和非源码下载文件，**但运维者仍需人工检查源码是否意外硬编码了秘密**。

自行添加必须分发的第三方已授权脚本时，当前工具会排除它；应先完成该脚本版权/内嵌凭据审计，再在受控流程中提供相应源码及许可证，不能绕过许可核查直接放公开目录。新依赖许可证/NOTICE也要更新。

source ZIP不递归包含自身，外层交付ZIP包含生成的source ZIP。公开文件需与实际部署一致，不能只链接原作者仓库替代自己的修改源码。许可证注释是补充，不能替代AGPL全文、对应源码或Apache/MIT等原文义务。
