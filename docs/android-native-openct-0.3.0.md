# OpenCM 0.3.0：OpenCT 原生影视模式

左上角 OpenCM 旁的三角菜单可切换 **OpenCM / OpenCT**，重启记住选择。
OpenCM 保留原有音乐界面；进入影视模式暂停音乐，返回音乐模式暂停视频。
两个模式共享 Current 账号登录、注册、找回密码、二次验证与通行密钥。

## 原生功能

- 首页：继续观看、电影周榜及搜索 / 发现 / 直播 / 点播源 / 历史入口。
- 搜索：完整点播源对象提交至 CurrentTV，NDJSON 逐源显示，同时处理只返回 done 的合流响应；
  按来源筛选、综合 / 画质排序、搜索记录、片源标注的画质与音质。缺失参数显示未知。
- 发现：6 个站内热榜、豆瓣电影 / 剧集 / 综艺及分类分页、Bangumi 周历、Current 用户搜索 / 排序 / 分页与公开观影主页。
- 详情：海报、简介、来源、选集、收藏、续播及按片名换源，换源尽可能保持集数。
- 播放：Media3 / HLS、原生播放控制、拖动、前后集、自动连播、倍速、双击左右 10 秒、长按 3 倍、全屏、画中画、独立媒体会话及通知。
  音视频参数读取实际视频尺寸和已选音轨，不用码率推断。代理失败只尝试有效 HTTPS 直链；HTTP 片源经 HTTPS 服务代理。
- 记录：每 5 秒保存进度，完成 95% 后再次进入跳下一集；最后一集完成则回到第一集。
- 直播：自建 M3U，频道分组 / 搜索、服务端最多 100 个频道测活、原生播放。站点没有默认直播源时明确显示添加入口。
- 来源：手动启停、4 路批量测速、连续失败 3 次隔离 10 分钟，测速成功恢复。
- 数据：收藏 / 进度 / 直播源 / 搜索历史 / 停用源按账号保存；JSON 文件和粘贴导入，兼容 CurrentTV 备份。
  导出不含登录凭据；数据删除有确认（单条记录删除除外）。
- 云同步：复用 CurrentTV 公共通行证客户端及 HTTPS 回调，原生展示服务端权限说明，用户同意后 PKCE 兑换服务会话。
  五类数据按时间戳与删除墓碑合并；离线数据保留，播放期间按 20 秒节流同步。可关闭公开观影主页。

界面由 Compose 独立实现，沿用 OpenCM 外观；没有复制 CurrentTV 前端代码或网页皮肤，
没有把 CurrentTV 网页嵌入 WebView。第三方内容仍属于各自权利人。

## 接口

使用固定 `https://tv.20110208.xyz/ct`，音乐账号令牌只在原有音乐账号客户端使用，
不会发送给影视搜索、片源或播放地址。影视服务会话只允许发送给同步、本人资料 / 隐私和退出接口，
禁用带凭据请求的 HTTP 重定向。影视会话使用 Android Keystore 独立加密保存，
本机收藏和观看数据按数字账号 ID 分区；异步结果不得跟随用户切换到另一账号。

| 功能 | CurrentTV 接口 |
| --- | --- |
| 点播源 | `GET /api/status` |
| 搜索 | `POST /api/search?stream=1` |
| 详情 | `GET /api/detail?id=&source=<完整 JSON>` |
| 豆瓣 / 热榜 / 番剧 | `GET /api/douban`、`/api/hot-list`、`/api/bangumi/calendar` |
| 测速 / 直播 | `POST /api/source/test`、`GET /api/live/playlist`、`POST /api/live/probe` |
| 视频 / 海报代理 | `GET /api/proxy?url=` |
| 云会话 | `POST /passport/login`、`/passport/logout` |
| 同步 | `GET /sync`、`POST /sync` |
| 用户与隐私 | `GET /users/square`、`/users/<sub>/profile`、`/users/me`；`POST /users/me/privacy` |

通行证使用原有音乐服务 `/cm/passport/authorize` 与 `/cm/passport/token`，
只申请 `openid profile`，不额外索取长期授权或保存通行证访问令牌。

## 验证与边界

- 版本 `0.3.0` / `versionCode 19`，延续生产包名、签名与独立更新源。
- GitHub Actions 增加 OpenCT 接口 / 同步契约测试，再执行签名生产构建。
  覆盖删除不复活、同时间戳删除优先、新收藏恢复、旧同步不覆盖新进度、列表版本、续播边界、
  M3U 分组 / 相对地址、逐源与合流搜索、凭据发送边界和禁止带凭据重定向。
- 实际服务的状态、榜单、公开用户、逐源搜索、详情、HLS 主 / 子列表及海报接口已连通。账号授权、实际视频解码、锁屏媒体控制、
  画中画、大字体和横竖屏需要设备验收，签名构建通过不代表以上体验全部通过。
- OpenCT 不复刻网页独有的玻璃透镜 / 三套皮肤；外观继续采用原生 OpenCM。

## 生产交付记录（2026-12-06）

- 生产源码：`a796c5318508df9bee18f2b561fa137bb484eba9`，标签 `opencm-v0.3.0`。
- [GitHub Actions 47619998916](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47619998916)：
  OpenCT 8 项契约回归、签名 APK 和 API 文档构建全部通过。
- APK：`com.rcst20.currentmusic.engine` / `0.3.0` / `19`，15,182,534 字节；签名与旧版本及域名关联一致。
- SHA-256：`7558518c00394344a755657073afc13b78d256ad94b7d94a9bf5e2b8bd461e01`。
- 独立在线更新源 `https://music.20110208.xyz/app/engine-android.json` 已更新。
  `/app/engine-download/` 与 `/cm/download/` 公网下载均为 HTTP 200，完整文件大小和 SHA-256 与 CI 产物一致；公网更新 JSON 同样一致。
- [GitHub Release / APK](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.0) 已发布，
  未覆盖主应用 latest（`v1.28.87`）。
- 开源边界检查与本批提交的 Gitleaks 扫描通过。运行验收边界保持上文说明。
