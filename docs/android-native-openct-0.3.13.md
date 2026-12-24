# OpenCT 0.3.13：评分修复、外观、模式切换、二倍速、弹幕与广告跳过

版本 `0.3.13` / versionCode `32`。本批同时修复评分回归，并补齐观看与播放器的六项体验。

## 1. 豆瓣评分修复

- `ctWithSubject()` 改为非破坏式合并：解析结果没有评分时保留原条目已有评分、来源与人数，不再用空值覆盖。
- 目录直连、详情刷新、来源合并统一走同一合并逻辑；刷新失败保留上一次已解析评分。
- 来源条目解析 `vod_douban_id` / `doubanId`，并在评分来源为豆瓣时补 `subjectSite=douban`，使收藏、历史、播放器 extras 保留豆瓣身份。
- `OpenCtApi.detail()` 放宽 `keepDouban`：原条目已有豆瓣评分时，不再要求 `subjectSite` 提前存在。
- 目录详情的来源结果行重新显示评分；搜索结果合并组在代表来源无评分时，借用组内其他来源的评分展示，不改变实际播放来源。
- 豆瓣 rexxar 资料缺少评分时继续尝试 `subject_abstract`；空评分不写入 24 小时缓存，空状态仍可点“刷新评分”。

## 2. OpenCT 外观设置

- 新增共享 `EngineAppearance`：主题（跟随系统/浅色/深色）、毛玻璃、封面雾化统一写入 `engine_style`，切换后立即生效。
- OpenCT 设置新增“主题”“毛玻璃效果”“封面雾化”；OpenCM 外观页同步补“封面雾化”。设置分组改用玻璃面板。
- `OpenCtPlayerActivity` 也提供玻璃/雾化 CompositionLocal，播放器内弹层遵守同一设置。

## 3. 模式选择器与切换动画

- 模式菜单顺序改为 OpenCT → OpenCM；持久化仍按模式名称，不受顺序影响。
- 模式切换使用淡入 + 轻微缩放过渡（约 180ms），系统关闭动画时直接切换。
- 动画期间忽略新的模式切换，避免快速往返导致状态键冲突；两模式原有可保存状态继续保留。

## 4. OpenCT 毛玻璃与封面雾化

- 详情页继续使用封面氛围层；播放器非全屏/PiP 时在内容底层绘制当前封面雾化，全屏保持纯黑。
- OpenCT 顶栏在选中详情时使用代理后的封面雾化；根页没有单一封面时保留玻璃渐变。
- 关闭毛玻璃或封面雾化后不再绘制装饰层；API 31+ 使用 Compose blur，旧版沿用低清低透明度回退。

## 5. 视频播放器长按 2x

- 使用 Media3 1.11 的 `PlaybackSpeedState.temporarilyOverrideSpeedWith(2f)`；松手、取消、切集或播放器销毁时恢复到原倍速。
- 长按仅作用于 OpenCT 视频，直播、PiP、错误状态不启用；短按仍切换控制栏，长按期间显示“2× 快进中”。
- 不写入持久倍速设置，不改变官方倍速按钮。

## 6. B 站弹幕

- CurrentMusic B 站适配服务新增 `/danmaku`，CurrentMusic 后端新增匿名 `catalog.danmaku` 操作，返回规范化弹幕并短期缓存；GPL SDK 仍只在独立适配服务中运行。
- App 通过现有匿名 B 站目录按影片标题搜索 BV/分 P，用户可手动选择视频与分 P，并设置 -60…+60 秒时间偏移；匹配只保存在本机账号下，不上传。
- 播放器 Canvas 浮层绘制滚动/顶部/底部弹幕，约 50ms 读取播放位置；限制同屏数量与文本长度，PiP 不绘制，读屏语义被清除。
- 全屏底栏和竖屏信息区提供“弹幕”入口；无匹配时打开匹配面板，有匹配时快速开关。

## 7. 广告标记与跳过

- 用户可在播放器中“记录广告起点 → 记录终点并保存”，按来源、影片、集数和区间 UUID 独立保存；支持查看、删除和自动跳过开关。
- 播放时每约 500ms 检查当前集标记，进入区间后 seek 到终点；本次播放每个标记只跳一次，直播禁用，切集重置。
- CurrentTV `/sync` 增加 `adMarks` map；服务端沿用逐键 LWW + 墓碑合并，无需数据库迁移。App 根据响应 `keys` 判断服务端是否支持，不支持时仅本机保存。
- 广告标记不进入公开观影资产；不会自动识别广告，只跳过用户手动标记的区间。

## 功能边界

- 不承诺 B 站 PGC/番剧 `ep_id`/`season_id` 匹配；当前服务是 UGC 视频分 P，标题匹配失败时由用户手动选择。
- 不把 B 站 GPL SDK、弹幕数据或其他第三方素材打包进 APK/MIT 源码。
- 未改变包名、生产签名、更新通道、播放服务、MediaSession 或 PiP 实现。
- 按本机 AGENTS.md，不运行测试、模拟器或本机 APK 构建；实际评分、外观、动画、手势、弹幕性能、广告跳过与跨设备同步仍待设备验收。

## 构建边界

发布核对提交、应用标签、版本、包名、签名、文件大小、SHA-256 和在线文件一致性。

## 生产交付记录（2026-12-08）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47866438255) 的 APK 任务 `146794151657` 与 API 文档任务 `146794152300` 均成功，
  对应源码提交 `53ce2c6eea26fa6c1c85a0cbb7039fb1fadbc6b4`；未运行测试或模拟器。
- 构建产物 artifact `16081880886`，ZIP 14,471,636 字节，SHA-256 `9ed3e284f9b3e179576c00674f5b6b17baefef747d3d7a3fdbecca3ab0e565bb`。
- APK 应用标签已核对为 `OpenCT`；包名 `com.rcst20.currentmusic.engine`，版本 `0.3.13` / `32`，
  大小 `16,003,534` 字节；签名与上一生产版本及域名关联证书一致。
- APK SHA-256：`f2048416db4d471d04b301f676072c3f95a28a646ea43373a8e333361619556b`；
  签名证书 SHA-256 摘要 `32426970565331ee1d2a10eba11cf38d225f19ce5f6a7e6f1159fdea1eb1aeb5`。
- 在线更新元数据已切换至 0.3.13；公开 `/app/engine-download/`、`/cm/download/` 均返回 200，
  APK 大小和 SHA-256 与 CI 产物一致。
- 标签 `opencm-v0.3.13` 指向上述构建提交；[OpenCT GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.13) 已上传 `OpenCT-v0.3.13.apk`。
  未设为仓库 latest，CurrentMusic 主应用 latest 仍为 `v1.28.87`。
- 后端核验：CurrentMusic `catalog.danmaku` 对真实 `BV:CID` 返回 33 条规范化弹幕；CurrentTV 41 项后端测试通过并已重启；
  `adMarks` 纳入同步键与墓碑合并，无需数据库迁移。
