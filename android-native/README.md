# NLtv（Android 原生影视客户端）

本项目使用 Kotlin、Jetpack Compose Foundation、COUI-Kit 2.3.0 与 AndroidX Media3。
仅包含 OpenCT 影视功能；不需要 Current 账号，不访问 Current 登录/同步/应用更新接口。
本机收藏、播放进度、搜索历史、广告标记、直播源、设置及 JSON 手动备份继续支持。
公开影片目录、影视服务 API 和独立的 B 站本机登录/播放仍需要网络，遵循来源许可及地区、会员和 DRM 限制。
旧 Current 账号下的本机数据不自动合并，请在升级前由旧版导出 JSON，然后在 NLtv 的设置中导入。

## 构建
请使用 Android Studio 打开本目录，保留原项目的 AGP、Kotlin、Compose BOM 和 Gradle Wrapper；COUI-Kit 2.3.0 使用上传参考包 README 指定的 Maven 坐标，版本固定为 2.3.0。
最低 SDK 33（Android 13），目标 SDK 36，编译 SDK 37.2（沿用原项目）。
采用 COUI-Kit 原生色彩、字体、圆角、浅/深色主题、底部 NavigationBar 与宽屏 NavigationRail；支持横屏、画中画（设备具备能力时）。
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

## 上一版 Material 3 与点播 / 直播源整合（历史记录）

- 首页与我的均新增“影视点播”入口，点播按来源选择、搜索和翻页。
- TVBox（23 个地址）、源合集-a（41 条）、源合集-b（127 条）、源合集-c（73 条）、ck_tv（50 条）共 314 条原始点播接口记录，去重后 164 个不同地址；原始记录、别名及来源保存在 `app/src/main/assets/vod_sources.json`。不同域名、路径、协议和查询参数均独立保留。
- TVBox 23 个地址默认开启；其他扩展与明确标记成人的来源默认关闭，避免首次全网并发。源管理可一键全部启用（确认后），独立切换、测速、恢复隔离、搜索与删除自定义源。既有成人内容过滤设置始终独立生效。
- 自定义点播支持单个 HTTP(S) 地址、每行“名称,地址”、URL 数组、MacCMS/LibreTV 的 `sources` / `api_site`、TVBox 普通接口 `sites` / `baseUrls`；支持 SAF 文件选择与粘贴 JSON/TXT。可导入上限 2 MB、500 个自定义地址。不执行远程 JAR、JS 爬虫或加密配置。
- 兼容 MacCMS JSON、传统 XML、查询参数和播放线路，优先使用可直接播放的 HLS / MP4 / DASH 等媒体地址，避免将网页解析器当成播放器流。HTTPS 直接访问，历史 HTTP 接口使用原有 OpenCT HTTPS 代理；不关闭证书校验或全局明文网络限制。
- 4 个预设直播地址；M3U / TVBox TXT 解析支持分组与同名多线路，预设可隐藏和恢复。
- 保留原应用 ID、版本号、Android 13 起步、目标 SDK 36、SDK 37.2、未签名 R8 Full Release。原有收藏、观看进度和 OpenCT/B 站逻辑继续保留。旧 COUI 参考模块保留在源码树中，但不进入 Gradle 构建，不在应用运行时加载。
- 资源地址由你提供的参考文件整理，可能已失效或存在地域、鉴权、版权限制。非 MacCMS 专有协议或特殊防盗链不能仅凭离线源码保证可用，请使用有授权的媒体内容。
- 新增 JVM 回归测试 `CtVodSourcesTest`，覆盖源导入、地址去重、JSON / XML、播放线路及直播格式、HTTPS MockWebServer 请求和内容筛选。当前工作环境无法下载 Gradle 9.3.1、缺少 Android SDK / 模拟器，因此尚未完成 Kotlin 编译、JVM 测试执行、R8 或真机验证。请在 GitHub Actions 或 Android Studio 完成构建并测试后再发布。

## R8 Full 未签名生产工作流（修订版）

本次仅删除 6 个无关工作流、替换 1 个 Android 生产工作流、调整 Release 签名配置及本说明。其余 721 个文件与上次交付源码逐字节相同。通过 YAML 结构、Shell 语法和模拟产物检查（未签名模拟包通过；已签名模拟包或缺少 R8 标记时拒绝）。再次执行 Gradle Release 构建，仍因下载 Gradle 9.3.1 的网络不可达而未进入实际编译；当前 ZIP 不包含已构建 APK。

