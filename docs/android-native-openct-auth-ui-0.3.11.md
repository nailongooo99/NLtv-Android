# OpenCT 0.3.11：登录与注册界面优化

## 页面与排版

- 将登录表单从 MainActivity 拆为共享 AuthUi / AuthForm，OpenCT 和 OpenCM 音乐模式共用新的账号入口。
- 居中限宽 520dp，统一 20dp 页面边距、圆角分组、输入区与按钮间距；键盘打开或窗口较矮时使用紧凑间距，内容可滚动。
- 主入口只突出登录 / 注册，密码登录与验证码登录在表单内切换；找回密码通过明确的次级入口进入。
- 账号检查、提交、验证码发送、二次验证和服务端提示都有相应状态，消息放在提交按钮附近并保留无障碍播报。
- 已登录账号页保留原资料、账号安全、设备和平台入口及忙碌状态；只有登录 / 注册页重新排版。

## 输入与交互

- 统一圆角输入框，添加用户 / 邮箱 / 密码等图标，支持密码及验证内容显隐。
- 注册 / 重置密码显示原有长度要求；字段离开焦点后再提示长度错误，不更改后台校验及用户名 / 密码长度规则。
- 手机、邮箱、密码和验证码使用相应键盘，支持下一项、键盘提交；请求中禁用重复提交和模式切换。
- 验证码按钮紧邻验证码输入；可用宽度低于 280dp 或字体大于 1.2 倍时改为独立整行按钮，避免挤压输入。
  冷却读取原 retryAt，保留服务端 Retry-After / 60 秒重发逻辑；发送成功后聚焦验证码。
- 用户名 / 邮箱 / 手机文本可在表单切换时保留；密码随操作类型切换清空，验证码随操作类型 / 收件方式切换清空。
  输入仍仅在组合内存中，不写入文件、SharedPreferences、SavedInstanceState 或日志。
- 添加原生自动填充内容类型（Username / NewUsername、EmailAddress、PhoneNumber、Password / NewPassword），
  由系统和用户选择的凭据服务提供填充体验；不主动提交或保存未经验证的密码。
- 通行密钥在登录页作为独立替代方式；注册、重置、二次验证可返回登录。用户协议与隐私政策链接保留。

## 功能边界

密码登录、邮箱验证码登录、邮箱 / 短信注册、找回密码、验证器 / 恢复码 / 密保验证及通行密钥继续调用原 EngineViewModel / EngineRuntime。
没有更改后台接口、认证协议、账号数据、登录设备标识、OpenCT 默认模式、包名、生产签名或更新通道。
眼睛图标为本次独立绘制的矢量，不新增第三方依赖、字体或图片资源。

技术参考：[Android Compose 自动填充](https://developer.android.com/develop/ui/compose/text/autofill)、
[文本输入与键盘选项](https://developer.android.com/develop/ui/compose/text/user-input)。

## 构建边界

版本 `0.3.11` / versionCode `30`。按本机 AGENTS.md，不运行测试、模拟器或本机 APK 构建，直接使用 GitHub Actions 签名生产构建。
发布核对提交、应用标签、版本、包名、签名、文件大小、SHA-256 和在线文件一致性。
实际登录、注册、短信 / 邮件收取、系统自动填充和真机视觉未通过测试验证。

## 生产交付记录（2026-12-07）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47673787873) 的 APK 任务 `146158768547` 与 API 文档任务 `146158768282` 均成功，
  对应源码提交 `55072ea688b640bfba559ecbce98870ca9296bff`；未运行测试或模拟器。
- APK 应用标签已核对为 `OpenCT`；包名 `com.rcst20.currentmusic.engine`，版本 `0.3.11` / `30`，
  大小 `15,954,382` 字节；签名与上一生产版本及域名关联证书一致。
- APK SHA-256：`bfd7afefe981de705878d8eee57d0fe4f79723121ea224e748e48cf4f3bfe952`；
  签名证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`。
- 在线更新元数据已切换至 0.3.11；公开 `/app/engine-download/`、`/cm/download/` 均返回 200，
  APK 大小和 SHA-256 与 CI 产物一致。
- 标签 `opencm-v0.3.11` 指向上述构建提交；[OpenCT GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.11) 已上传 `OpenCT-v0.3.11.apk`。
  未设为仓库 latest，CurrentMusic 主应用 latest 仍为 `v1.28.87`。
