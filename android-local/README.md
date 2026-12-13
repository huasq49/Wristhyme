# Wristhyme 安卓本地解析版

手机版和手表版共用 LX 插件运行时。搜索、榜单和歌词使用 Wristhyme 在线目录。播放和下载使用设备上的插件直接请求第三方音频。

## 内置和自定义音源

- 网易云公开音频支持平台公开提供的曲目。
- Jamendo 公开音频支持平台公开提供的曲目，适用作品原许可。
- 另外预装 10 个原有音源，可在「我的 → 本地解析插件」切换。详情见 [脚本说明](app/src/main/assets/lx/SOURCES.md)。
- 在「我的 → 本地解析插件」导入一个受信任的 UTF-8 LX JS 文件。导入时先在设备上检查初始化，可随时恢复默认内置插件。其他平台需要对应的插件及可用音源。

设备运行时采用 QuickJS，无文件系统或 Android 对象桥接。脚本可通过 LX 请求接口访问公开 HTTP(S) 服务。自定义 LX API 支持事件注册、HTTP 请求、计时任务和常用字节转换与哈希，使用额外私有接口的脚本可能需要适配。

## 构建

需要 JDK 17、Android SDK 35、NDK 29.0.13113456 与 CMake 3.31.0。Gradle Wrapper 使用 8.13。

```sh
./gradlew assemblePhoneRelease assembleWatchRelease testPhoneReleaseUnitTest testWatchReleaseUnitTest
```

Windows 工作目录包含井号时，可先设置 JAVA_HOME 和 ANDROID_HOME，然后运行本目录的 build.ps1。正式发行 APK 使用本地版独立证书，签名材料保存在发行环境中。

应用标识为 cn.tolike.wristhyme.local.phone 和 cn.tolike.wristhyme.local。两者分别与服务端版共存。

## 许可

Wristhyme 使用 [AGPL-3.0-or-later](LICENSE)。内置 QuickJS 取自上游 2026-06-04 版本，使用 [MIT 许可](app/src/main/cpp/quickjs/LICENSE)。上游源码归档的 SHA-256 为 b376e839b322978313d929fd20663b11ba58b75df5a46c126dd19ea2fa70ad2a。
