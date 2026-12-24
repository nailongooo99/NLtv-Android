# OpenCM 0.3.3：更换 OpenCT 视频控制栏

> 0.3.4 已改用 Media3 官方 Material3 Compose `Player`，修复本版点击无法隐藏控制栏的问题；
> 见 [0.3.4 交付说明](android-native-openct-official-controls-0.3.4.md)。

## 问题与结构调整

旧版 PlayerView 内置控制器与 Compose 透明手势层叠放，手势层位于控制器之上，
覆盖区域的按钮事件会被手势层接收。窗口、全屏和窗口外的重复按钮也分属不同控制区域。

现改用 Media3 Compose ContentFrame 输出画面，移除 PlayerView 与其内置控制器。
自有 Compose 控制栏在绘制和点击顺序上都位于视频手势层上方，按钮、进度条与菜单使用标准 Compose 组件；
视频空白区域承担点按 / 双击 / 长按。字幕保留独立的 SubtitleView 渲染。

参考 [Android 官方 Compose UI 说明](https://developer.android.com/media/media3/ui/compose)，
新增 `androidx.media3:media3-ui-compose:1.11.1`（Apache-2.0），与现有 Media3 版本一致，
许可已补充到 THIRD_PARTY_NOTICES.md。新控件由本仓库独立实现，不复制演示应用源码。

## 操作

- 窗口与全屏共享播放 / 暂停、前后 10 秒、可拖动进度、倍速、选集、前后集、全屏和画中画。
- 正常播放数秒后收起控制栏，暂停、加载、拖动进度、长按、菜单或倍速面板打开时保持显示；
  收起后保留显示控件入口，并遵循系统无障碍推荐的显示时长。Android 8/9 不调用仅 API 29 提供的
  推荐超时接口，固定使用 4 秒；Android 10 及以上读取系统建议值。
- 窄窗口把前后集与画中画收进「播放选项」，短窗口将播放按钮移到控制行，减少按钮挤压。
- 直播显示专用标记，隐藏无效的进度拖动与快进快退；未知时长的点播禁用跳转且进度不显示为满格。
- 进度拖动按当前媒体 ID 提交，切集后旧拖动回调失效；倍速从实际播放器状态读取。
- 保留点按显隐、双击画面左右跳转、长按临时 3 倍速，以及画中画、收藏、换源和后台媒体服务。
- 移除窗口下方与全屏额外一行的重复播放控制；下方保留影片资料、收藏、换源与选集快捷入口。

## 构建边界

版本 `0.3.3` / versionCode `22`。按本机用户约定，不运行测试，不启动模拟器，
直接进行 GitHub Actions 签名生产构建。发布核对 CI 提交、包名、版本、签名、大小和 SHA-256。
控件实际触摸体验、无障碍、横竖屏及画中画效果尚待设备反馈，不以构建通过替代运行验收。

## 构建与产物记录

- 代码提交：`9118029` 主体（统一 Compose 视频控制栏），`01e5b37` 修复嵌套作用域编译错误与 Android 8/9 API 29 兼容；分支 `codex/engine-pocket-production`。
- 首轮构建 `47624973787` 失败：插件解析瞬时失败后重跑，暴露 Kotlin 嵌套作用域与 Android 8/9 兼容问题；修复后 run `47625903414` 两个 job 均成功：签名生产 APK `146007164703`，API 文档生产构建 `146007164915`。
- APK artifact `15978096026`，artifact zip SHA-256 `a23bc1ac838433f51a24c8dee84964b7b12db8f3cdff54f4c6b996c69a8b0117`，完整下载 14,085,920 字节。
- APK：`currentmusic-engine-pocket.apk`，15,266,042 字节，SHA-256 `30fec5811c612c82d61a0700eabc402835024ea3d277c84e0e7d172d8a678f8a`；`engine-android.json` 与 `SHA256SUMS.txt` 的版本、大小和哈希一致。
- 标识核对：包名 `com.rcst20.currentmusic.engine`，版本 `0.3.3` / `22`；`aapt` 读取的 `minSdk 26`、`targetSdk 36` 与构建配置一致。
- 生产签名：`apksigner` 证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与公开 assetlinks 指纹一致。
- 文档 artifact `15977253915`，2,460,725 字节，zip SHA-256 `62580ce3eaf6d420ef8bb5368ca994c3123cdd0a73d1fd44bda20d5f4fa9a61e`。
- 在线更新源：`/app/engine-android.json` 已返回 `22` / `0.3.3`；`/app/engine-download/currentmusic-engine-pocket-22-0.3.3.apk` 与 `/cm/download/currentmusic-engine-pocket-22-0.3.3.apk` 均完整下载 HTTP 200，15,266,042 字节，SHA-256 一致。
- GitHub Release `471007983`，标签 `opencm-v0.3.3`，目标提交 `01e5b37`；附件 `OpenCM-v0.3.3.apk`（asset `840057647`）上传状态 `uploaded`，摘要与 APK 哈希一致；未标记为仓库 latest（latest 仍为 CurrentMusic v1.28.87）。
- 控件触摸、无障碍、横竖屏与画中画仍未运行验收；以上仅为 CI 构建、产物、在线更新源、Release 与静态元数据核对。
