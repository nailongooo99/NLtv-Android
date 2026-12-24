# OpenCT 0.3.15：番剧目录、搜索体验与更新简介

版本 `0.3.15` / versionCode `34`，生产包名 `com.rcst20.currentmusic.engine`。

## 改动

- 新增独立 `bilibili_pgc` 目录源，使用共享匿名 B 站客户端读取能力开关、搜索番剧和加载分集；不参与 MacCMS 请求或连续失败隔离。
- 番剧卡片、来源选择、收藏和恢复状态统一进入原生番剧详情页，分集与整季打开 B 站官方页面；画质、音质保持未知，不解析或代理 PGC 付费/DRM 流。
- 来源响应记录 `firstMs`、`doneMs`、成功状态及结果数；支持持久化综合、画质、延时排序，流式卡片顺序稳定，结束后按所选规则排序。
- 清空输入或空提交取消在途搜索、复位结果和错误。最近搜索支持单条删除和确认清空；豆瓣周榜前十和 250ms 防抖本地候选可一键搜索。
- CI 从实际 APK 版本匹配 README 版本要点，生成最多 1200 字符纯文本更新简介并写入 `changelog`，客户端显示滚动更新内容；旧元数据兼容且继续限制 16 KB。
- B 站共享操作表补齐视频弹幕与番剧搜索、分集、弹幕，使服务目录及文档操作表一致。

## 验证与边界

不运行本机 Gradle、模拟器。生产 APK 使用 GitHub Actions 签名构建；检查包名、版本、签名、大小、SHA-256 和下载一致性。
按本次需求对更新简介脚本和接口样本进行核对。真实设备上的搜索、延时排序、清空、番剧详情、官方跳转与更新弹窗仍待反馈。
B 站失败仅影响该来源；成人过滤不覆盖 B 站目录，开启时跳过该来源。热榜失败静默省略。


## 生产交付记录（2026-12-08）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47893570594) 的 APK 与 API 文档任务均成功，源码提交 `686f5896d3efb997bc6ce41750dbc1dc93f9b2a9`；未运行本机 Gradle 或模拟器。
- 产物 artifact `16093396097`，ZIP 大小 `14,509,256` 字节，SHA-256 `b0fddd6db30afc574e65186ee6507f3b2336e4d68503b5c44fd8f3138ca20422`。
- APK 标签 `OpenCT`，包名 `com.rcst20.currentmusic.engine`，版本 `0.3.15` / `34`，大小 `16,052,686` 字节；本机 `aapt` 与 `apksigner` 已核对包信息和签名。
- APK SHA-256：`6be934962de2c63378f9378a7171706c42f3d417728dcdde52d101818031e7c6`；签名证书 SHA-256：`32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`，与既有生产签名和域名关联证书一致。
- 更新源已切换，包含 `215` 字符纯文本 `changelog`；完整 JSON `888` 字节，低于 16 KB。
- [主下载地址](https://music.20110208.xyz/cm/download/currentmusic-engine-pocket-34-0.3.15.apk) 与[静态下载地址](https://music.20110208.xyz/app/engine-download/currentmusic-engine-pocket-34-0.3.15.apk) 均返回 200，完整下载大小、SHA-256 与 CI 产物一致。
- 标签 `opencm-v0.3.15` 指向构建提交；[GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.15) 已上传 `OpenCT-v0.3.15.apk`，附件 digest 为 `sha256:6be934962de2c63378f9378a7171706c42f3d417728dcdde52d101818031e7c6`。未设为 latest，主应用 latest 仍为 `v1.28.87`。
- 发布前凭据扫描和 Android 源码 Gitleaks 扫描通过。更新简介样本核对覆盖 README 版本匹配、交付文档回退、纯文本清理、长度限制、旧 JSON 无字段和非法简介拒绝。
- 后端仅补齐既有 B 站操作的共享登记表；临时数据库运行 `tools/run-tests.sh -p test_bilibili.py`，10 项通过。服务已重启，公开番剧搜索、分集、弹幕接口均返回 200。
- 文档站已在 CurrentMusic 主工作区完成构建和发布，84 页 / 13,457 条链接引用核对通过。与原线上 HTML 逐页对比，仅 B 站专题正文变化；未混入其它页面 WIP。公网 [B 站文档](https://music.20110208.xyz/api-docs/reference/guide-bilibili-api/) 返回 200，包含 `catalog.bangumi.search`、`catalog.bangumi.episodes`、`catalog.bangumi.danmaku` 与官方打开边界。

搜索测速、清空/候选、收藏后重进、番剧页面跳转和更新弹窗的真机交互仍待设备反馈，不能将生产构建或接口核对记作设备测试通过。
