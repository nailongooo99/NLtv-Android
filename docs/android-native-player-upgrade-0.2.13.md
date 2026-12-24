# OpenCM 0.2.13 播放体验升级

本批对应用户的 8 项追加要求。第 6 项用户已明确答复“暂无 SDK 或授权，先完成其余功能”，继续登记为暂缓；其余 7 项接入原生代码。没有运行测试或真机验收。

| 要求 | 接入范围 |
| --- | --- |
| Pad 播放页 | 640dp 起左右分栏，左侧封面和全部播放控件，右侧常驻歌词；独立滚动、窄屏回退 |
| 背景模式 | 流动、封面毛玻璃、本机自选图片、纯色；模式/雾化/速度持久保存，暂停与系统禁用动画时停止流动 |
| 逐字歌词 | 官方可用 YRC → 复核 LDDC → 网易云 LRC/估算轴；真实 words 结束时间、翻译、罗马音、估算标识与本机偏移 |
| 心动模式 | 长按播放顺序按钮打开模式菜单；网易云本人我喜欢作为种子歌单，酷狗漫游；后台补队列、去重、节流及失败暂停 |
| 播放进度 | 完整与迷你播放器共享副歌资料，金色副歌区间/已播部分、缓冲条、拖动时间、播放副歌入口；旧曲请求/拖动回调隔离 |
| 通用臻音 | 用户确认暂缓；不加入没有明确分发授权的 AV3A 代码，不以改标签或降档声称支持 |
| 统一平台 | 只有首页可以修改平台，搜索/发现/曲库显示当前平台及首页入口，选择保存并共享；QQ/B站曲库使用聚合读写 |
| B 站歌词 | 新 `/cm/bilibili/lyrics` 使用真实分 P 元数据调用既有独立 LDDC；支持修正歌名/歌手，不把上传者充当歌手，失败允许重试 |

## 对照依据

- Web：`player-background.js`、`playback-progress.js`、`player.js:heartList`、`music-platform.js` 与 `player-ui.js`。
- X：只读查阅 `MusicRepository` 的歌词来源、`SongInsightsRepository` 的 id 校验/有界读取、`NeteaseSongActionsRepository` 的本人红心歌单解析。OpenCM 独立实现，未复制 X 的代码、二进制或素材，未修改 X 仓库。
- [歌曲副歌 API](https://music.20110208.xyz/api-docs/reference/guide-song-insights-api/#副歌段落)：毫秒区间，按真实时长裁剪、合并，切歌清空；请求失败不阻塞播放和拖动。
- [MOLAN-AV3A LICENSE](https://github.com/baiji6/MOLAN-AV3A/blob/main/LICENSE) 声明采用 UWA 代码共享政策，不是随项目可直接使用的通用开源许可证；[UWA 官方资源说明](https://theuwa.com/tech/faq_en.html)说明 Audio Vivid 参考代码须另行申请。用户当前没有可分发 SDK/授权，本批不引入。

## 数据优先级与异常边界

网易云请求显式设置 `strategy=official-first`，不使用 Web 的 QQ 优先 `strategy=auto`；该路径使用独立缓存，并在官方接口异常时继续尝试复核 LDDC。YRC 仅含元数据、无有效逐字轴时视为不可用，默认缓存升级 v18，避免继续命中残缺结果。LDDC 结果沿用服务端元数据/歌词正文复核；最终估算轴明确标识，不称为真实逐字。
客户端校验 token 拼接与行文本一致、时间递增、结束晚于起点；无法使用的逐字轴降为行级，网易云 LRC 可有界估算。歌词与副歌请求按曲目标识隔离；音源切为匹配/其他平台时不把原录音副歌套到替代音频。
客户端用播放器真实播放状态投影帧间时间，缓冲/暂停时停止推进；拖动结束校验同一播放 generation，不对切换后的歌曲提交旧位置。

心动模式属于后台推荐续播，不虚构 QQ/B站上游能力。网易云绑定和本人 specialType=5 上游歌单必须成立；同种子至少间隔 30 秒，连续三次失败停止请求，用户可重新开启。所有请求检查账号、种子和取消代次。暂停、切歌、清空、换号和服务销毁不会由迟到结果擅自恢复。现有队列上限 500 首仍适用。

B 站匹配只接受本站视频 ID 及有界修正元数据；不接收用户媒体 URL，也不下发 LDDC 凭据。正向结果缓存一小时，未确认结果不负缓存；并发最多两个匹配任务。未知/现场/翻唱版本仍需实际核对，提供本机歌词偏移。

## 生产交付规则

版本 0.2.13 / code 15，包名和签名延续旧版。APK、API 文档以及歌词服务模块语法编译均只在 GitHub CI 构建，不运行测试或 lint。
服务端定向部署只增加 B 站歌词模块/路由与 YRC 回退修正，保留主工作区原有改动；部署前在仓库外保存仅本机可读备份。
在线文档从 CI 产物增量发布相关章节及所需内容指纹资源，保留其他已部署章节和资源。新功能长按帮助与无障碍替代入口同步更新。
代码/签名/大小/哈希/完整下载记录与设备交互结果分开登记；Pad、动画、真实歌词匹配和上游续播仍待使用反馈。

## 生产交付记录

- 源码：`6e73553fe31d7b3fb3fd18eb2c100c6e57ed92c6`，包含独立 official-first 策略及内容指纹搜索索引；后续文档提交不改变 App 代码。
- [GitHub Actions 47519649106](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47519649106)：签名生产 APK、文档生产构建及 Python 服务模块编译全部成功；没有运行测试或 lint。
- 生产 APK artifact `15932413755`；包名 `com.rcst20.currentmusic.engine`、OpenCM、0.2.13 / code 15，签名证书与原版及域名关联一致。
- [下载 APK](https://music.20110208.xyz/app/engine-download/currentmusic-engine-pocket-15-0.2.13.apk)，后端路径 `/cm/download/currentmusic-engine-pocket-15-0.2.13.apk` 同步可用；两条链路完整 HTTP 200。
- 文件大小 14369969 字节，SHA-256 `acdef6888cdfdd0c7b70278a5b8cec55c31284a2f47b8271340ebdc74e99811e`，与 CI 元数据一致；在线更新源返回同一版本、大小和哈希。
- 文档 artifact `15932508056` 已增量上线 [B 站 LDDC 匹配](https://music.20110208.xyz/api-docs/reference/guide-bilibili-lyrics-api/) 与 [严格歌词优先路径](https://music.20110208.xyz/api-docs/reference/guide-lyrics-api/)。公网 HTML 保留 CI 正文，仅有 CDN 脚本注入；引用的内容指纹资源已核对，其他既有章节/索引未被覆盖。
- 后端仅定向部署本批路由/模块及 YRC/official-first 修正，运行服务和独立 LDDC 均 active；保留原工作区改动及仓库外私有备份。没有执行真实歌曲匹配或用户写入来冒充运行验收。
- 实际 Pad、动画、上游逐字匹配、后台续播与设备输出仍待使用反馈。用户明确暂缓 AV3A 通用解码；没有将第 6 项登记为支持。
