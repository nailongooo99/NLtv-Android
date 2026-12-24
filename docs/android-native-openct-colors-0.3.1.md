# OpenCM 0.3.1：OpenCT 字体颜色修正

用户报告 0.3.0 字体颜色异常。OpenCT 使用透明 Scaffold，而未传入 contentColor；
透明色不对应主题色槽，会沿用上层 LocalContentColor。顶层 MaterialTheme 本身不设定页面的前景色，
因此深色页面的普通标题、正文和玻璃面板文字可能继承默认黑色。
播放器以 Column 绘制背景，同样未建立主题前景色；浅色主题的按钮放在黑底视频上也会出现对比度不足。

## 修复

- OpenCtScaffold 显式使用 onSurface，统一正文、顶栏与玻璃面板的前景色。
- OpenCtPlayerSurface 以背景 / 前景成对提供播放器配色；嵌入模式遵循主题，全屏 / 画中画使用黑底白字与深色按钮配色。
- 视频错误提示始终使用深色控件配色，保证浅色主题下重试、换源可读。
- OpenCT 和播放器同步设置系统栏图标的深浅外观。
- 版本 0.3.1 / versionCode 20，包名、签名及更新通道延续旧版。

## 构建与发布边界

按用户于 2026-12-06 的明确要求，本工作区不运行测试，直接进行 GitHub Actions 签名生产构建。
生产工作流已移除原有 OpenCT 契约测试步骤；本次不执行或保留新增的模拟器颜色测试作业。
产物仍核对 CI 提交、包名、版本、签名、大小与 SHA-256，再更新独立在线更新源和 Release。
界面实际显示效果尚待用户设备反馈，不能将签名构建或产物核验表述为功能测试通过。

## 生产交付记录（2026-12-06）

- 生产源码 `93b70aef4e6746ddccf627f63282f5abaf333c77`，标签 `opencm-v0.3.1`。
- [GitHub Actions 47621487844](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47621487844)
  直接执行 `:app:assembleRelease`，签名 APK 与文档生产构建成功，无测试作业或测试步骤。
- 先前带测试的作业已按用户要求取消；新增的颜色测试代码及作业已移除。
- APK 包名 `com.rcst20.currentmusic.engine`，版本 `0.3.1`（20），15,182,530 字节，签名与旧版及域名关联一致。
- SHA-256：`600a949df94628c05956cbf08dfebdcf9a5b6466d58ed51bd4f6b36d791cda05`。
- 独立在线更新源已更新；公网 `/app/engine-download/`、`/cm/download/` 均返回 HTTP 200，
  文件大小及 SHA-256 与 CI 产物一致，更新 JSON 也一致。上述为发布文件核对，不是功能测试。
- [Release / APK](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.1) 已发布，
  保持主应用 latest 为 `v1.28.87`。
