# 原生 Android 与 Web 差异审计：2026-12-02

结论：**差距显著，当前是已有播放基础的原生客户端，尚未达到 Web 全功能对齐的收尾阶段。**
按用户“若相差甚远，则先撰写计划”的要求，本次交付差异记录、可追踪矩阵和重排计划，
没有为计划递增 App 版本或生产构建 APK。

## 核查基准与方法

| 对象 | 本次使用的证据 | 边界 |
| --- | --- | --- |
| 已发布原生端 | `ef3e4d0`；`0.2.6` / code 8；更新元数据与现有源码 | 代码核查不代表当前所有功能都能实际运行 |
| 公开 Web | main `01b0240411f5d280cb130f01428532bb605a06fa`，只读获取 | 67 个注册路由模式及其页面、播放器和辅助模块 |
| 当前 Web 工作区 | `web/src/main.js` 与相关页面、设置、曲库、账号和管理模块 | 69 个注册路由模式；包含既有未提交增补，不将其记为公开 main 已完成 |
| 原生代码 | `android-native/app/src/main/java/com/rcst20/currentmusic/engine/` | 检查实际页面、动作、数据模型、API 调用和媒体服务；不以菜单文案或音质枚举判断完成 |
| 开发/发布流程 | `.github/workflows/android-native.yml` 与已有签名构建 | 本次不执行测试、本地构建或新 APK 构建 |

路由不是功能数量：同一个设置页或管理页包含多个用户动作，部分功能位于播放器弹层和全局模块。
因此同时记录[69 条工作区路由的功能去向](android-native-web-routes.csv)和
[124 项功能矩阵](android-native-feature-matrix.csv)。公开 main 的 67 条均有映射；
工作区 `library` 路由的扩展单独映射原公开路由，额外的导入和 QQ 页面也分别登记。
路由覆盖仅说明规划没有遗漏入口，不表示对应原生功能已经实现。

`web/src/main.js` 快照指纹：

- 公开 main SHA-256：`0e3d935503e588ebfd1efb08fc8a24f6aa75afe15c85e8f475ed1d03bee9561d`。
- 工作区 SHA-256：`2f42ce4c9cba8169e6c42d525ddc7f3b39f0d65545159979b730c2f8884aaecb`。

工作区 QQ 页面、账号歌单导入及其他未提交模块是本次目标补充，不由这次文档任务发布、覆盖或合并。
未来实施时重新核对其 API、部署和远端变化，避免按过时路由或接口编写客户端。

## 状态定义和统计

- **代码已接入**：存在原生入口和相应实现。未取得实际使用记录时，运行验收仍为待补。
- **部分接入**：只能完成该任务的一部分，矩阵明确缺少的动作或状态。
- **未接入**：没有相应原生页面/动作/数据处理；共享后端具备接口不等于客户端支持。
- **受阻**：存在已确认的实现依赖缺口。本次是 AV3A 臻音解码，不以降档规避。

| 阶段 | 代码已接入 | 部分接入 | 未接入 | 受阻 | 合计 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1 | 26 | 2 | 1 | 1 | 30 |
| 2 | 9 | 6 | 24 | 0 | 39 |
| 3 | 1 | 0 | 14 | 0 | 15 |
| 4 | 1 | 1 | 25 | 0 | 27 |
| 5 | 4 | 4 | 5 | 0 | 13 |
| 总计 | 41 | 13 | 69 | 1 | 124 |

83 项尚未完整接入；41 项有代码也不能直接记为已验收。
矩阵含 18 个独立音质档位，其中 17 个有请求/选择实现，AV3A 显式禁用。
矩阵的“对齐性质”区分 Web 对齐、Android 等效、音质登记、用户追加要求与原生补充。
离线曲库和完整数据导出/重置未发现对应 Web 页面，按原生交付补充单列，不将其冒充 Web 缺口。
任务粒度不同，不计算“完成百分比”，也不依据一次 CI 成功声明全功能或全音质完成。

## 关键差异及具体证据

