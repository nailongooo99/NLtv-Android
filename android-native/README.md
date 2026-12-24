# NLtv（Android 原生影视客户端）

本项目使用 Kotlin、Jetpack Compose COUI-Kit 与 AndroidX Media3。
仅包含 OpenCT 影视功能；不需要 Current 账号，不访问 Current 登录/同步/应用更新接口。
本机收藏、播放进度、搜索历史、广告标记、直播源、设置及 JSON 手动备份继续支持。
公开影片目录、影视服务 API 和独立的 B 站本机登录/播放仍需要网络，遵循来源许可及地区、会员和 DRM 限制。
旧 Current 账号下的本机数据不自动合并，请在升级前由旧版导出 JSON，然后在 NLtv 的设置中导入。

## 构建
请使用 Android Studio 打开本目录，保留原项目的 AGP、Kotlin、Compose BOM 和 Gradle Wrapper；COUI 原生模块使用参考包指定的 Compose 依赖以及 SDK 37.2。
最低 SDK 33（Android 13），目标 SDK 36，编译 SDK 37.2（COUI-Kit 要求）。
使用 COUI-Kit 固定日夜配色；Android 14 及以上采用原生玻璃底栏，Android 13 采用 COUI 胶囊按钮导航；支持宽屏导航栏及横屏、画中画（设备具备能力时）。
应用 ID 保持原样。Release 不配置任何签名密钥，生成未签名 APK。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
./gradlew :app:assembleRelease
```

Windows PowerShell 用 `./gradlew.bat` 替代 `./gradlew`。
Release 已启用 R8 Full（AGP 默认 Full 模式）、代码优化及资源收缩；
本项目的 Release 明确不使用任何签名密钥，不需要设置 GitHub Secrets 或本地签名文件。未签名 APK 无法直接安装，未来可用 Android SDK apksigner 对齐后的包进行签名并验证；覆盖升级必须使用原签名密钥。
APK 位于 `app/build/outputs/apk/release/app-release-unsigned.apk`，反混淆文件在本地构建输出 `app/build/outputs/mapping/release/mapping.txt`。

## GitHub Actions 自动构建

仓库仅保留 `.github/workflows/android-native.yml`，工作流名称为 NLtv - R8 Full Release。
向任意分支推送代码会触发构建，也可在 Actions 页手动运行（workflow_dispatch；工作流需存在于默认分支）。
无需创建 Environment、Secrets 或配置签名文件。GitHub 工作流使用 `bash ./gradlew` 启动 Gradle Wrapper，避免 ZIP 解压或网页上传后丢失执行权限（exit 126）。先执行 JVM 单元测试，再运行生产 Release 构建，并验证 R8 mapping、APK 结构及未签名状态。
成功后，在该次 Actions 运行记录的 Artifacts 下载 `NLtv-production`，包内只有 `NLtv-release-unsigned.apk`。不会上传 Debug APK、文档、Windows 等其他构建产物。

## 验收
- 无登录进入首页、发现、收藏、我的、设置，并切换系统/浅色/深色主题。
- 搜索、播放源、直播、选集、播放、进度恢复、收藏、手动导入导出和记录清理。
- 真实 Android 13、14、16 及不同品牌设备，测试横竖屏、画中画、系统手势及软键盘遮挡。
- B 站登录仍为独立本机凭据，原依赖 Current 的服务端播放通道已移除；不具备播放权限时使用官方页面。
- 发布前单独签名并在真实设备测试 Release，尤其关注 R8 后的 Media3 播放及进程恢复。

注：仓库其他 Web、旧版 WebView、Windows、服务端与历史文档保留原状，非本次原生 NLtv 发布目标。

## 本次 COUI-Kit 迁移与观看历史
- 内置上传的 COUI-Kit 17.0.3-alpha2 原生组件模块（MPL-2.0），不接入可选 Material3 兼容模块。应用 Compose 控件使用 COUI 组件、色板、字体、轮廓和反馈。
- Android 13（API 33）为最低版本；保留 applicationId、versionCode、versionName、目标 SDK 和未签名 Release 策略。
- 旧观看历史自动按规范化影片名称合并；明确发行年份不同的同名影片保持独立；备份导入保留最近一次播放的进度。收藏、广告标记、直播来源和搜索历史仍采用原格式。
- 静态检查：COUI 原生模块 183 个源码/资源文件逐字节一致；原生目标之外（除 Android CI）635 个原有文件逐字节一致；应用 XML、drawable 资源和组件命名参数扫描通过。
- 实际尝试 Gradle Wrapper 下载原 Gradle 9.3.1，环境返回 Network is unreachable；无 Android SDK/模拟器。未进入 Kotlin 编译、JVM 单测、R8 或真实设备验证。不得视为已验证 APK。
- 新增观看历史 JVM 测试，GitHub Actions 先运行单元测试再构建并检查 R8 Release；实际成功后才会提供未签名 APK。

## R8 Full 未签名生产工作流（修订版）

本次仅删除 6 个无关工作流、替换 1 个 Android 生产工作流、调整 Release 签名配置及本说明。其余 721 个文件与上次交付源码逐字节相同。通过 YAML 结构、Shell 语法和模拟产物检查（未签名模拟包通过；已签名模拟包或缺少 R8 标记时拒绝）。再次执行 Gradle Release 构建，仍因下载 Gradle 9.3.1 的网络不可达而未进入实际编译；当前 ZIP 不包含已构建 APK。

## GitHub Runner 执行权限修复

已依据实际构建日志复现 `./gradlew: Permission denied`（0644 权限、exit 126）。改为 `bash ./gradlew --no-daemon :app:assembleRelease` 后，在相同的 0644 权限下测试已进入 Gradle Wrapper 的下载阶段；同时新增 `android-native/.gitattributes` 以保证 Linux Wrapper 的 LF 换行。当前环境的 Gradle 下载仍因网络限制失败，尚未验证完整编译。

## Kotlin 影视音轨查询编译修复（Fix2）

在实际 GitHub Actions 中已进入 `compileReleaseKotlin`，编译器报告 `OpenCtWatchInfo.kt` 缺少 `Tracks.selectedAudio()`，后续类型推断错误均由此相关。原始项目将这个共享帮助函数放在已移除的音乐 PlaybackService 中。原样恢复该函数到影视播放信息模块，显式限定返回 `Format?`，并增加 Media3 选中音轨的 Android 回归测试。静态检查未发现其他已删除的 Kotlin 扩展函数调用。当前本地环境无法下载 Gradle，完整编译及新增设备测试仍待运行。保持单工作流、Bash Wrapper、未签名和 R8 Full 配置不变。
