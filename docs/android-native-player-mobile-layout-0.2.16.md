# OpenCM 0.2.16：移动端单页播放布局

版本 `0.2.16` / `versionCode 18`。本批只调整手机宽度下的播放页布局，不推进 B1/C1/C2 等业务阶段，不改变音源、AV3A 或 Atmos 边界。

## 布局

- 宽度低于 600dp 时，播放页改为单列：页头、封面与曲目信息、播放控制、歌词面板在同一页同时显示。
- 封面/信息块与歌词面板使用纵向权重分配剩余高度；短屏时 `CoverPane` 自动切到小封面横排，避免歌词和控制被挤出。
- 超短可用高度仍保留整页滚动兜底；正常竖屏手机不需要切换“封面/歌词”。
- 600dp 及以上继续使用左右分栏：左侧封面、信息与控制，右侧常驻歌词；两栏歌词面板统一使用当前封面玻璃背景。
- 手机页头移除“封面/歌词”切换，只保留收起、更多与播放状态；歌词进入播放页时即加载，沿用跟随、偏移、缓存、匹配和长按帮助。

## 行为边界

- 不改动播放、队列、通知、音质选择和媒体会话逻辑。
- 不新增依赖、图标或第三方素材；复用现有 `CoverPane`、`PlayerTransport`、`GlassPanel` 和 `LyricPage`。
- 不改变平板/大屏分栏阈值（600dp）；不新增悬浮歌词、歌词本或全屏歌词模式。
- 不在本机运行 Gradle、测试、lint、模拟器或生产构建；APK 只由 GitHub Actions 签名构建。

## 验证边界

- 需要核对 CI：包名 `com.rcst20.currentmusic.engine`、版本 `0.2.16`/`18`、生产签名、APK 大小与 SHA-256。
- 手机竖屏、短屏、大字体、横屏、平板分栏和 TalkBack 的视觉与手势仍待实际使用验收；构建成功不等于运行体验已验收。

## 构建与产物记录

- 代码提交：`7120a2f`，分支 `codex/engine-pocket-production`。
- 工作流：`OpenCM · 生产构建` run `47530773130`，两个 job 均成功：签名生产 APK `145707240462`，API 文档生产构建 `145707240652`。
- APK artifact `15937765380`，artifact zip SHA-256 `db3a674fa99a808124a85b4b4e18698718cf1169f36f15b1d8082ead73b829c3`，完整下载 13,384,538 字节。
- APK：`currentmusic-engine-pocket.apk`，14,371,173 字节，SHA-256 `be92d47991ff7301f7beca7f9aa0fdc9c7a6ecf70e8e844d8386dd44563ce653`；`engine-android.json` 与 `SHA256SUMS.txt` 的版本、大小和哈希一致。
- 标识核对：包名 `com.rcst20.currentmusic.engine`，版本 `0.2.16` / `18`；`aapt` 读取的 `minSdk 26`、`targetSdk 36` 与构建配置一致。
- 生产签名：`apksigner` 证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与公开 assetlinks 指纹一致。
- 文档 artifact `15936574704`，2,460,725 字节，zip SHA-256 `c50e8ec98f784d91eebea9c3fc99a751f9c2058b47891e139575e78aee6957dd`。
- 在线更新源：`/app/engine-android.json` 已返回 `18` / `0.2.16`；`/app/engine-download/currentmusic-engine-pocket-18-0.2.16.apk` 与 `/cm/download/currentmusic-engine-pocket-18-0.2.16.apk` 均完整下载 HTTP 200，14,371,173 字节，SHA-256 一致。
- GitHub Release `470398751`，标签 `opencm-v0.2.16`，目标提交 `7120a2f`；附件 `currentmusic-engine-pocket-18-0.2.16.apk`（asset `837040345`）上传状态 `uploaded`，摘要与 APK 哈希一致；未标记为仓库 latest（latest 仍为 CurrentMusic v1.28.87）。
- 手机竖屏、短屏、大字体、横屏、平板分栏和 TalkBack 仍未运行验收；以上仅为 CI 构建、产物、在线更新源、Release 与静态元数据核对。
