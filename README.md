# Wristhyme 音乐库

Wristhyme 有两个安卓版本。每个版本均提供手机和手表安装包。

| 版本 | 解析方式 | 源码 |
| --- | --- | --- |
| 服务端版 2.2.2 | Wristhyme 服务端和管理员配置的音源 | [手机与手表工程](android-server/) |
| 本地解析版 1.0.0 | 手机上的 LX 脚本或手表上的 LX 脚本 | [手机与手表工程](android-local/) |

服务端版 APK 连接现有 Wristhyme 服务。自建服务见 [服务端部署文档](wristhyme-backend/README.md)。本地解析版使用在线搜索、榜单和歌词接口。播放和下载时，设备通过内置或导入的插件获取音频地址和音频。

本地解析版内置网易云公开音频和 Jamendo 公开音频。曲目可用性取决于平台及作品授权。其他平台可通过「我的 → 本地解析插件」导入相应的 LX 脚本。手机客户端和手表客户端都使用各自的本机插件。

## 安装包

从 [GitHub Releases](https://github.com/huasq49/Wristhyme/releases) 选择手机版或手表版。服务端版保持原生产签名。本地解析版使用独立应用标识和发行证书，两版能共存。

## 服务端与插件

[服务端](wristhyme-backend/)包含音乐 API、管理后台、LX 运行时、开源插件和 Docker Compose 部署文件。插件的用途和导入方式见 [服务端插件](wristhyme-backend/plugins/README.md)。

## 许可

Wristhyme 源码及随项目编写的内置插件使用 [AGPL-3.0-or-later](LICENSE)。QuickJS 及其他第三方组件保留各自的版权和许可证。详见 [QuickJS](android-local/app/src/main/cpp/quickjs/LICENSE) 与 [服务端第三方声明](wristhyme-backend/THIRD_PARTY_NOTICES.md)。
