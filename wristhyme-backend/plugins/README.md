# LX 插件

随服务端源码提供十二个脚本。[网易云公开音频](netease-public.js)和 [Jamendo 公开音频](jamendo-public.js)为本项目编写，使用 AGPL-3.0-or-later。其余十个为原有音源，保留各自作者与许可声明。脚本清单见 [PUBLIC-SOURCES.txt](PUBLIC-SOURCES.txt)。

Docker Compose 将此目录以只读方式挂载到管理服务和 LX 运行时。管理后台会识别随包插件，可在「插件管理」中查看或测试。全局默认插件会用于相应客户端的插件解析请求，选择前请核对插件支持的平台。

如需安装其他授权插件，在后台上传原始 UTF-8 JS 文件。上传的插件初始禁用。也可将授权脚本放入此目录后重启管理服务和运行时。

墨澜和两份 K×H 的 API 密钥通过服务端根目录下的 `plugin-settings/settings.json` 注入。JSON 对象以完整脚本文件名为键、自己的 API 密钥为值。目录应仅供部署者和 LX 容器读取。
