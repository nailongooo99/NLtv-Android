# NLtv 1.0 · 完整源码交付与验收

> 本次交付为原完整工程 + 需求对应的源码修改。不是已构建、安装或签名的 Release APK。
> 两次 Gradle Wrapper 构建均在下载 Gradle 9.3.1 时遇到 Network is unreachable；没有 Android SDK 或真机，未完成 Kotlin/Compose 编译、Android 单元测试、R8 运行与 OEM 实机联调。
> 已实际使用 Java 21 编译并运行生产代码中的独立规则测试，共 36 项断言通过；另附 Android/JVM 测试源码供完整环境验证。

## 1. 版本及改动范围

只修改真正的安卓原生项目 `android-native` 中与此次需求关联的实现、权限、版本配置和测试；保留项目原始目录名、其他平台工程与遗留资料。底部悬浮导航和顶栏的 COUI 2.3.0 实现、依赖与材质采集机制保持原样。新增及本次改造的界面采用 Material 3 控件，原有非本次需求涉及的控件不全局替换。

- 版本名：1.0；版本代码：64（原为 63）。应用 ID、minSdk 33、targetSdk 36、compileSdk 37.2、原签名规则不变。
- 外观 → 列表显示列数：首页、发现、搜索结果、影视点播、收藏分别支持 2–5 列，默认均 3；主空间和 NL 隐私空间各自持久化。继续观看、热门电影、隐私首页影片使用所选列数。发现里的点播分类使用发现列数，独立影视点播页使用点播列数。标题、来源、评分、质量及说明在狭窄卡片中使用单行跑马灯，系统减少动画时保留省略显示；完整标题仍在影片详情和无障碍文本中。
- 记录管理：两个空间都可清空本空间搜索记录，有二次确认。隐私空间另有观看历史与搜索记录独立开关（默认均关闭）。主动退出、锁定或应用退至后台导致自动锁定时清理；异常进程结束后下次启动通过持久化会话标记补清理。迟到的 Media3 播放检查点不会把已自动清理的观看历史写回。逻辑删除本地记录，不承诺存储介质级安全擦除，不删除收藏、广告标记、偏好或系统/第三方网络日志。
- 播放器：播放/暂停采用图形按钮，保留语义供读屏；播放速度采用 Material 3 多列自动换行的 Chip 弹窗并保留短窗口内部滚动。
- 片源选择：每次打开进行真实接口检测，打开期间约 30 秒触发一次刷新，取得新延迟即从低到高重排；保留现有健康检测并发上限、失败处理。HTTP 代理显示代理链路时间，B 站目录显示目录请求时间，均不等同于媒体 CDN 的实际缓冲速度。
- VPN：源管理可以为每个源设置自动检测、无需 VPN、需要 VPN，可按规则筛选。导入源支持可选布尔字段 `requiresVpn`。未连接当前应用可用的系统 VPN 时，明确需要 VPN 的源不参与 VOD 搜索与片源选择；未知源根据无 VPN 网络下实际可用情况呈现。仅在 VPN 下测速成功，不能证明关闭 VPN 一定会失败；也不能把普通超时判定为需要 VPN。换网或 VPN 开关变化后丢弃旧测速/搜索结果，需重试当前搜索。源管理保留不可用源，以便修改规则。直播 URL、第三方媒体 CDN、代理、远程目录的可达性和网络协议受各自服务商限制，不承诺全部片源或所有运营商可用。
- 在线更新：启动/回前台与前台周期检测；严格比较 trim/BOM 后服务器版本内容与本机版本名，不一致立即锁定主页面、隐私入口和播放器；不会以网络断开绕过已确认不一致。首次无法确认版本时显示重试；曾确认相同且网络暂不可用时允许使用，直至下次成功检测。版本一致时显示正常应用。
- 更新下载：按钮读取 JSON，展示说明与渠道，使用 Android DownloadManager 保存到系统 Download 目录并保留下载 ID；显示进度/取消/失败；成功后核对包名、云端版本名、版本代码、签名兼容性以及可选 SHA-256。前台自动尝试启动安装器。未取得安装未知来源权限时引导系统设置；系统未启动、安装器取消或进程重启后，仍展示下载目录和“立即打开”“采用其他方式打开”。仅识别本应用追踪的下载任务，不扫描用户所有下载文件。系统安装器最终决定能否安装。不会静默安装，不申请管理所有文件权限。

## 2. 云端配置（先配置好再发布）

`https://www.nailong.link/nltv/banbenhao.md` 必须为 HTTPS 200 直接响应的纯文本，比如正在发布本版时：

```text
1.0
```

请勿带 Markdown 标题井号、代码围栏或额外说明。以后发布 1.1 时，先准备已签名的 APK 和更新 JSON，再修改版本文件。否则所有确认不一致的旧客户端都会进入强制更新页面。

`https://www.nailong.link/nltv/gengxindizhi.json` 示例（请替换为自己的真实 APK 下载直链）：

