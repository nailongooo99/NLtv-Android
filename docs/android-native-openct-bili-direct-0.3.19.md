# OpenCT 0.3.19：B 站本机账号直连播放

版本 `0.3.19` / versionCode `38`，包名 `com.rcst20.currentmusic.engine`。

## 改动

- **本机加密账号绑定**：新增 `OpenCtBiliAccount.kt`、`OpenCtBiliLoginActivity.kt` 与 `OpenCtBiliAccountUi.kt`，支持 B 站官方二维码扫码与内置 WebView 网页登录自动提取会话（独立非导出 Activity，启用 `FLAG_SECURE`，提取校验后立即清除 WebView Cookie）。凭据按 Current 账号 ID 隔离加密存储在 `SessionVault`（AndroidKeyStore AES-GCM），不上传流声服务端，不参与 CurrentTV 云同步与 JSON 备份。
- **仅播放取流本机直连**：新增 `OpenCtBiliDirect.kt`，绑定本机 B 站账号且开启「本机直连优先」后，由手机本地网络直连 `api.bilibili.com/pgc/player/web/playurl` 获取清晰度与音视频轨，并在内存中生成标准静态 DASH MPD。番剧搜索（含 SearXNG 兜底）、分集目录与弹幕继续使用流声引擎接口。
- **安全分轨传输与容错**：`CtBiliDataSource` 拦截 `openct-bili://`（`ByteArrayDataSource` 内存返回 MPD）与 `openct-bili-media://`（独立 `DefaultHttpDataSource`，仅携带 `Referer` 与桌面 UA，绝不向 CDN 发送 Cookie；严格校验 B 站媒体域名白名单，优先 UPOS 节点并支持备用地址容错）；`OpenCtPlaybackService` 在本机直连遇到 403/410 签名过期时自动节流续取并从当前进度续播。
- **通道可视化与引导**：设置页、番剧详情页、播放页清晰度弹窗及错误提示层均显示当前通道（「本机直连」或「流声引擎」）并提供快捷绑定/切换入口。

## 验证与边界

- 不修改流声后端与现有 B 站服务端接口，不新增第三方依赖，不绕过 DRM 或跨地区代理；手机本地网络仍遵循 B 站地区与账号权限规则，普通账号可播放免费番剧，大会员账号按自身权益解锁高清/大会员内容。
- 按本机工作区约定不运行单元测试、仪器测试、模拟器或本机 Gradle 编译，直接由 GitHub Actions 执行签名生产构建并核验产物；扫码/网页登录、国内网络直连播番、清晰度切换与过期续播仍待真机反馈。
