# OpenCM 0.3.5：OpenCT 发现、详情与播放页沉浸式重构

版本 `0.3.5` / `versionCode 24`。本批只调整 OpenCT 的呈现与排版，不改变播放服务、MediaSession、PiP、剧集/媒体项 extras、队列/进度/收藏存储和导航状态语义。

## 设计参考

以下项目仅用于研究公开界面结构、尺寸和交互模式；本项目独立实现，未复制其源码、XML、图片、字体、字符串、截图或影片素材。

- [Findroid](https://github.com/jarnedemeulemeester/findroid)：288dp 详情 backdrop、海报与标题层、全宽主播放按钮、tonal 次操作、剧集行。
- [NextPlayer](https://github.com/anilbeesetti/nextplayer)：视频优先的全屏布局、控制栏自动收起、暂停/操作时保持显示。
- [EasyBangumi](https://github.com/easybangumiorg/EasyBangumi)：source-first 顶栏、紧凑剧集网格、竖屏“视频 + 下方详情”。
- [AniHyou](https://github.com/axiel7/AniHyou-android)：banner/封面氛围、元数据层级、简介折叠。
- [CloudStream](https://github.com/recloudstream/cloudstream)：backdrop + metadata scrim、可展开简介、剧集面板。
- [Just Player](https://github.com/moneytoo/Player)：PiP/手势行为的宽松许可参考；本批不新增手势。

其中 Findroid、NextPlayer、EasyBangumi、AniHyou、CloudStream 为 GPL-3.0，只做设计参考；Just Player 为 Unlicense。本仓库仍为 MIT，不引入上述项目的代码或资源。

## 改动

### 共享壳层

- 顶栏收窄为 56dp：根页显示 `ModePicker`、搜索和设置；子页显示返回与页面标题；详情页隐藏壳层顶栏，由详情页自己绘制透明顶栏。
- 内容居中并限制 `widthIn(max = 1100.dp)`；底部导航最大 640dp、约 64dp 高，使用 primary/primaryContainer 选中色。
- 保留 tab/route/selected/profile、返回顺序、owner 重置、IME 隐藏底栏和 saveable state。

### 发现页

- “热榜 / 豆瓣 / 番剧 / 用户”改为 Material3 `PrimaryTabRow`；每类只保留一行可横向滚动的筛选 chip。
- 结果网格按 `dataKey` 重建，切换分区不再继承旧滚动位置；加载时显示骨架海报，条目使用稳定 key 与 `animateItem()`。
- 海报卡改为 2:3 图片、底部渐变、白色标题、评分/来源/画质徽标；图片不再重复读屏标题。
- 用户列表改为统一圆角 Surface 行，搜索框支持键盘搜索。

### 详情页

- 顶部 300dp 封面 backdrop，叠加暗色渐变；自己绘制透明顶栏。
- 海报、标题、元数据和来源/集数形成清晰层级；主 CTA 52dp，收藏/换源为 44dp tonal/outlined 按钮。
- 剧集使用 4 列（平板 6 列）48dp 网格，当前集 primary 高亮；只直接铺前 24 集，“全部选集”使用 `GlassSheet` + 懒加载网格。
- 简介使用 4 行折叠、`animateContentSize()` 和 bodyLarge 16/24；加载/错误状态保留封面、标题和重试入口。

### 播放页

- 保留 Media3 官方 Material3 `Player` 和单一 tap layer；不恢复自绘双击/长按手势，不新增第二套传输栏。
- 播放中 3.5 秒无操作自动收起控制栏；暂停、加载、操作时保持显示；加载时在画面上显示暗色遮罩与进度。
- 顶部视频控制栏标题改为 `titleMedium` 并附集数/直播小字；竖屏底部控制行只保留倍速、小窗和全屏，全屏才加入选集/换源。
- 下方内容改为可滚动信息区：标题 + 收藏、第 x/y 集/来源/直播等元数据、技术信息降级为 labelSmall、竖屏选集/换源、4 行可展开简介。
- 移除已失效的“双击左右快退/快进 10 秒、长按 3 倍速”提示、重复的时间/上一集/暂停/下一集和重复的选集/换源入口。

### 首页、搜索与收藏

- 首页保留信息架构，但复用新顶栏、海报卡与横向 rail；继续观看仅在有记录时显示，热门电影改为横向海报 rail。
- 搜索/收藏/历史复用新海报卡、章节头与带 liveRegion 的状态卡；保留流式搜索、来源过滤、画质排序和收藏行为。

## 明确未做

- 不新增依赖，不复制 GPL 代码/图片/字体/截图。
- 不改播放服务、MediaSession、PiP、媒体项 extras、队列/进度/收藏存储 schema。
- 不恢复 0.3.3 的自绘双击/长按手势，不新增第二层全屏手势。
- 不重排首页信息架构，不新增 hero 轮播；不做动态取色/AMOLED 主题。
- 不运行测试、模拟器、真机或本机生产构建；实际视觉、触摸、字幕、横竖屏和大字体仍待设备反馈。

## 验证边界

- 只由 GitHub Actions 执行签名生产构建；核对包名、版本 `0.3.5`/`24`、生产签名、APK 大小与 SHA-256。
- 构建成功不等于运行体验已验收；布局、点击、字幕、横竖屏和大字体仍需用户设备确认。

## 构建与产物记录

- 代码提交：`d41203b` 主体（0.3.5 UI 重构），`858b354` 修复浅色主题详情顶栏对比度；分支 `codex/engine-pocket-production`。
- 工作流：`OpenCM · 生产构建` run `47633064682`，两个 job 均成功：签名生产 APK `146029809638`，API 文档生产构建 `146029809335`。
- APK artifact `15981115961`，artifact zip SHA-256 `f3b840641dc3675e9bc891cdfdee4db2e2e64b7842eb343d4a3a6996c090c955`，完整下载 14,331,730 字节。
- APK：`currentmusic-engine-pocket.apk`，15,871,090 字节，SHA-256 `a922de2668bb8f8212eaf0339f7415cbea91b591ff756f41e8d5cfdbcc943ecb`；`engine-android.json` 与 `SHA256SUMS.txt` 的版本、大小和哈希一致。
- 标识核对：包名 `com.rcst20.currentmusic.engine`，版本 `0.3.5` / `24`；`aapt` 读取的 `minSdk 26`、`targetSdk 36` 与构建配置一致。
- 生产签名：`apksigner` 证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与公开 assetlinks 指纹一致。
- 文档 artifact `15980274249`，2,460,725 字节，zip SHA-256 `3bce2591e4aef0ad28be9012faf6dbd505d1e76e00825bb06dd8a2b0bf8e4235`。
- 在线更新源：`/app/engine-android.json` 已返回 `24` / `0.3.5`；`/app/engine-download/currentmusic-engine-pocket-24-0.3.5.apk` 与 `/cm/download/currentmusic-engine-pocket-24-0.3.5.apk` 均完整下载 HTTP 200，15,871,090 字节，SHA-256 一致。
- GitHub Release `471056851`，标签 `opencm-v0.3.5`，目标提交 `858b354`；附件 `OpenCM-v0.3.5.apk`（asset `840303787`）上传状态 `uploaded`，摘要与 APK 哈希一致；未标记为仓库 latest（latest 仍为 CurrentMusic v1.28.87）。
- 实际视觉、点击、字幕、横竖屏和大字体仍未运行验收；以上仅为 CI 构建、产物、在线更新源、Release 与静态元数据核对。
