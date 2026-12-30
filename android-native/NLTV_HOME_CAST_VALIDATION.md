# NLtv 1.0 · 首页、投屏、换源与影视源优化验收说明

## 改动范围

本次以用户上传的 NLtv 完整源码为基线，实际 Android 工程为 `android-native`。根目录遗留 WebView Android 工程、Web、Windows、后端、COUI 库、应用包名、版本号、原有隐私隔离及 R8/CI 配置均不修改。新增文件与修改文件仅位于 Android 原生工程中。原目录名虽然含旧版本号，应用 Gradle 配置仍为原有 1.0 / 64。

| 需求 | 实现 |
|---|---|
| 首页按钮清理 | 删除主空间和隐私首页顶部快捷按钮、stickyHeader 和相关回调；“我的”中原功能入口保留。 |
| 影视分区 | 十个独立的横滑海报分区；热门电影、热门剧集、高分电影、华语剧、美剧、日剧、韩剧、动漫、纪录片、综艺。分区各自加载、按实际返回数量累进分页、去重、失败重试；保留既有继续观看和首页轮播。优先采用参考项目的豆瓣分页查询，首屏不可用时回退 NLtv 原有目录 API。上游如只提供固定数量榜单，不伪造额外榜单名次。 |
| 投屏 | 主空间普通点播/直播播放器增加 Material 3 投屏入口，竖屏信息区及横屏控制区可使用。采用 SSDP + UPnP AVTransport / DLNA：发现同一局域网电视，用户选择后发送播放地址，电视接受指令后本机暂停，支持停止，普通点播尽力同步进度。退出播放器或切集尝试停止旧投屏。保持全局禁止 HTTP 明文流量，只允许专门的 LAN 控制通道访问验证过的同网段响应设备，不支持任意 URL 重定向。为保持原有隐私隔离，隐私空间不向外部电视发送片名或 URL。B 站本机会话、DRM、仅客户端可访问及需要特定请求头的播放流不支持直连投屏；电视格式能力和网络决定实际播放效果。 |
| 异常换源 | 保留有限的一次同源备用线路尝试；终止性错误后在原播放器自动弹出同名片源选择器。优先复用本空间真实查询/目录匹配缓存，缺少候选时仅在弹窗内部自动匹配，不跳搜索页、不记搜索历史。检查同名、可用性、已知年份和豆瓣 ID 冲突；实时延迟优先排序；匹配具体集名/数字集号后复用进度，无法确认同一集则显式让用户选集并从头播放。不自动选择未经确认的影片。 |
| 顶栏 | 搜索结果页的 COUI 2.3.0 官方 InputField 与 ChipTab 放入现有 COUI LargePageBar 的统一 bottomContent；合并、排序、来源选择及源管理状态继续沿用真实业务状态。点播分类和直播相关顶部控件使用同一适配器，其他内容/弹窗沿用原 Material 3。 |
| 默认来源 | 每个空间的新默认策略开启各自允许的来源，新发现来源也默认为开启；已有明确禁用/一键禁用/隐私标记等设置继续有效。默认开启不等于把隐私来源公开给主空间，也不绕过 VPN/内容过滤。升级版没有明确关闭的旧默认关闭源会按新默认规则开启。 |
| TVBox 源 | 38 条全部为 type=1 MacCMS 接口（32 HTTPS，6 HTTP），28 条已有，10 条新增。按规范化 URL 和 SHA-256 稳定键去重，既有键、隐私标记、别名保留，追加来源标记。合并后 350 个内置点播接口（153 主空间目录、197 隐私目录）及 5 个预置直播列表（包括新增 IPv6 M3U）。直播 EPG 地址仅保留原始字段，原播放器没有新增 EPG 节目单解析功能。HTTP 接口沿用已有 HTTPS 代理、JSON/XML 解析和超时逻辑，不执行 TVBox 蜘蛛/JAR。附件宣称的互联网上可用性没有在本次环境逐一复测。 |

## 实际测试结果

