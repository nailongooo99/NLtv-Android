# NLtv v0.8.12 · COUI 导航第一阶段改造与验收说明

> 本交付是完整源码工程。**不是已验证的正式 APK**。在本次执行环境内，Gradle Wrapper 下载因
> 网络不可达而失败；无 Android SDK / 模拟器，故未完成 Android 编译、R8 执行或真机验收。
> 请在具备项目原有构建工具链的环境通过下列构建和设备检查后再发布。

## 范围及实现

- 依赖固定使用 `io.github.suqi8.coui.kmp:coui-ui:2.3.0` 与
  `io.github.suqi8.coui.kmp:coui-blur-android:2.3.0`。依据随附的 COUI 2.3.0
  源码核对 API；没有复制/替换官方组件或引入另一套模糊实现。
- `CtNavigationScaffold` 保持 Material 3 Scaffold 与 NLtv 主题。页面的
  `rememberLayerBackdrop` 由当前页面作用域管理，`Modifier.layerBackdrop` 只置于页面内容
  与不透明主题背景上；顶栏、底部导航、其渐隐层、详情浮动操作区和独立弹窗窗口均不参与这次记录。
  普通/隐私空间仍由 MainActivity 原有 key 边界隔离；切换标签/路由或离开详情页重新建立采集生命周期。
- `CtLargePageBar` 仍使用真实 COUI Large TopAppBar。启用模糊时容器透明，
  `TopAppBarGlow` 通过 `scrollBehavior.state.glowScrollOffsetPx` 在绘制阶段读取滚动值，
  使用官方 30px、24dp、30dp 及非线性渐进曲线的默认行为；关闭模糊时使用主题实色。
- 底栏仍使用 FloatingNavigationBar、FloatingNavigationBarItem 和独立
  FloatingNavigationBarAccessory；通过 LocalMaterialBackdrop / MaterialBackdropProvider
  将 COUI MaterialBackdropSpec 映射至 couiViewBlur，使用官方 25px 与深浅色混色方案、
  组件自带形状裁剪、高光、阴影和触摸聚光。FloatingNavigationBarScrim 使用 NLtv 背景色，
  位于采集内容之外、胶囊之下，仅在底栏可见时存在。
- Scaffold 的实际测量高度和系统 Insets 通过 LocalShellPadding 分发给列表 contentPadding；
  分类和发现页的固定筛选控件由 COUI TopAppBar.bottomContent 统一测量；其他固定搜索/筛选控件
  仍由 CtPinnedPageHeader 测量并叠放在列表之上，保留可操作性。
  全宽列表及网格可滚动至顶、底栏下方，首尾保留安全间距。在短窗口/大字号时固定控件可滚动。
  IME 由外层统一处理，导航条使用 COUI bottomInsets 与底部切口的并集。
- 标签选中由原 CtTab 状态决定；标签作用域内共同保存 COUI TopAppBarState 与
  可保存的列表状态；对当前标签的重复点击不再次派发路由。真实切换标签时原数据获取路径保留。
  对发现页临时骨架使用与实际列表不同的列表状态，避免骨架直接截断已保存的滚动位置。
  若返回时服务器数据量或分页内容已改变，恢复位置仍受可用项目数量限制。
- 系统减少动态效果时禁用额外的顶栏跟随/吸附动画和胶囊外部过渡动画，
  内部组件仍遵循官方实现和系统 Compose 动效时长设置。
- 前台且存在 GPU 硬件加速、RuntimeShader API 和基础 AGSL 编译能力时启用实时材质；
  不满足时不建立采集层，回退至主题实色导航。基础 shader 探针不等同于完整 OEM GPU 稳定性验证。
- 本阶段未修改播放器、播放源接口、搜索业务请求、隐私身份验证、数据隔离、自动锁定、
  FLAG_SECURE 或原 R8 / Release 签名设置。本地遗留 android-native/coui 目录未加入
  settings.gradle.kts，未在 app 依赖中引用，保持原样且不参与 Gradle 构建。
  WebView 登录页继续采用原无采集的实色顶栏，不对 WebView 进行截图或采集。

## 手势冲突处理

