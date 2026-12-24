# OpenCM 0.3.7：OpenCT 影院式浏览与观看排版

基于 0.3.6，围绕用户提供的发现、详情、播放页截图优化沉浸感、信息层级与阅读舒适度。
保持当前玻璃顶栏 / 模式切换 / 导航布局，保留官方 Media3 Material3 Compose 控制器、TextureView、
独立媒体会话、播放进度、收藏和云同步路径。

## GitHub 参考调研

查阅以下仓库 README 及其维护者提供的截图，仅参考视觉结构：

- [Kazumi](https://github.com/Predidit/Kazumi)：[三栏海报目录](https://github.com/Predidit/Kazumi/blob/main/static/screenshot/img_1.png)、
  [封面与资料页](https://github.com/Predidit/Kazumi/blob/main/static/screenshot/img_3.png)。采用海报 / 名称分离、
  紧凑目录、柔和封面氛围及清晰的继续观看入口。
- [Animeko](https://github.com/open-ani/animeko)：[条目详情](https://github.com/open-ani/animeko/blob/main/.readme/images/features/subject-details.png)、
  [观看页](https://github.com/open-ani/animeko/blob/main/.readme/images/features/episode.png)。采用来源分组、
  当前剧集状态、直接选集与简介分区。

没有复制其源码、解析规则、图标、字体或美术素材；截图仅在本机用于参考，不进入仓库、APK 或 Release。
本次 Compose 组件独立实现，不新增依赖。

## 页面调整

- **发现**：普通手机三栏海报，大字体 / 窄窗口两栏，宽屏四至五栏；片名移到海报下方，
  统一两行标题与评分 / 分类的基线。榜单提供真实顺序编号，收起无意义的“未知”画质角标；
  榜单选择改为完整名称菜单，保留豆瓣、放送周历和用户入口及分页 / 重试。
- **详情**：柔和封面背景与独立前景海报，标题 / 年份 / 类型 / 地区分层排版；背景不延伸到顶栏，
  保持浅深色文字对比。播放、追剧、换源固定在底部，列表根据实际操作栏高度预留空间。
  剧集使用高对比选中状态和统一高度的数字格；多集内容展示当前所在分组并可打开全部选集。
  简介以 15sp / 26sp 行高折叠阅读，长标题和大字体可增长布局。
- **播放**：延续视频贴边与原生控制器。视频下方以片名、当前集数、来源卡、剧集横栏、简介和播放信息分组；
  选中当前集不会重新从头播放。来源卡直接切换来源，全部选集继续使用原有面板。
  编码从实际音轨读取后显示 AAC / 双声道等友好名称，缺失参数不制造“未知”装饰标签。
- **配色与间距**：OpenCT 使用中性影院底色，封面承担色彩；统一 20dp 页面边距、清晰段落间距和较轻的筛选控件。
  音乐模式的配色与布局不随此改动；关闭玻璃效果时不绘制详情装饰背景。

## 构建边界

版本 `0.3.7` / versionCode `26`，延续包名、生产签名和更新源。
按本机 AGENTS.md 用户要求不运行测试、不启动模拟器、不在本机构建 APK；直接由 GitHub Actions 签名生产构建。
发布仍核对 CI 提交、包名、版本、签名、大小、SHA-256 和下载文件一致性；实际视觉、交互及大字体效果待设备反馈。

## 生产交付记录（2026-12-06）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47665761904) 与文档生产构建均成功，
  对应源码提交 `1c18f18196fb4a2ac0c5d251c964ac32cfb05f6f`。未运行测试或模拟器。
- 包名 `com.rcst20.currentmusic.engine`，版本 `0.3.7` / `26`，
  文件大小 `15,871,086` 字节；签名与上一生产版本及域名关联证书一致。
- APK SHA-256：`a68e1f0020053ace61fa694ea11a3903e7409346973a0f6c6a23a290e962d1ad`。
- 在线更新元数据已切换至 0.3.7；公开 `/app/engine-download/`、`/cm/download/` 的 APK 均返回 200，
  文件大小和 SHA-256 与 CI 产物一致。此核对仅验证发布文件一致性，不代表真机视觉或播放验证。
- 标签 `opencm-v0.3.7` 指向上述构建提交；[GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.7) 已上传签名 APK。
  未设为仓库 latest，CurrentMusic 主应用 latest 仍为 `v1.28.87`。
