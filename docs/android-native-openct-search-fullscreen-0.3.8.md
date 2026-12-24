# OpenCM 0.3.8：OpenCT 搜索合并、资料标签与全屏修正

## 用户可见变化

- 点播源管理、搜索筛选、来源选择、历史 / 收藏与播放来源仅显示名称，不显示端点、域名或以地址充当名称。
  名称缺失时使用“未命名来源”；端点仍供后台请求使用，添加自有直播源时保留必要的地址输入。
- 画质标注从海报上移至片名下，合并卡的封面、画质与音频始终来自同一个代表片源。
  来源选择面板和影片详情展示片源标注；播放器片名附近展示实际解码分辨率与当前选中音轨的编码、采样率和声道。
  全屏时实际参数放在进度控件附近，随控件隐藏；不展示“未知”占位，不将编码名称当作音质等级。
- 豆瓣榜、豆瓣热榜的评分标为“豆瓣”；接口明确提供豆瓣分数字段时，在搜索卡、来源面板、详情标题附近和观看资料展示。
  只有普通 rating 的来源保留“评分”标识；零分、非数字、超出 10 分范围或缺失值不显示。
  不按同名猜配另一影片的豆瓣评分。质量与评分会随本机影片对象序列化保留；云端旧数据未带字段时不虚构。
- 搜索默认按网页端 `/opt/currenttv/web/src/search-results.js` 的规则合并：先按来源筛选，再以去除两端空白的完整片名分组，
  不合并不同季名 / 不同完整标题。组内选取画质排序最高的实际来源作为代表，卡片展示来源数量。
  多个条目点击后先选来源，再进入原有详情；支持关闭合并、切换来源筛选、综合 / 画质排序和流式增量结果。
  综合排序参考关键词相关度、片源画质、来源数量与音频标注完整度，不捏造 AAC / DTS 的音质高低。
- 全屏主动设置 `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`，支持正常及反向横屏；退出恢复普通页面方向，离开 Activity 恢复原始方向请求。
  保留已有 configChanges、MediaController、TextureView 和独立视频会话，旋转不另建播放队列。
  视频全屏铺满可用窗口，安全边距只作用于顶部与底部控件；标题遵循实际 controls visible 状态并自动收起，消除常驻遮挡。

## 接口核对来源

- [Android Activity.setRequestedOrientation](https://developer.android.com/reference/android/app/Activity#setRequestedOrientation(int))
- [Media3 Compose 控件定制](https://developer.android.com/media/media3/ui/compose-customization)
- 实际依赖 `media3-ui-compose-material3:1.11.1` 的官方 Maven source JAR，核对 TopControls / BottomControls 的 visible 和 modifier 参数。

Android 的大屏 / 多窗口及厂商策略可能忽略方向请求，本次采用系统支持的方向接口，不强行改变窗口大小。
没有修改后端接口、Web 或更新签名。

## 构建边界

版本 `0.3.8` / versionCode `27`。按本机 AGENTS.md 用户要求，不运行测试、不启动模拟器、不在本机构建 APK；
直接由 GitHub Actions 签名生产构建。发布核对提交、包名、版本、签名、大小、SHA-256 与下载文件一致性。
构建和文件一致性不代表已在真机验证旋转、全屏、播放或实际视觉效果。

## 生产交付记录（2026-12-06）

- [GitHub Actions 签名生产构建](https://github.com/CurrentMusic-Team/CurrentMusic/actions/runs/47667716438) 与文档生产构建均成功，
  对应源码提交 `b30a497cdbf6f5451d2a286b5bb72950bc127b2a`。未运行测试或模拟器。
- 包名 `com.rcst20.currentmusic.engine`，版本 `0.3.8` / `27`，
  大小 `15,887,470` 字节；签名与上一生产版本及域名关联证书一致。
- APK SHA-256：`6a83f56a77323d785644b4276baf0234783fc778eeafae598372724aa6e2999d`。
- 在线更新元数据已切换至 0.3.8；公开 `/app/engine-download/`、`/cm/download/` 的 APK 均返回 200，
  大小与 SHA-256 与 CI 产物一致。此为发布文件一致性核对，不代表真机交互、旋转或播放验证。
- 标签 `opencm-v0.3.8` 指向上述构建提交；[GitHub Release](https://github.com/CurrentMusic-Team/CurrentMusic/releases/tag/opencm-v0.3.8) 已上传签名 APK。
  未设为仓库 latest，CurrentMusic 主应用 latest 仍为 `v1.28.87`。