CtPrivacySwipe 是无 Android 依赖的单手势仲裁对象。只有初始触点在胶囊且在系统长按时间前
未越过 touchSlop，之后左移达到 48dp、以水平左移为主时才显示入口。
普通点击与长按时间前的快速横滑仍交由 COUI；垂直主导、多指、右移或取消不会开启私密入口。
一旦进入隐私左滑分支，父级 PointerEventPass.Initial 消费后续变化并在此手势期间阻断
COUI 的 tab 回调（包括 COUI 取消时可能提交 pending slide 的情况）。
终止事件经过 Final pass 后复位回调门控；未完成的已触发手势清理入口；
切换标签、路由、空间与 Activity ON_STOP 清理临时状态。
胶囊和独立按钮共用页面 backdrop，但由 COUI 使用各自形状进行裁剪。

## 文件清单

以下路径相对于 android-native，除 CI 外均为导航/布局及其测试。

| 文件 | 变更 |
|---|---|
| app/build.gradle.kts | 增加同版本 COUI Blur 依赖 |
| CtNavigationScaffold.kt | 新增统一页面采集、GPU 检查、材质桥接、Scaffold 与 COUI 滚动状态 |
| CtLargePageBar.kt | 真实 TopAppBarGlow、主题适配及实色回退 |
| MaterialSurfaces.kt | 动态安全 padding 与固定内容控件布局 |
| OpenCtUi.kt | 主导航容器、底部 Scrim/材质、标签与手势联动、首页/收藏/我的 padding |
| CtPrivacySwipe.java | 新增独立隐私手势仲裁 |
| OpenCtDiscover.kt | 固定筛选层及列表安全区域、恢复状态隔离 |
| OpenCtSearch.kt | 搜索控件及结果布局（业务逻辑不变） |
| OpenCtLive.kt | 直播页面固定控件和列表安全区域 |
| OpenCtVodPage.kt | 点播页面固定控件和列表安全区域 |
| OpenCtDetailPage.kt | 详情顶栏和布局；浮动播放操作区脱离采集层 |
| OpenCtCatalogDetail.kt | 目录详情顶栏和布局；浮动操作区脱离采集层 |
| app/src/test/java/.../CtPrivacySwipeTest.kt | 新增手势逻辑单元测试 |
| ../.github/workflows/android-native.yml | 在原 Release CI 增加 assembleDebug；仍校验 unsigned APK 与 R8 mapping |

Kotlin/Java 源文件均位于 `app/src/main/java/com/rcst20/currentmusic/engine/`。

## 本次实际验证

| 项目 | 结果 |
|---|---|
| 隐私仲裁 JVM 独立测试 | PASS，使用实际 CtPrivacySwipe.java 编译执行 19 条断言，覆盖点击、横滑、长按、阈值、释放、纵滑、多指、右移和无效触点 |
| COUI API 静态核对 | PASS，使用上传的 2.3.0 源码核对 23 个 COUI 导入符号及关键调用签名 |
| 源文件差异范围 | PASS，原 ZIP 940 个文件无删除；修改限于清单所列代码及 CI |
| R8 配置静态检查 | PASS，android.enableR8.fullMode=true、isMinifyEnabled=true、isShrinkResources=true、原断言签名规则保留 |
| Gradle Debug / UnitTest / Release | BLOCKED，Gradle Wrapper 下载 gradle-9.3.1-bin.zip 报 java.net.SocketException: Network is unreachable；未开始 Android 编译 |
| Compose 真机、GPU/R8 实际产物 | 未运行，当前执行环境缺 Android SDK、设备和必要依赖 |

## 在 Android Studio / 本机复验

从项目根目录进入 android-native。保留原工程指定的 Java、Gradle、AGP、
Kotlin、Android SDK 37.2 和依赖版本。需要网络、Android SDK 和相应的构建工具；
首次构建会下载 Gradle 和 Maven 依赖。

Linux/macOS：

```sh
cd android-native
bash ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Windows PowerShell（从项目根目录进入）：

```powershell
cd android-native
.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

预期 Debug APK：`app/build/outputs/apk/debug/app-debug.apk`。
预期 Release APK：`app/build/outputs/apk/release/app-release-unsigned.apk`。
检查 `app/build/outputs/mapping/release/mapping.txt` 存在并含 `# compiler: R8`。
Release 沿用原工程策略为未签名包，正式安装/更新前须使用开发者自己的签名密钥。
原 GitHub Actions 仍仅上传 Release unsigned APK，无需关闭 R8 或资源压缩。

## 必须完成的真机验收（以下均尚未执行）

1. Android 13 至目标系统；至少 Google Pixel、三星、OPPO/OnePlus、vivo、荣耀、小米等不同设备。
2. 首页/发现/收藏/我的：首屏、逐步滑动、快滑、惯性、反向回顶部、首尾项完整显示。
   查看顶栏渐进模糊和胶囊裁剪，关闭/开启深浅色主题，检查图标始终清晰。
