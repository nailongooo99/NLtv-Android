# OpenCM 0.3.4：OpenCT 控制栏改用 Media3 官方组件

版本 `0.3.4` / `versionCode 23`。本批修复 0.3.3 自绘视频控制栏“点击无法隐藏”的问题，并按用户建议改用开源 Media3 Compose 组件，不再维护自绘手势/控制栈。

## 问题

0.3.3 用自绘 Compose 手势层 + 控制栏替换 PlayerView。实际使用中点击视频无法隐藏控制栏；继续在手势层、控制栏和播放器画面之间调整层级，容易重复造轮子并引入新的触摸冲突。

## 方案

- 使用 AndroidX Media3 官方 `media3-ui-compose-material3:1.11.1` 的 `Player`：
  - 官方 `ContentFrame` 输出视频画面，使用 `TextureView` 以保证 Compose 控件与点击层可靠覆盖；
  - 官方 Material3 `PlayerDefaults` 提供播放/暂停、前后跳转、进度条、字幕、错误层和点按显示/隐藏；
  - `showControls` 由点击状态控制，控制栏整体（含自定义顶部返回/标题）显示或隐藏。
- 只通过官方槽位补充 OpenCT 需要的操作：
  - 顶部：返回与影片标题；
  - 底部：选集、换源、官方倍速按钮、小窗、全屏；
  - 错误层：重试与换源。
- 移除自绘 `CtVideoClock`、`CtVideoSeek`、全屏手势层、`SubtitleView` 互操作和手动轮询进度。
- 新增依赖 `androidx.media3:media3-ui-compose-material3:1.11.1`（Apache-2.0）；未复制官方 demo 源码、图片或媒体素材。

## 行为变化

- 点按视频切换官方控制栏显示/隐藏；顶部返回/标题随控制栏一起隐藏。
- 播放/暂停、快进快退、拖动进度、倍速和字幕由 Media3 官方组件处理。
- 选集、换源、小窗、全屏仍可用；直播继续由官方进度组件处理。
- 不再提供自绘的“双击左右跳转/长按 3 倍速”；避免与官方控制栏的点击处理再次冲突。
- 控制栏不再自动收起；由用户点按隐藏（官方 `showControls` 语义）。

## 构建边界

- 按本机用户约定，不运行测试，不启动模拟器，直接进行 GitHub Actions 签名生产构建。
- 发布核对 CI 提交、包名、版本、签名、大小和 SHA-256。
- 控件触摸、无障碍、横竖屏、字幕和画中画仍待设备反馈，构建通过不等于运行验收。

## 构建与产物记录

- 代码提交：`193436c` 主体（改用官方 Material3 `Player`），`c474ccd` 追加 `TextureView`；分支 `codex/engine-pocket-production`。
- 工作流：`OpenCM · 生产构建` run `47627760436`，两个 job 均成功：签名生产 APK `146013112434`，API 文档生产构建 `146013112155`。
- APK artifact `15977768828`，artifact zip SHA-256 `64620d00b32924227885474b633015aea222e0de9678d23a70edb779591a0a21`，完整下载 14,295,534 字节。
- APK：`currentmusic-engine-pocket.apk`，15,838,322 字节，SHA-256 `af8b6b09048f5789ab6b55548aa68b069c8fc8ec8341ebe8aeba3b609ebac197`；`engine-android.json` 与 `SHA256SUMS.txt` 的版本、大小和哈希一致。
- 标识核对：包名 `com.rcst20.currentmusic.engine`，版本 `0.3.4` / `23`；`aapt` 读取的 `minSdk 26`、`targetSdk 36` 与构建配置一致。
- 生产签名：`apksigner` 证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与公开 assetlinks 指纹一致。
- 文档 artifact `15977514440`，2,460,725 字节，zip SHA-256 `c6a32aaebbcdaa0be94e8e5af53ced9df8a58d0e4b5d8741703722ed4afd620e`。
- 在线更新源：`/app/engine-android.json` 已返回 `23` / `0.3.4`；`/app/engine-download/currentmusic-engine-pocket-23-0.3.4.apk` 与 `/cm/download/currentmusic-engine-pocket-23-0.3.4.apk` 均完整下载 HTTP 200，15,838,322 字节，SHA-256 一致。
- GitHub Release `471021047`，标签 `opencm-v0.3.4`，目标提交 `c474ccd`；附件 `OpenCM-v0.3.4.apk`（asset `840122643`）上传状态 `uploaded`，摘要与 APK 哈希一致；未标记为仓库 latest（latest 仍为 CurrentMusic v1.28.87）。
- 控件触摸、无障碍、横竖屏、字幕与画中画仍未运行验收；以上仅为 CI 构建、产物、在线更新源、Release 与静态元数据核对。