- PASS：`ci/check-v1-rules.sh` 执行原有 36 项 Java 生产规则断言。
- PASS：`ci/check-dlna-rules.sh` 使用 Java 21 实际编译并执行 36 项协议断言，包括 LAN 地址、子网、SSDP、同源控制地址、UPnP XML、SOAP 转义、进度格式、HTTP 长度及 chunked 响应、重定向/外部实体拒绝。
- PASS：全部 38 条点播 URL 和 1 条直播 URL 按规范化地址覆盖；350 个点播键唯一且与 SHA-256 规则一致；既有 197 个隐私标记未改变；Android XML 可解析，R8 Full/minify/shrinkResources 原值不变。
- PASS：整个交付 ZIP 完整性及原始工程文件比较，原有文件均保留，非 Android 原生工程文件逐字节不变。
- 已新增但未运行：`CtDiscoveryPaginationTest`、`CtSourceSwitchTest`、`CtSourceSelectionTest` 首次启用测试。
- BLOCKED：实际执行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleRelease` 时，Gradle Wrapper 下载 9.3.1 失败（`java.net.SocketException: Network is unreachable`）。该失败发生在 Kotlin/Compose 编译前，当前没有 SDK、真机及项目依赖缓存，不能确认 Android 构建、R8 输出、安装或真实电视兼容性已通过。此 ZIP 不是编译后的 APK。

## 编译与发布（小白操作）

1. 解压 ZIP，在 Android Studio 的 Open 中选择解压后最外层目录下的 `android-native`（不要选择根目录旧 `app` 模块）。
2. 原项目要求 JDK 17 或兼容的 Gradle JVM、Android SDK 37.2，AGP 9.1.1、Gradle 9.3.1。安装项目所需 SDK 与依赖，不要为了临时编译随意降级。
3. Linux/macOS 或 Git Bash：
   ```sh
   cd android-native
   bash ci/check-v1-rules.sh
   bash ci/check-dlna-rules.sh
   bash ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
   ```
   Windows PowerShell：
   ```powershell
   cd android-native
   .\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
   ```
4. 通过后检查 Release 文件 `app/build/outputs/apk/release/app-release-unsigned.apk` 和 `app/build/outputs/mapping/release/mapping.txt`，使用原项目发布证书签名；不提交证书或密码到 Git。签名 APK 才能发布。
5. 保持云端强制版本检查一致。原版本号 1.0、版本代码 64 未主动修改；如正式发行渠道要求递增，请先按照原有 NLtv 发布流程协调本机版本名、versionCode、云端配置和签名，避免强制更新锁定所有用户。

## Release 真机验收清单

- 首页：主/隐空间没有旧快捷入口；继续观看正常；十区分别横向滑到尾端触发续页；弱网单区失败不影响其他分区；返回详情后恢复已加载数据。320dp、平板、横屏、夜间及大字体检查列表。
- 发现：切换热榜、豆瓣、番剧和点播分类；分页短页/重复页/空页不会重复刷新或重复卡片；上游榜单不支持分页时显示实际数量。
- 搜索：键盘搜索、清空、历史、合并同名、三种排序、来源筛选、回退和键盘遮挡；检查 COUI 顶栏实际层级和滚动投影。
- 片源：新安装分别进入主空间和已授权的隐私空间检查默认开关；手动禁用、批量禁用、重启和不同网络/VPN保持原设置。真实访问 38 个接口，逐条验证列表、搜索、详情、播放授权、HTTP 代理和 IPv6 网络。
- 换源：用测试源制造播放异常，在原页看自动弹窗；同名不同年份不能误选，集号相同可续播，集号无法确认需用户选择；失败候选可返回。翻转屏幕、退后台、切换网络和隐私锁定，确保迟到结果不外泄。
- 投屏：Android 13–16 的原生、ColorOS、HyperOS、One UI 等系统与支持 DLNA 的电视在同 Wi-Fi，尝试搜索、连接、选择、停止、切集、断网、路由器隔离；确认本机只在电视接受指令后暂停。电视不支持 HLS/DASH、HTTPS、IPv6 路由或源需要特殊请求头时应合理报错；不能承诺所有品牌和所有电视。隐私空间保持无投屏入口。
- 正式发布：Release 带 R8 mapping，真实签名安装运行，GitHub Actions 通过后再推送更新配置。

## Git 提交描述

feat(android): 优化首页横滑影视分区与 COUI 搜索顶栏，新增 DLNA 投屏、同名自动换源及 TVBox 来源，并默认启用本空间点播源