3. 快速重复点击、左右滑选、切换其他页返回，检查 Tab 与实际页面、折叠标题与滚动位置同步。
4. 搜索及点播键盘显示/关闭，横竖屏、刘海、三键导航和手势导航，检查无永久遮挡及多余底部占位。
5. 普通空间长按后向左拖、取消、快速横滑、垂直拖、多指；确认只在正确手势显示入口，
   隐私验证前仍在普通空间，完成验证后进入隐私空间；切出后台再回来验证自动锁定及 FLAG_SECURE。
6. 系统关闭动画；观察 COUI 内部动画是否符合设备系统时长设置。
7. 关闭硬件加速的测试宿主/不支持 Shader 的设备，验证实色回退、正常交互和无崩溃。
8. 密集海报快速滑动、反复切换主题/标签/详情、长期使用；用 Android Studio Profiler、
   FrameTimeline 或 Perfetto 测量 Frame/Jank、PSS 与 GPU 指标。不得以减弱 R8 作为构建修复。
9. 通过 CI Release 包复测以上重点场景；没有 R8 mapping 或真机证据时不要宣称正式发布验收通过。

## Git 提交描述

`refactor(android): 接入 COUI 2.3.0 统一导航实时模糊并优化滚动安全区域与隐私手势仲裁`


## 分类顶栏模糊补充修复（Phase 1 Category Glow Fix）

问题：上一版的发现页/点播分类页（隐私空间的分类入口也直接复用点播页）将固定分类栏放在
CtPinnedPageHeader 内。该组件位于页面内容采集树内，并带不透明背景。
COUI 的 TopAppBarGlow 仅覆盖 Large 标题栏，不覆盖分类栏，造成渐进模糊非连续。

本次仅修改分类相关导航结构：

- 新增 CtPageSlots 将同一页面状态的分类前景控件与滚动列表分开传递。
- 普通发现（热榜、豆瓣、番剧、点播分类）、隐私空间分类和独立点播入口全部将分类控件
  交给 COUI TopAppBar 的官方 bottomContent。普通发现嵌套点播分类时合并两层分类控件，
  不建立第二套顶栏或模糊层。
- COUI 2.3.0 的布局将 bottomContentPlaceable.height 加入 layoutHeight，再调用
  measureGlow(statusBarInsetPx + layoutHeight)，并额外测量 24dp 渐进带；由此在标题、
  来源类型、影片分类、题材与搜索框背景之间连续使用同一 TopAppBarGlow。
  按钮、标签和搜索框位于 Glow 之后，不参与背景录制且保持清晰。
- 保持页面原 Material 3 颜色、部件、indication、文字选择与 overscroll；
  不改分类查询、分页、播放源、隐私认证、路由及底栏业务。
- 根据可用窗口高度限制固定控件的最大高度，并支持短窗口内的垂直滚动。
  实际列表头部安全区仍由 Scaffold 测量（包含标题及分类控件），不再重复添加分类高度。
- 使用原 COUIScrollBehavior 和同一 LayerBackdrop；不复制 Shader、不创建第二个捕获层。

本次源码变更：CtLargePageBar.kt、CtNavigationScaffold.kt、OpenCtUi.kt、
OpenCtDiscover.kt、OpenCtVodPage.kt。新增 CtCategoryTopBarTest.kt（androidTest）
用于在设备上检查分类控件随顶栏测量、首项位于安全区域及滚动后仍可点击。
该布局测试尚未由 Android 设备执行。

验证：已核对随附 COUI 2.3.0 的 bottomContent 与 measureGlow 实际测量/绘制源码，
并比对上一版工程，确认点播请求状态与回调不变；再次尝试 Gradle Debug、DebugAndroidTest、
Release 和 UnitTest，仍在下载 Gradle 9.3.1 时遭遇 Network is unreachable，
无法实际编译或验收 GPU 像素效果。

连接设备后从 android-native 执行：

```sh
bash ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.rcst20.currentmusic.engine.CtCategoryTopBarTest
```

真机重点：四个发现分区、隐私空间分类、独立点播页分别从首屏滚至海报经过分类栏背后，
确认模糊从状态栏/标题至分类栏下方连续减弱，横屏、IME、深浅色、返回顶部及切换空间均无残留。
其他非分类页面保持上一版实现。

Git: fix(android): 将普通与隐私分类栏接入 COUI Large 顶栏连续渐进模糊