```json
[
  {
    "新版本更新内容": "修复搜索记录问题并优化播放器",
    "channels": [
      {"name": "服务器1", "url": "https://example.com/NLtv-1.1.apk"},
      {"name": "网盘1", "url": "https://example.org/NLtv-1.1.apk"}
    ]
  }
]
```

JSON 必须使用标准英文双引号；可省略 sha256，或填真实 64 位十六进制 SHA-256（同一 APK 的全局校验值，也支持单独渠道覆盖）。不要字面填写“可选”。下载链接应直接返回 APK，不是要求登录或点击下载的网盘 HTML 分享页。APK 必须与已安装版包名一致、签名兼容、版本名与云端一致且版本代码不低于旧版。推荐 versionCode 每次递增。服务器两个控制文件未在本执行环境通过真实访问验证。

## 3. 构建与测试（原项目要求 JDK 17、Android SDK 37.2）

解压 ZIP，进入最外层目录里的 android-native，而不是旧的根 app 模块。

Linux/macOS:
```sh
cd android-native
bash ci/check-v1-rules.sh
bash ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Windows PowerShell:
```powershell
cd android-native
.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

项目原有 GitHub Actions 工作流 `.github/workflows/android-native.yml` 继续执行 Debug 单元测试和 R8 Full Release 构建，校验产物和 mapping。成功后：

- APK：`android-native/app/build/outputs/apk/release/app-release-unsigned.apk`
- R8 映射：`android-native/app/build/outputs/mapping/release/mapping.txt`

原配置 `android.enableR8.fullMode=true`、`isMinifyEnabled=true`、`isShrinkResources=true`、优化版 ProGuard 文件与 Release 无签名策略均保留。构建成功后用自己的原发布密钥签名 APK（Android Studio Generate Signed Bundle / APK），切勿把密钥或密码提交 Git；同一应用覆盖安装必须使用兼容签名。未签名 APK 不可作为云端升级文件。

## 4. 本次验证结果

- PASS：独立生产规则的 36 项 JVM 断言；运行脚本 `android-native/ci/check-v1-rules.sh`。
- PASS：检查原工程 ZIP 中所有文件仍在，非本次范围文件字节完全一致，未修改 COUI 顶栏、悬浮导航的实现代码、Web/Windows/后端模块、R8/CI 配置。
- PASS：检查新增 AndroidManifest 安装权限及播放暂停 VectorDrawable XML 可解析；文件打包完整性检查。
- 已添加但未运行：CtVersionUpdateTest（更新 JSON、版本号、校验字段、HTTPS 限制）；CtV1SettingsAndCleanupTest（主/隐空间隔离，5 页默认列数、持久化、四种清理组合、重启恢复）；NLtvSmokeTest 更新（允许正常与阻断两种真实版本状态，不增加 Release 绕过入口）。
- BLOCKED：Gradle Wrapper 下载 9.3.1 产生 `java.net.SocketException: Network is unreachable`，失败发生在实际编译前。
- NOT RUN：Android 编译、JUnit/Compose 真机测试、Release APK/R8 mapping 产出及各品牌系统安装器联调。不能声称这些已通过。

## 5. 发版前真机验收清单

1. 主/隐空间的五页逐一设置 2、3、4、5 列，重启验证持久化隔离；小屏 320dp、横屏、平板、夜间模式和大字号验证长标题/标签、触控、首尾导航 Insets。
2. 分别清空两个空间的搜索记录。针对隐私清理测试不选、仅观看、仅搜索、全选四种情况；主动退出、自动锁定、强行结束进程后重开；验证不会误删主空间或恢复已清理历史，收藏仍保留。
3. 播放、暂停、结束后重播；竖横屏选择全部 7 种速度，特别测试 320dp 短窗和大字号横屏。
4. 在无 VPN、有 VPN 和换 Wi-Fi/移动数据时打开源管理、源选择和影片详情；验证明确 VPN 规则、实时延迟排序、超时隐藏和可重试；代理耗时不当作媒体 CDN 延迟。实际哪些域名需要 VPN 不应在没有设备网络证据时硬编码。
5. 使用版本文件 1.0 验证正常启动；更改测试服务器至 1.1（不要直接影响正式用户）验证锁定、网络断开不得解锁、回前台重新检查、渠道显示、下载暂停/失败/取消/恢复、应用重启后重识别下载、校验失败拦截。
6. 使用同签名、正确包名和 versionName 的 APK；测试未知来源权限关闭和开启；尝试首次自动打开，取消安装后再用两个按钮；在 Android 13–16 和支持的不同品牌设备测试安装器/下载管理限制。
7. GitHub Actions 必须完整变绿，R8 mapping 标明 compiler R8；在 Android Studio 签名后安装实际 Release，确认无崩溃再上传云端。

## Git 提交描述

feat(android): 发布 NLtv 1.0，新增可配置影片网格、隐私记录自动清理、播放器与 VPN 片源优化及强制在线更新
