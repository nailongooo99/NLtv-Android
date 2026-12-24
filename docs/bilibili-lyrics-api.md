# 哔哩哔哩 LDDC 歌词匹配

`GET /cm/bilibili/lyrics?id=BVxxxxxxxxxx:123456`

公开读取，不需要 Bearer 或平台 cookie；歌词与音乐播放权限分别处理。
只能传本站 B 站歌曲标识，不接收媒体链接、任意服务地址或 LDDC 凭据。

## 查询参数

| 参数 | 含义 |
| --- | --- |
| `id` | 必填，视频 BV 号与分 P cid，以冒号连接 |
| `title` | 可选，人工修正的歌名，最多 200 字符 |
| `artist` | 可选，人工修正的歌手，最多 100 字符；不把上传者自动当作歌手 |

服务先读取 B 站条目的真实分 P、标题和时长；自动清理明确的音质/画质标签，
对常见“歌手 - 歌名”或“歌手《歌名》”标题提取匹配信息，保留现场、翻唱等版本字样。
不明确或匹配失败时由用户修正歌名/歌手。此操作只修正歌词查询，不改变当前播放源。

## 匹配与返回

通过已部署、独立安装的 LDDC 桥接服务查询，沿用其候选评分与元数据复核，
先请求真实逐字，再尝试逐行歌词。返回结构与[归一化歌词](lyrics-api.md)兼容，
包含 `lines`、`source`、`wordLevel`、`isYrc`；B 站路径的 `isYrc` 为 false。
`words` 保留真实结束时间，`wSynth` 的估算含义保持不变。

- `status: matched`：取得经复核的歌词；`query` 返回本次使用的 title、artist、durationMs。
- `status: unconfirmed`：未取得可确认的结果，可能是没匹配上或源暂不可用；`retryable: true`，
  返回明确 message，允许重试/修正，不能解读为此曲永久没有歌词。
- LDDC 未配置：HTTP 503 / `lyrics_provider_unavailable`。
- 匹配并发繁忙：HTTP 503 / `lyrics_busy`。
- ID/输入无效：HTTP 400；对应视频或分 P 不存在时保留目录服务的错误。

成功匹配按歌曲和修正参数缓存一小时；未确认结果不写负缓存。
所有响应 `Cache-Control: no-store`。同时最多处理两个匹配任务，每次桥接请求等待不超过六秒。
客户端应在切歌时取消旧请求，不能把上一首的迟到结果渲染到新曲目。

## 优先级边界

网易云原曲仍使用 `GET /cm/ncm/lyric?id=…`（`strategy=official-first`），严格采用
官方可用 YRC → 复核 LDDC → 网易云 LRC/估算轴。
`strategy=auto` 属于 Web 另一路择优策略，不用于 OpenCM 本次优先级。
B 站没有官方网易云歌曲 ID，不会用未经确认的同名歌曲时间轴冒充官方歌词；
LDDC 匹配仍需核对实际录音版本，客户端提供本机时间偏移。
