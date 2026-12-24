# OpenCM 0.3.6：OpenCT 壳层与详情页部分回退

版本 `0.3.6` / `versionCode 25`。0.3.5 的整页视觉重构范围过大；按用户反馈只回退壳层与详情页的视觉，保留发现页、播放页、首页/搜索/收藏的新视觉和播放页交互修复。

## 回退内容

- 壳层：恢复 0.3.4 的玻璃顶栏、ModePicker/搜索/设置布局、全宽底部导航和内容宽度；去掉 0.3.5 的 56dp 窄顶栏、子页标题、1100dp 内容限制和 640dp 底栏上限。
- 详情页：恢复 0.3.4 的封面+信息行、全宽播放按钮、收藏/换源 FilterChip、FlowRow 剧集和完整简介；去掉 0.3.5 的封面 backdrop、重叠标题层、52dp 主 CTA、剧集网格/全部选集面板和折叠简介。

## 保留内容

- 发现页：Material3 顶层 Tab、单行筛选、海报网格、骨架加载和海报叠字。
- 播放页：新的信息区外观、标题/收藏、元数据、选集/换源、可展开简介；保留 3.5 秒自动收起、加载遮罩、移除失效手势提示和重复控制去重。
- 首页/搜索/收藏：新海报卡、继续观看/热门电影横向 rail 与空态样式。

## 边界

- 只回退视觉，不改变播放服务、MediaSession、PiP、媒体项 extras、队列/进度/收藏存储或导航语义。
- 不新增依赖，不复制 GPL 代码/图片/字体/截图。
- 不运行测试、模拟器、真机或本机生产构建；实际布局、点击、字幕、横竖屏和大字体仍待设备反馈。

## 构建与产物记录

- 代码提交：`c87f409426272db726874a3085fbeee63c65027b`（`Partially revert OpenCT shell and detail to 0.3.4`），标签 `opencm-v0.3.6`。
- 工作流/run：[OpenCM · 生产构建 #47634649712](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47634649712)。签名 APK job `146034865833`，API 文档 job `146034866090`，均成功。
- 构建产物：artifact `15980464855`，ZIP 14,321,383 字节，SHA-256 `694cb70eba58b023b1353d43b747858f701ea21c3735facb3293b3583343721d`。
- APK：`currentmusic-engine-pocket.apk`，15,854,706 字节，SHA-256 `3ca3c6294f8214d8fe8db93cda04c40db54e0ee13b4978853437657904fe2c01`；包名 `com.rcst20.currentmusic.engine`，版本 `0.3.6` / `25`。
- 签名：证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与公开 assetlinks 指纹一致。
- 在线更新源：`/app/engine-android.json` 已切换为 0.3.6 / 25；`/app/engine-download/currentmusic-engine-pocket-25-0.3.6.apk` 与 `/cm/download/currentmusic-engine-pocket-25-0.3.6.apk` 下载完整，哈希与上述 APK 一致。
- GitHub Release：[opencm-v0.3.6](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.6)，release id `471068137`，附件 `OpenCM-v0.3.6.apk`（id `840360268`）digest 为 `sha256:3ca3c629…fe2c01`；`make_latest` 关闭，仓库 latest 仍为 `v1.28.87`。
