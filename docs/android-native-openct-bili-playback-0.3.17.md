# OpenCT 0.3.17：B 站检索兜底与原生播放

版本 `0.3.17` / versionCode `36`，包名 `com.rcst20.currentmusic.engine`。

## 改动

- 原生目录并行查询番剧和影视，站外检索通过仅监听回环地址的独立 SearXNG；提取 ss/ep/md 后回查 B 站官方元数据，按整季去重，缓存正常结果，检索故障不当作正常无结果。
- 新增流声引擎 `playback.bangumi.qualities` 与 `playback.bangumi.resolve`，使用流声会话和播放权限鉴权，服务端 B 站 Cookie 留在受保护凭据中。
- 复用现有详情页、选集与播放器，分集使用稳定 epId，按需取回 DASH 票据。默认最高可播清晰度，手动档位沿当前番剧续用；切换保留集数、进度、倍速和暂停状态。
- 播放服务处理过期票据续取与自动档解码降级，支持后台与画中画；PGC 长片的音视频 Range 大小限额独立于原 UGC 限额。
- 地区、会员、试看、DRM 与编码限制明确返回原因；保留官方打开入口，不新增大陆节点或 DRM 解密。

## 验证边界

后端在临时数据库运行相关回归；Android 仅使用 GitHub CI 签名生产构建，不运行本机 Gradle 或模拟器。真机内播、换档、续播及画中画仍待设备反馈。

## 部署与接口核验（2026-12-09）

- 独立 SearXNG 已使用专用账户的 rootless Podman 上线，仅监听 `127.0.0.1:3303`；B 站适配器和 CurrentMusic 后端已重启并核对源文件一致。公网能力声明返回 `catalog`、`playback`、`bangumiPlayback` 均为 true。
- 公网关键词搜索实际返回：迷途之子 `ss73077`、超辉夜姬 `ss142945`、少女乐队的呐喊 `ss68627`。这些 ID 来自站外结果提取及官方元数据回查，不是片名硬编码。
- 后端临时数据库回归：PGC 播放 5 项、原有 B 站能力 10 项、站外目录模块 4 项全部通过。未使用生产数据库创建测试账号。
- 使用真实上游、临时数据库和临时账号核验《凡人修仙传》`ep733316`：自动选择 4K（quality 120），生成短期 DASH 清单；音频与视频均返回 HTTP 206、正确的 `Content-Range` 和 MP4 文件头。视频总大小为 1,440,764,733 字节，超过原 UGC 1 GiB 上限，PGC 独立限额有效。
- `ep1183102`、`ep2782159`、`ep1193810` 在当前美国出口均明确返回 HTTP 403 / `bilibili_region_restricted`；本次未改变服务器地区。
- 公网匿名播放请求返回 401，外接音乐服务公开声明的两项番剧播放能力均要求 `music.play`；服务端仍检查用户播放权限。
- 新版番剧接口文档取自 GitHub CI 文档产物，按章节部署并保留其他 84 个已上线 HTML 页面。公网正文和静态资源核对通过；CDN 注入的统计脚本不参与源 HTML 哈希比对。
- 本次提交范围的 Gitleaks 与公开源码检查均无凭据发现。Cookie、实际搜索 secret、数据库、运行目录与 APK 均未加入源码提交。

## 签名构建与发布

- [生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/48213564531)：签名 APK 与文档作业均成功，提交 `fbb1ef99ef72a3c1efefe91de2624ce17d488112`。
- 包名 `com.rcst20.currentmusic.engine`，版本 `0.3.17` / `36`；APK 16,052,682 字节。
- APK SHA-256：`f85ead5b8dd3f28dfbf9698b04bd62795bb75c21b4e05f788e14889e16c85545`。
- 签名证书 SHA-256：`32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与既有生产包一致。
- 文档产物 `16241207815`；已按章节部署并核对公网正文，其他已上线页面保留。
- 在线更新元数据已切换到 0.3.17；`/cm/download/` 和 `/app/engine-download/` 两条公开下载路径的完整文件大小与 SHA-256 均匹配 CI APK。
- [OpenCT v0.3.17 Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.17) 与 `opencm-v0.3.17` 标签已发布；GitHub APK 附件摘要匹配。仓库 latest 仍为主应用 `v1.28.87`。

真机内播、清晰度切换、续播、后台与画中画尚待设备反馈；签名生产构建和媒体 Range 核验不代表已完成设备端验收。