| 领域 | 原生实际实现 | 对比 Web 的缺口 | 源码证据 |
| --- | --- | --- | --- |
| 页面结构 | 首页、发现、歌单、我的；搜索/设备/设置/绑定子页与全屏播放 | 没有覆盖多数完整业务路由；文档阅读器仅承担开发文档 | `MainActivity.kt:MainTab/Subpage/EngineScreen`；`web/src/main.js:ROUTES` |
| 身份与安全 | 注册登录、登录挑战、找回密码、会话保存；`User` 只有名字 | 缺稳定 ID 和完整资料/授权模型；缺资料修改、已登录改密、2FA/密保管理、通行密钥、授权撤销等 | `EngineApi.kt:User/verify`、`MainActivity.kt:AccountPanel/AuthForm`；`web/src/pages/user.js`、`web/src/pages/settings.js` |
| 平台与发现 | 四平台搜索取流；NCM/酷狗部分推荐、热搜与联想 | QQ/B站首页发现当前返回空内容；分类/曲风/关注、完整详情、漫游/播客等未补齐 | `Browse.kt:home/discover/suggestions/detail`；`web/src/pages/artist.js`、`web/src/pages/podcast.js` |
| 歌单 | 来源切换、列表/详情、创建、收藏、加歌、提交链接导入 | 无完整 editable/shared/owner 模型、编辑/删除/移除/排序、共享只读页、跨端偏好、账号源导入和导入结果处理 | `Browse.kt:CloudPlaylist/createPlaylist/addTrack/importPlaylist`、`BrowseUi.kt:CloudPage/TrackActions`；`web/src/pages/library-playlist.js`、`web/src/pages/library-import.js` |
| 队列与系统媒体 | 队列保存在 ViewModel 内存，播放器每次 `setMediaItem` 一个媒体项；App 内顺序跳曲 | 无队列编辑、四模式和持久恢复；系统媒体会话缺完整队列动作；没有后台定时 | `EngineViewModel.kt:queue/move/enqueue`、`PlaybackService.kt:onCreate`；`web/src/player.js`、`web/src/sleep-timer.js` |
| 音质 | 取流档位、杜比能力探测、音轨检查与降级链路 | `quality("vivid")` 直接拒绝，取流发送 `supportsVivid=0`；没有兼容设备和 Atmos 输出证据 | `EngineViewModel.kt:quality/play/onTracksChanged`、`NowPlayingScreen.kt:qualityOpen`、`PlaybackService.kt:supportsJoc` |
| 歌词 | 行级 `start/text/translation`，当前行高亮与跳转 | 无逐字模型、语言/字体/偏移设置、歌词本/交换工具和 Android 悬浮歌词 | `Browse.kt:LyricLine/lyrics`、`BrowseUi.kt:LyricPage`；`web/src/player-ui.js`、`web/src/local-lyrics.js`、原 Android 壳 |
| 下载与媒体 | APK 更新下载；网络音频播放 | APK 下载不能算歌曲下载；缺离线索引、媒体任务、分享、投屏、MV/视频和视界输出支持 | `EngineUpdate.kt:download`、`PlaybackService.kt`；`web/src/share.js`、`web/src/cast.js`、`web/src/mv.js` |
| 社区和实时互动 | GET 帖子流，在列表已有正文上展开，显示互动计数 | 无按 ID 读取的完整详情、发帖/评论/点赞写入；无一起听、聊天、公共主页和等级 | `Browse.kt:community`、`BrowseUi.kt:CommunityPage`；`web/src/pages/post.js`、`web/src/room.js`、`web/src/chat.js` |
| 服务与管理 | 尚无相应原生入口或权限动作 | AI、反馈、捐赠、公告/状态订阅和 13 个管理分区未接入 | `MainActivity.kt:Subpage`、`EngineApi.kt:User`；`web/src/pages/admin.js`、`web/src/pages/admin-access.js` 等 |
| 设置与平台能力 | 三种主题、在线更新、文档和长按帮助；部分宽屏和字体适配 | 缺个性化完整设置、网络/音源策略、数据操作、登录后政策入口、深链与逐页适配 | `MainActivity.kt:SettingsPage`、`EngineUpdate.kt`、`ApiHelp.kt`、`DocumentationActivity.kt`；`web/src/pages/settings.js`、`web/src/pages/network.js` |

以上是源码层面对“存在或缺失”的结论；没有通过实际播放、账号写入或跨端同步实验来推定运行成功。
矩阵中基础音质、后台、登录和 API 阅读等已接入项仍分别保留运行验收栏。

## 五个容易误记为完成的项目

1. 在音质菜单列出 `vivid` 不等于可解码；当前实际被禁用，第一阶段“全音质”未达成。
2. 后台媒体服务存在不等于通知/锁屏已支持完整队列；现有 App 内跳曲逻辑与系统会话需统一。
3. 逐行译文不等于逐字歌词；歌曲列表不等于完整歌手/专辑/歌曲详情。
4. 展示点赞和评论数量不等于可以点赞、评论或发帖；正文弹窗不等于完整帖子详情路由。
5. 完整 API 文档可阅读、APK 可更新，属于提前实现的第五阶段能力；不能据此跳过业务缺口。

## 决定与下一步

- 采用[修订五阶段计划](android-native-five-phase-plan.md)，先实施 A1“播放闭环”，
  再补账户安全、曲库读写、发现/资产、媒体工具、互动和管理，最后完成设置与全局交付。
- A1 具体范围是服务持有队列、四种播放模式、队列编辑与恢复、媒体会话控制和后台定时；
  同时加入账号唯一 ID 基础，不以换一轮配色代替功能补齐。
- 无真机资源的现状保持不变；AV3A 可行性/许可和 Atmos 输出证据独立追踪，
  不自动发起测试或反复向用户索要设备。其他不依赖该资源的业务继续排期。
- 本次仅修改上述计划、矩阵、路由表和本审计，保留已发布 v0.2.6。
  下次进入 A1 功能实现时再递增版本并由 GitHub CI 生产构建。

## 证据路径约定

矩阵 `Web证据` 中省略前缀的 `.js` 文件相对仓库 `web/src/`；`pages/` 同样相对该目录。
`app/`、`docs/`、`api-docs/` 和 `.github/` 相对仓库根目录。
原生证据中的 Kotlin 文件相对
`android-native/app/src/main/java/com/rcst20/currentmusic/engine/`；
`app/src/main/AndroidManifest.xml` 与 `app/build.gradle.kts` 相对 `android-native/`。
冒号后的内容是查阅符号或说明，不保证以后代码编辑后行号不变。
工作区增补的证据文件可能尚未出现在公开 main；其状态由路由表和本节基准约束。

## 后续实施记录

本审计保留 v0.2.6 的原始快照与统计。A1 的 v0.2.7 实现见
[交付记录](android-native-a1-delivery.md)，当前状态以功能矩阵为准；原始审计数值不回填为运行验收结果。