## GitHub Runner 执行权限修复

已依据实际构建日志复现 `./gradlew: Permission denied`（0644 权限、exit 126）。改为 `bash ./gradlew --no-daemon :app:assembleRelease` 后，在相同的 0644 权限下测试已进入 Gradle Wrapper 的下载阶段；同时新增 `android-native/.gitattributes` 以保证 Linux Wrapper 的 LF 换行。当前环境的 Gradle 下载仍因网络限制失败，尚未验证完整编译。

## Kotlin 影视音轨查询编译修复（Fix2）

在实际 GitHub Actions 中已进入 `compileReleaseKotlin`，编译器报告 `OpenCtWatchInfo.kt` 缺少 `Tracks.selectedAudio()`，后续类型推断错误均由此相关。原始项目将这个共享帮助函数放在已移除的音乐 PlaybackService 中。原样恢复该函数到影视播放信息模块，显式限定返回 `Format?`，并增加 Media3 选中音轨的 Android 回归测试。静态检查未发现其他已删除的 Kotlin 扩展函数调用。当前本地环境无法下载 Gradle，完整编译及新增设备测试仍待运行。保持单工作流、Bash Wrapper、未签名和 R8 Full 配置不变。


## COUI-Kit 2.3.0 与参考库点播源迁移

- **329 个去重候选来源**：原 164 个地址保留；static-main 新增 3 个，tvbox1-main 新增 162 个。新增全部默认关闭，保留既有来源 key 与开关记录。新增来源未经在线实测，不保证可以播放。
- 使用 ci/source-audit.json 查看逐配置导入与跳过数量，包括 25 份具有有效来源声明的配置。TVBox type 0/1 的 HTTP(S) 普通 API 接入 MacCMS JSON/XML 客户端；5 个路径无法确认具体协议的候选源默认关闭并标记协议待实测。1019 条 type 3、34 条 type 4、1 条 type 2、2 条未声明类型的记录（含重复引用）不执行、不当作已支持的接口。相关 JAR/JS/Python/PHP、网页解析器和远程订阅不运行；无法从脚本或链接离线判断所有真实目录和授权状态。
- 来源管理提供来源类别检索与四种批量操作；成人启用/禁用分别关闭/开启全局成人内容过滤，非成人来源的开关不受该操作影响。全禁用同时阻止后续出现的未明确开启的来源，立即取消正在执行的全局搜索。分类依据配置元数据，混合目录按实际影片标签过滤，不能保证第三方未标记内容都被识别，不是家长控制。
- 点播页面读取 MacCMS JSON 的 class 或 XML 的 class/ty，使用 t 参数查询分类；有影片题材标签时可筛选当前页。类别接口不返回数据时仍支持普通搜索和翻页。
- 应用自有 Compose 界面使用提供的 coui-ui:2.3.0 和 coui-icons:2.3.0，不直接依赖 Material 3 主组件。老的本地 COUI 参考模块继续不参与构建。Android 系统权限提示、输入法、B 站网页内容、系统窗口和 Media3 视频画面由各自系统/第三方提供，不改变。
- Android 13 最低版本、原版本号和应用 ID、原未签名 Release、R8 Full、资源收缩及 CI 工作流保持原样。禁用全局明文网络不会被更改，HTTPS 代理继续沿用原逻辑。仅可使用拥有播放授权的影视内容。
- 离线验证：python ci/verify_source_catalog.py；新增 Kotlin 单元测试覆盖批量开关、分类及 Kvideo 导入，现有 Actions 执行 JVM 单元测试后构建 R8 Release。
- 本交付环境无法下载 Gradle 9.3.1（Network is unreachable），缺少 Android SDK 和设备，未成功执行 Kotlin 编译、JUnit、R8 产物构建、实际来源播放或真机 UI 测试。本 ZIP 是完整源码而非已验证 APK。请先在 Android Studio / GitHub Actions 构建再发布。

Git 提交说明：feat(android): migrate to COUI-Kit 2.3.0, integrate categorized VOD sources and persist bulk source controls
