# 验证记录与边界

日期：2026-10-01。此文件将随最终源码包保留。

发布管理/维护模式/演示后台增补：43项离线Python测试通过，Node模拟后台测试确认任意密码登录、维护、音源和文件演示无网络请求。Linux隔离Compose验证真实分块上传、SHA256、发布feed、下载安装包、维护模式503/健康豁免及新增发行卷备份恢复均通过；测试只用合成APK，未执行安装或证明签名安全。示例任意密码仅限静态后台，不修改真实认证。

后续后台新增入口/任意JS上传改动：32项本地离线测试通过（原28项加1项入口检查及3项上传格式/限制检查）。不将新增上传验证描述成支持任意JS运行，也未实际向线上导入任何插件。

## 已验证

- 当前运行服务器源码通过只读SFTP白名单提取，不读取管理员密码配置/数据库/ref-secret/平台Cookies/证书私钥。
- 提取前文件SHA256和来源在PROVENANCE.json，当前生产上游镜像revision/digest在UPSTREAM_PROVENANCE.json。
- 本地Python3.10及Linux Python3.12容器：28项离线单元/HTTP合同测试通过，含签名恢复、分页、热度未知、非音频拒绝、初始化、真实localhost管理HTTP登录、Cookie/CSRF、默认回退、统计撤回与SSRF。
- 管理页面JavaScript经Node语法检查通过，Python源文件AST检查通过；不把这些视为UI视觉/浏览器实机验收。
- API文档：38个公开/后台端点、5个内部端点完整章节；25段JSON及JavaScript示例语法检查通过；本包文档本地链接检查通过。
- Go依赖：84个go.mod精确版本的归档h1均匹配原上游go.sum；84个依赖的原版权/许可文件已保留，其中go-localereader许可补取原仓库，来源区别明确记录。
- 上游go-music-dl精确提交、music-lib、QuickJS原源码及许可证原文随包保留；第三方LX脚本不分发。
- 独立Docker项目构建admin/gateway/lx成功、bootstrap成功、五容器启动，HTTPS使用本地CA，公开health/sources/plugins、后台页面、后台登录/目录读取、内部路径404验证通过。
- HTTPS测试信任本次生成的本地CA并验证hostname，不使用跳过证书校验作为通过依据；生产TLS_DIRECTIVE空值不误回退到tls internal的配置检查通过。
- Go1.25.1容器：2项离线helper参数/加密载荷分页测试通过，编译及测试不联网。
- 停机私有五卷备份、SHA256核对、恢复到独立空卷、config/shared secret一致性及ref密钥存在检查通过，恢复测试秘密/卷已清理。

完整最后一轮容器/备份验证结果由`tests/isolated-verification.json`记录；不得把历史失败后修正过程称为每次第一次即成功。

## 隔离原则

测试项目名、数据卷、网络和宿主机loopback端口独立于生产。未挂载`/opt/watch-music`生产数据，未重启/覆盖原四个生产容器，未登录生产后台。测试用随机管理员口令及合成数据，不附公开包。

测试期间仅创建独立容器/镜像/卷与临时目录；测试服务、网络与卷在结束时清理。镜像层/构建缓存可残留，不宣称主机磁盘完全未变。生产容器最后只读检查仍运行。

## 未验证/不承诺

- 未进行生产HTTP/API登录或真实音乐搜索、完整歌曲播放、真实LX插件联网检测、真实GitHub导入。
- 未使用生产账号/设备、私有数据库进行迁移；备份恢复演练只用独立测试卷。
- 未在Windows Docker Desktop/macOS或arm64实机上运行完整Compose；文档提供这些环境步骤，实际容器集成在Linux amd64验证。
- 未重新构建全量go-music-dl源码镜像与原镜像做位级一致比较；默认使用固定摘要官方上游镜像，可选源码重建有独立网络/工具链前提。
- 未申请公网ACME新域名证书、修改DNS/防火墙或接管现有端口。
- 未做管理UI浏览器截图/无障碍实测；复用现有后台代码，仅增加源码/版权链接。
- 不证明所有平台/曲目可播，也不承诺绕过付费、账号、地区或版权限制。
- 工程版权清单与原文保留不等同法律保证；不同第三方许可的具体义务仍按原文。

构建环境缺少Buildx产生Compose提示，Caddy日志有配置格式/HTTP3缓冲区等提示，Python3.12 tar恢复有未来默认过滤行为提示；未将成功描述成零警告。这些提示不影响已记录的功能结果，但运维者应结合目标环境评估。

## 可复现检查

```sh
python3 scripts/run_tests.py
python3 scripts/verify_package.py
node docs/api/verify-docs.cjs
node --check admin/web/app.js
```

离线Python检查仅标准库，默认不执行QuickJS第三方脚本。Docker构建/启动及真实外网音乐访问是不同验证层级；后者需在部署者自己的授权测试范围内另行进行。
