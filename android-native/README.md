# NLtv（Android 原生影视客户端）

本项目使用 Kotlin、Jetpack Compose Material 3 与 AndroidX Media3。
仅包含 OpenCT 影视功能；不需要 Current 账号，不访问 Current 登录/同步/应用更新接口。
本机收藏、播放进度、搜索历史、广告标记、直播源、设置及 JSON 手动备份继续支持。
公开影片目录、影视服务 API 和独立的 B 站本机登录/播放仍需要网络，遵循来源许可及地区、会员和 DRM 限制。
旧 Current 账号下的本机数据不自动合并，请在升级前由旧版导出 JSON，然后在 NLtv 的设置中导入。

## 构建
请使用 Android Studio 打开本目录，保留原项目的 AGP、Kotlin、Compose BOM、Gradle Wrapper 及 SDK 版本。
最低 SDK 26（Android 8.0），目标 SDK 36，编译 SDK 37.0。
Android 12 以上采用 Material You 动态颜色，较早设备使用 Material 3 默认明暗配色；支持宽屏导航栏及横屏、画中画（设备具备能力时）。
应用 ID 和原签名配置未改动，避免破坏原安装身份。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:assembleRelease
```

Windows PowerShell 用 `./gradlew.bat` 替代 `./gradlew`。
Release 已启用 R8 Full（AGP 默认 Full 模式）、代码优化及资源收缩；
正式签名沿用 `ENGINE_KEYSTORE_FILE`、`ENGINE_KEYSTORE_PASSWORD`、PKCS12 和 `engine-pocket` 别名。
不配置签名时 Release APK 为未签名包，无法直接安装；使用原密钥或 Android Studio 的 Generate Signed App Bundle or APK。
APK 位于 `app/build/outputs/apk/release/`，反混淆文件位于 `app/build/outputs/mapping/release/mapping.txt`，发布后需保留。

## 验收
- 无登录进入首页、发现、收藏、我的、设置，并切换系统/浅色/深色主题。
- 搜索、播放源、直播、选集、播放、进度恢复、收藏、手动导入导出和记录清理。
- 真实 Android 8、12、16 及不同品牌设备，测试横竖屏、画中画、系统手势及软键盘遮挡。
- B 站登录仍为独立本机凭据，原依赖 Current 的服务端播放通道已移除；不具备播放权限时使用官方页面。
- 发布前在真实设备测试签名 Release，尤其关注 R8 后的 Media3 播放及进程恢复。

注：仓库其他 Web、旧版 WebView、Windows、服务端与历史文档保留原状，非本次原生 NLtv 发布目标。

## 本次交付的实际验证

通过：Kotlin 源文件的括号/字符串词法检查、源代码移除项扫描、XML 解析、drawable/string 资源引用检查、CI YAML 解析、R8 配置检查，以及原生客户端外 641 个文件与原始 ZIP 的逐字节对比。

未完成：执行 `./gradlew --no-daemon :app:testDebugUnitTest :app:assembleRelease` 时，Gradle Wrapper 无法连接 services.gradle.org 下载原版 Gradle 9.3.1（Network is unreachable），未进入 Kotlin 编译、单测、R8 或设备运行阶段。新增 JVM / Android 测试留待有 SDK 和网络的环境执行。此 ZIP 是完整源代码，不是已验证的 Release APK。
