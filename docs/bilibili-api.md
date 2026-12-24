# 哔哩哔哩 API

从 B 站视频分 P 播放独立音轨或观看 MV。首页平台选择器选「哔哩哔哩」，可按关键词、BV 号或视频页链接搜索。视频详情可切换分 P。

## 接口

外接客户端使用 `POST /cm/music-service/v1/{operation}`，请求体为 `{"provider":"bilibili","input":{...}}`。Web 使用 `POST /cm/bilibili/v1/{operation}`，请求体直接传 `input`。`GET /cm/bilibili/capabilities` 返回实例的 `catalog`、`playback` 和独立的 `bangumiPlayback` 开关。搜索和详情可匿名使用，取流需要 CurrentMusic 登录会话及播放权限，外接客户端还需 `music.play`。

| 操作 | 输入与结果 |
| --- | --- |
| `catalog.search` | `query`、`kind`（`song`/`mv`）、`offset`、`limit`。关键词结果为各视频的首页分 P。BV 或链接可返回全部分 P。返回 `items`、`nextOffset` |
| `catalog.track` / `catalog.video` | `id` 为 `BV号:CID`。返回 `resource` 和 `parts`。`uploader` 是投稿人，时长用 `durationMs` |
| `catalog.danmaku` | `id` 为 `BV号:CID`，返回规范化弹幕 |
| `catalog.bangumi.search` | `query`、`page`。按标题搜索番剧，或传 `ss`/`ep` ID、番剧播放页；返回 `seasonId`、标题、封面、类型与 `epSize` |
| `catalog.bangumi.episodes` | `seasonId`。返回分集 `epId`、`cid`、序号与标题；短期缓存 |
| `catalog.bangumi.danmaku` | `epId`。返回规范化番剧弹幕；短期缓存 |
| `playback.bangumi.qualities` | `epId`。返回当前设备可播的 `levels`（`quality`、`label`、`width`、`height`、`codecs`）和 `defaultQuality`；需登录和播放权限 |
| `playback.bangumi.resolve` | `epId`、`quality`（`"auto"` 或清晰度整数）。返回短期 DASH `url`、`format`、`expiresIn`、实际 `quality`、`qualityLabel`、音视频编码与官方入口 |
| `playback.qualities` | 同一 `id`，返回可用的 `dolby`、`standard` 档位 |
| `playback.resolve` | `id`、`quality`（`auto`、`dolby`、`standard`）、`supportsDolby`。可选 `transport: "dash"` 获取纯音频 DASH 清单，默认 `"m4a"` 直链。返回 `url`、`format`、实际 `quality`、`codecs`、`bitrate`、`trackId`、`expiresIn` 和来源标题。自动档在客户端支持时优先使用 `30250` 全景声 |
| `playback.mv` | 传 `id`，或传 `linkedTrack` 对象，例如 `{"provider":"netease","id":"123"}`。可传 `supportsDolbyVision: false` 选择普通视频和 `supportsDolby: true` 选择适用的全景声音轨。响应含 `url`、`format: "dash"`、`dolbyVision`、`videoCodecs`、`audioCodec`、`expiresIn` 和原视频入口 |

媒体地址支持 `GET`、`HEAD`、单段 `Range`。音频票据和 DASH 清单在到期后需重新解析。杜比视界源使用视频清晰度 `126`。Web 按客户端解码能力在 B 站 MV 内回退到普通画质，保留同分 P 的音画对应关系。

## OpenCT 番剧目录、检索兜底与原生播放

OpenCT 的 `bilibili_pgc` 为独立番剧源，目录匿名调用 `catalog.bangumi.search` 与
`catalog.bangumi.episodes`，不发往 CurrentTV 的 MacCMS 搜索、详情或测速接口。
`catalog` 关闭时不显示来源；成人内容过滤开启时跳过 B 站目录并提示。

关键词原生搜索并行查询 B 站番剧、影视分类；无结果或失败时通过独立自托管 SearXNG 站外检索，
从 B 站页面提取 ss/ep/md，再回查官方元数据并核对标题、整季去重。支持完整播放页、作品页、
`ss123` / `ep123` / `md123`、`season_id=123` 和 `b23.tv` 分享链接。
结果缓存一小时，无结果缓存两分钟；上游或站外服务故障不伪装成正常空列表。
站外引擎只收到检索词，B 站登录 Cookie 不发送给搜索服务或 App。

`bangumiPlayback` 为独立内播能力标记。OpenCT 复用原有详情、选集与播放器，
通过流声登录会话请求 `playback.bangumi.*`；不使用 CurrentTV 云同步 token 取址。
服务端使用已配置的 B 站账号为具有流声播放权限的用户取源，客户端只取得短期媒体票据。
旧版 App 可继续使用目录和官方跳转。

