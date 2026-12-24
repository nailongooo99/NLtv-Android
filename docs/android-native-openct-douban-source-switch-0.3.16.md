# OpenCT 0.3.16：换源保留豆瓣评分

版本 `0.3.16` / versionCode `35`，生产包名 `com.rcst20.currentmusic.engine`。

## 问题与改动

换源入口此前只传片名和集数，已确认的豆瓣条目与评分只存在于详情页 Compose 状态；搜索返回另一个来源的原始条目后，这些资料丢失。播放器换源还会读取补全前的原始视频。

- 详情页及播放器共用换源入口，同时保存影片、豆瓣条目、评分、评分人数、年份和目标集数。搜索路由通过 `rememberSaveable` 保留换源资料，普通搜索及编辑输入会清除该上下文。
- 同名来源的展示和选择使用同一份已确认豆瓣资料，完整传递到新来源详情和播放器。保留精确标题及年份约束；不同已知年份或不同已知豆瓣条目不跨来源继承，有歧义的合并组不自动选定豆瓣条目。
- 按账号在本机保存最多 100 条来源到豆瓣的资料关联；评分补全成功后更新已有收藏与观看记录的资料字段，保留分集与进度。已有云同步格式保持兼容。
- 详情 API 保留确认的豆瓣评分，普通来源评分和空评分不覆盖它；新详情明确给出不同年份时不沿用旧版本评分。
- 播放器换源和恢复媒体项使用补全后的资料，后续进度写入会恢复本机豆瓣关联。

## 构建与验收边界

按本工作区规范不运行单元测试、仪器测试、模拟器或本机 Gradle。使用 GitHub Actions 签名生产构建，核对源码提交、包名、版本、签名、大小与 SHA-256 后发布。
实际设备上的详情页换源、播放器换源、收藏重进和网络不可用时保留评分，仍待设备反馈。


## 生产交付记录（2026-12-08）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/48084961363) 的 APK 与文档任务均成功，构建提交 `c0b619319279644312004847610a1871c3ae7ecb`。
- 产物 artifact `16178328203`，ZIP 大小 `14,512,823` 字节；SHA-256 `fa43dd3b69e5d80494fdf07db04176ce979e5c81d33c6d44d30d158b39386c19`。
- APK 标签 `OpenCT`，包名 `com.rcst20.currentmusic.engine`，版本 `0.3.16` / `35`，大小 `16,052,686` 字节。
- APK SHA-256：`3f2d28af63dafa1ea7286a7fbca57cbb2ba41cc6083628c6dc64abdcecc0e25d`；签名证书 SHA-256：`32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`。`aapt`、`apksigner` 核对通过，签名与既有生产包及域名关联证书一致。
- 在线更新源已切换到 0.3.16，含自动生成的换源修复简介，JSON `748` 字节，低于 16 KB。
- [主下载地址](https://music.20110208.xyz/cm/download/currentmusic-engine-pocket-35-0.3.16.apk) 与[静态下载地址](https://music.20110208.xyz/app/engine-download/currentmusic-engine-pocket-35-0.3.16.apk) 完整下载核对通过，大小、SHA-256 与 CI 产物一致。
- [GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.16) 已上传 `OpenCT-v0.3.16.apk`，附件 digest 为 `sha256:3f2d28af63dafa1ea7286a7fbca57cbb2ba41cc6083628c6dc64abdcecc0e25d`。标签 `opencm-v0.3.16` 指向构建提交，主应用 latest 保持 `v1.28.87`。
- 凭据扫描与 Android 源码 Gitleaks 扫描通过。本次没有服务端 API 变动；按工作区约定未运行测试、模拟器或本机 Gradle。真机交互仍待设备反馈。
