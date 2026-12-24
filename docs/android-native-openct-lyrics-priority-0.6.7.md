# OpenCM 0.6.7 逐字歌词优先级链路完善

本版针对 OpenCT 音乐模式下逐字歌词频繁走估算（`wSynth`）的问题，结合流声引擎后端与文档站进行了全平台逐字链路升级与修复（`0.6.7` / `versionCode 49`）。

## 关键变更

1. **网易云策略与切回保护**
   - 默认对标 Web 自动择优 `LyricPriorityMode.AUTO_VERBATIM`：`GET /cm/ncm/lyric?strategy=auto`（QQ QRC → 官方 YRC → LDDC 逐字），5xx/网络异常自动保活回退 `official-first`，未命中真实逐字时跨源检索酷狗 KRC（元数据 + 正文复核），仍无命中再回退逐行/估算。
   - 在歌词设置中新增「逐字匹配优先级」切换，支持选择「官方 YRC 优先」（`strategy=official-first` → 补查 `strategy=auto` QQ QRC → 跨源酷狗 KRC → 逐行/估算）。

2. **五平台全链路逐字优先**
   - **QQ 音乐**：配合服务端 `/cm/qqmusic/lyric` 优先返回 QQ QRC/LDDC 真实逐字，未命中时在客户端按「网易云 `auto` → 酷狗 KRC」跨源补全并保留 QQ 官方译文。
   - **酷狗概念版**：后端 KRC 清洗与 `words` 真实词尾输出之外，若仅取得 `kugou:lrc`，客户端继续跨源补全网易云 `auto` 真实逐字。
   - **YouTube Music**：取得 `ytmusic:timed`/`plain` 后按歌名、歌手、时长与已有正文复核，跨源补全网易云 `auto` → 酷狗 KRC 真实逐字。
   - **哔哩哔哩**：在 `/cm/bilibili/lyrics`（后端 LDDC 已恢复 QM 检索）未取得真实逐字时，使用已清洗的歌名与歌手跨源补全酷狗 KRC → 网易云 `auto`。

3. **客户端解析与展示修复**
   - 合并同起始逐字 token（兼容酷狗 KRC），不再因 `b.start == a.start` 整行丢弃逐字。
   - 真实逐字曲目不再因制作名单行被误标为“含估算逐字”；统一各平台逐行兜底估算行为并受「启用估算逐字动画」开关控制。
   - `ensureDesktopLyricsLoaded()` 正确拆分手动匹配歌名/歌手并沿用当前逐字优先级设置。