两个播放操作均支持 `codecs`（`avc` / `hevc` / `av1` 数组，默认仅 AVC）、
`maxWidth`、`maxHeight`（默认 8192）、`supportsHdr`、`supportsDolbyVision` 设备能力。
清晰度按实际分辨率、帧率与码率排序，默认最高可播；具体档位必须来自该集的 `levels`。
示例：

```json
{"epId":733316,"quality":"auto","codecs":["avc","hevc"],"maxWidth":3840,"maxHeight":2160,"supportsHdr":false,"supportsDolbyVision":false}
```

票据和分轨支持 GET、HEAD、单段 Range；每个用户独立生成票据，到期后重新取址。
PGC 视频轨上限 32 GiB、音频轨 1 GiB，采用流式转发，不缓存完整影片。
App 换档保留播放位置、集数、倍速和暂停状态；播放服务支持过期续取及自动档解码降级。

当前服务器出口若被 B 站判定为地区受限，返回 `bilibili_region_restricted`；
账号权限、仅试看、DRM、编码和清晰度不可用分别返回
`bilibili_membership_required`、`bilibili_preview_only`、`bilibili_drm_unsupported`、
`bilibili_codec_unavailable`、`bilibili_quality_unavailable`。
不新增跨地区节点或 DRM 解密；不可内播时显示原因并提供官方 `ss` / `ep` 打开入口。
UGC 的原有 `playback.resolve` / `playback.mv` 仍使用 `BV:CID`，保持兼容。

## 歌曲关联

网易云和酷狗的自动播放在支持杜比时先尝试原平台杜比，再尝试关联的 B 站杜比，最后继续原平台已有回退。外接原平台的 `playback.resolve` 传 `quality: "auto"` 与 `supportsDolby: true` 参与自动选择。MV 由首页当前选择的平台或 API 的 `provider` 决定。

自动匹配检查标题和单个分 P 的时长，允许与原曲相差最多 **5.000 秒**。合格候选优先选同时有全景声和杜比视界的版本，其次是有全景声，再其次是有杜比视界。结果可能是 Remix、翻唱或 Live，客户端显示视频原标题。管理员可在「哔哩哔哩」中预览候选、指定某个分 P、禁用单首匹配、恢复自动匹配或关闭全站自动匹配。

## 接口清单

<!-- music-service-operations -->

## 服务方配置

在 `/opt/bilibili-api` 将 TZFC fork 固定安装到独立 Python 环境，另安装 `httpx==0.29.0`。本次验证固定到提交 `c58cfdc2d521ad35dcee522e0f8ed30c75d32a26`。保存 `tools/bilibili-api/server.py` 和同目录的 `catalog.py` 到 `/opt/bilibili-api/`，安装 `deploy/bilibili-api.service`。使用该环境的 Python 运行 `tools/configure-bilibili-cookie.py`，在终端扫码并确认。工具验证大会员后以 `0600` 保存会话。配置完成或会话轮换后重启 `bilibili-api`，以重新加载 systemd credential。适配服务只监听回环地址，公开 HTTP 访问由 CurrentMusic 提供。

CurrentMusic 环境中设置 `CM_BILIBILI_BASE=http://127.0.0.1:3202` 和 `CM_BILIBILI_PLAYBACK=1`。Nginx 通过 `/cm/bilibili/media/` 流式转发，禁用缓存和访问日志。Web 与 Android App 按需加载随前端打包的 dash.js，支持 MV 以及设备允许分段解码时的独立杜比音轨。当前 Android App 的解码能力由系统 WebView 提供。[dash.js 许可](/app/dashjs-LICENSE.txt)

### 独立站外搜索服务

部署模板在 `deploy/search/`，使用专用账户的 rootless Podman 和 systemd，只绑定
`127.0.0.1:3303`。先安装 Podman，为账户配置 subuid/subgid 并启用 lingering；
使用随机本机 secret 替换 settings 示例占位符，实际配置不提交。
拉取模板固定摘要的官方 SearXNG 镜像，替换 service 模板的 `@UID@` 后启用服务。
JSON 格式必须启用；搜索引擎出现限流时保留其他独立引擎并如实报告故障。
在 B 站适配服务的 systemd drop-in 配置
`Environment=CM_BILIBILI_SEARCH_BASE=http://127.0.0.1:3303`，然后重载并重启适配服务。
SearXNG 为独立 AGPL 服务，不打包进 APK；许可与固定镜像摘要见 THIRD_PARTY_NOTICES.md。
