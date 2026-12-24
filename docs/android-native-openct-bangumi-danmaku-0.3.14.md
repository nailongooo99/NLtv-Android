# OpenCT 0.3.14：B 站弹幕匹配覆盖番剧

版本 `0.3.14` / versionCode `33`。0.3.13 的弹幕匹配只调用 B 站 UGC 视频搜索，番剧（PGC）无法出现在结果中；本版补齐番剧搜索、分集与弹幕取流。

## 改动

- CurrentMusic B 站适配服务新增：
  - `/bangumi/search`：使用 B 站番剧搜索（`media_bangumi`），返回 `seasonId`、标题、封面、类型与集数；也接受 `ss123`、`ep123`、`season_id=123` 或 `https://www.bilibili.com/bangumi/play/...` 链接作为精确引用。
  - `/bangumi/episodes`：按 `seasonId` 返回分集 `epId`、`cid`、序号与标题。
  - `/bangumi/danmaku`：按 `epId` 返回与 UGC 相同结构的规范化弹幕。
- CurrentMusic 后端新增匿名操作 `catalog.bangumi.search`、`catalog.bangumi.episodes`、`catalog.bangumi.danmaku`；分集与弹幕结果短期缓存，GPL SDK 仍只在独立适配服务中运行。
- App 搜索弹幕时并行请求 UGC 视频与番剧搜索，番剧结果排在前面；选择番剧后加载分集，选中分集后保存 `ep:<epId>` 匹配并加载弹幕。
- 匹配面板提示可粘贴番剧播放页、`ss`/`ep` ID；本机匹配格式扩展为 `BV:CID` 或 `ep:<epId>`，旧匹配保持兼容。

## 边界

- B 站番剧搜索索引并不保证覆盖所有已授权番剧；搜索不到时可用 `ss`/`ep` 链接或 ID 精确匹配。
- 不改变广告标记、CurrentTV 同步、播放服务或更新通道；不把 B 站 SDK/弹幕数据打进 APK 或 MIT 源码。
- 按本机 AGENTS.md，不运行测试、模拟器或本机 APK 构建；实际番剧搜索、分集选择与弹幕显示仍待设备反馈。

## 构建边界

发布核对提交、应用标签、版本、包名、签名、文件大小、SHA-256 和在线文件一致性。

## 生产交付记录（2026-12-08）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47870287505) 的 APK 任务 `146807608566` 与 API 文档任务 `146807609319` 均成功，
  对应源码提交 `6eefc8081d8b9623b30b9359e0f7346818945cba`；未运行测试或模拟器。
- 构建产物 artifact `16083790338`，ZIP 14,476,204 字节，SHA-256 `3c4e35e0b0d8cb90c4a104a9f789430b1e72f93b89ecbd70aa520fe5aac0b740`。
- APK 应用标签已核对为 `OpenCT`；包名 `com.rcst20.currentmusic.engine`，版本 `0.3.14` / `33`，
  大小 `16,019,918` 字节；签名与上一生产版本及域名关联证书一致。
- APK SHA-256：`c3737263f9579e2561c538fa2f24a965b262c5e4b5c5982713b46ce408b97aea`；
  签名证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`。
- 在线更新元数据已切换至 0.3.14；公开 `/app/engine-download/`、`/cm/download/` 均返回 200，
  APK 大小和 SHA-256 与 CI 产物一致。
- 标签 `opencm-v0.3.14` 指向上述构建提交；[OpenCT GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.14) 已上传 `OpenCT-v0.3.14.apk`。
  未设为仓库 latest，CurrentMusic 主应用 latest 仍为 `v1.28.87`。
- 后端核验：10 项 B 站后端测试通过；公开 PGC 接口对 `ss28747` 返回《凡人修仙传》、20 个分集与 52 条规范化弹幕；
  `ep97919` 等链接引用可解析到对应季。适配服务与 CurrentMusic 后端已重启部署。
