# Third-party notices

## Gatus (service status page)

- Project: https://github.com/TwiN/gatus
- License: **Apache-2.0**
- Version deployed: v5.38.0 (built from the upstream source tarball with
  `CGO_ENABLED=0 go build`; the repository's embedded frontend is used as-is)
- Installation location: `/opt/gatus/gatus` (binary only; no source copied into
  this repository)
- Configuration: `deploy/gatus/config.yaml` (declarative endpoint list)

## Exim (optional, separate installation)

- Project https://www.exim.org/. Debian's Exim package uses **GPL-2.0-or-later**
  with an OpenSSL linking exception. The package provides its license and
  third-party notices in `/usr/share/doc/exim4-daemon-light/copyright`.
- CurrentMusic connects to the separately installed service over SMTP. The
  repository includes the service configuration under `deploy/mail/`.

## LDDC (optional, separate installation)

- Project: https://github.com/chenmozhijin/LDDC
- Copyright: Copyright (C) 2024-2025 沉默の金 <cmzj@cmzj.org>
- License: **GPL-3.0-only**
- Version/commit used by `deploy/install-lddc.sh`: `84631e8cd011fcc3f71ca0ae017e2c9758958ffc` (v0.9.2)
- Installation location: `/opt/lddc/src` (separate git checkout; not part of this repository)
- Runtime: `/opt/lddc/venv` (separate virtualenv; dependencies listed in `deploy/lddc-requirements.txt`)

CurrentMusic does not copy or link LDDC source code. `tools/lddc_bridge.py`
starts a loopback-only HTTP service in the LDDC virtualenv; `backend/cm_lddc.py`
consumes its JSON over `127.0.0.1`. LDDC can be stopped or removed at any time and
the backend falls back to its own lyric timing.

If you redistribute a system image or bundle that includes LDDC, you must comply
with GPL-3.0-only for LDDC and provide the corresponding source. CurrentMusic's own source code is licensed under MIT;
that license does not replace LDDC's license.

The headless compatibility shim under `tools/lddc_headless/` contains no LDDC code;
it only provides a few empty `PySide6.QtCore` types so LDDC's non-GUI modules can
be imported without installing the Qt GUI stack.

## KuGouMusicApi (optional, separate installation)

- MakcRe/KuGouMusicApi (MIT), https://github.com/MakcRe/KuGouMusicApi.
  The CurrentMusic KuGou adapter calls a separately installed loopback service.
  That installation supplies its own license and dependencies.

## API documentation site

- Docusaurus 3.10.2 / Classic theme (MIT), https://github.com/facebook/docusaurus.
  Source in `api-docs/`, fixed npm dependencies, license in `api-docs/licenses/docusaurus-MIT.txt`.
- @easyops-cn/docusaurus-search-local 0.55.3 (MIT),
  https://github.com/easyops-cn/docusaurus-search-local, local search indexes only.
  License in `api-docs/licenses/search-local-MIT.txt`.

- Docsify 4.13.1 (MIT), https://github.com/docsifyjs/docsify. Local JS/CSS/search assets
  under `api-docs/vendor/`; license in `api-docs/licenses/docsify-MIT.txt`.
  The deployed CSS removes the Google Fonts import and uses system fonts.
- NetEaseCloudMusicApiEnhanced documentation excerpts and module parameter references
  (MIT), https://github.com/NeteaseCloudMusicApiEnhanced/api-enhanced.
  Source is the deployed upstream checkout; license in `api-docs/licenses/ncm-api-MIT.txt`.
  CurrentMusic gateway restrictions take precedence over original upstream examples.

## Web and client dependencies

- MDUI 2 (MIT), https://github.com/zdhxiong/mdui. License copy: `licenses/mdui-MIT.txt`.
- The expressive loading indicator uses the fixed blue/red/yellow/green palette of MDUI 1.0.2
  colorful spinners (MIT), https://github.com/zdhxiong/mdui/blob/v1.0.2/dist/css/mdui.css.
  MDUI 1 runtime code is not bundled; see the MDUI MIT notice above.
- Material Design Icons font (Apache-2.0), https://github.com/google/material-design-icons.
  Distributed through @material-design-icons/font; license copy: `licenses/material-icons-Apache-2.0.txt`.
- Aimo uses SVG paths adapted from Lucide (ISC), https://lucide.dev/license,
  including Feather-derived icons (MIT), https://github.com/feathericons/feather.
  The notices are retained in `web/src/aimo-icons.js` and the Web bundle.
- qrcode-generator (MIT), https://github.com/kazuhikoarase/qrcode-generator.
  The installed npm package includes its copyright/license notice in the QR implementation.
- esbuild (MIT), https://github.com/evanw/esbuild (build-time dependency).
- .NET / Windows App SDK / WinUI dependencies are restored from NuGet under their
  respective licenses; no Microsoft runtime source is relicensed by this repository.
- Windows diagnostic audio fixtures are synthetic 440 Hz sine waves generated
  with FFmpeg, not recordings of third-party songs.
- The Windows 2.0 prototype uses MyGo 0.8.3 (MIT), https://github.com/egoist/mygo,
  and Go 1.27.3 (BSD-3-Clause). The pinned Windows Go module dependencies are
  purego (Apache-2.0), go-text/typesetting (Unlicense OR BSD-3-Clause), and Go's x/image,
  x/net and x/text (BSD-3-Clause). Prototype bundles include their notices.
  The media bridge uses Windows SDK APIs and the Microsoft C++ runtime
  under the [Visual Studio license terms](https://visualstudio.microsoft.com/license-terms/).

## Backend dependencies and content

- The recipient supplied the WeChat Pay and Alipay collection images under
  `backend/assets/donation-rcst20-*` for the donation page. The payment provider
  artwork and marks remain subject to their respective rights.

- opencc-python-reimplemented 0.1.7 (Apache-2.0), https://github.com/yichen0831/opencc-python,
  uses OpenCC dictionaries (https://github.com/BYVoid/OpenCC) to normalize traditional/simplified
  Chinese matching keys. Displayed lyric text is preserved. Pinned in `deploy/requirements-search.txt`;
  license copy: `licenses/opencc-Apache-2.0.txt`; attribution: `licenses/opencc-NOTICE.txt`.

- py_webauthn (BSD-3-Clause), https://github.com/duo-labs/py_webauthn,
  pinned in `deploy/requirements-auth.txt`; transitive dependencies retain their own licenses.
- multipart 2.0.1 (MIT), https://github.com/defnull/multipart, provides the streaming
  parser for diagnostic uploads and is pinned in `deploy/requirements-auth.txt`.
- Pillow (HPND) and segno (BSD-3-Clause) are optional sharing-image dependencies. Feedback screenshots also use Pillow for re-encoding.
- NetEaseCloudMusicApiEnhanced / api-enhanced (MIT) is deployed separately;
  its backend source and account cookies are not bundled here. The license for
  documentation excerpts is retained in `api-docs/licenses/ncm-api-MIT.txt`.
- yakult-green-tea/qq-music-api v3.3.6 (MIT), https://github.com/yakult-green-tea/qq-music-api,
  is a separate loopback service. CurrentMusic ships its own HTTP gateway and
  route allowlist. See the upstream [license](https://github.com/yakult-green-tea/qq-music-api/blob/v3.3.6/LICENSE).
- @neteasecloudmusicapienhanced/unblockmusic-utils 0.4.4 (MIT),
  https://github.com/NeteaseCloudMusicApiEnhanced/UnblockNeteaseMusic-utils,
  and @unblockneteasemusic/server 0.28.0 (LGPL-3.0-only),
  https://github.com/UnblockNeteaseMusic/server, remain dependencies of that separate
  upstream deployment. The CurrentMusic matcher hooks contain independently written
  validation/adapter code; upstream dependency source and binaries are not distributed here.
- FFmpeg / ffprobe, https://ffmpeg.org/legal.html, runs as separate system
  processes to inspect matched audio, validate feedback recordings and encode profile banner videos. Its license depends on the system build: the
  validated Debian 5.1.9 build enables GPL components and reports GPL-2.0-or-later.
  No FFmpeg binary or source is bundled by this repository; redistribution of a
  system image must preserve the applicable FFmpeg and dependency licenses.
- The optional grey-track matching path also calls the public Vkeys service,
  https://doc.vkeys.cn/, for QQ song metadata and stream URLs. Its REST adapter is
  independently implemented; no service source, API keys or cookies are bundled.
  Service responses and third-party music remain outside this repository's MIT license.
- SoaringBird developed `soaringbird-music` as a discontinued third-party
  CurrentMusic Web client. The author contributed the adapted theme to this
  repository under its MIT license in
  [PR #3](https://github.com/CurrentMusic-Team/CurrentMusic/pull/3).
- CurrentMusic branding in `assets/brand/` was generated for this project;
  provenance is recorded in its README. Third-party decoration metadata does
  not grant rights to the images referenced by it. User uploads, avatars,
  music/audio, covers, and third-party service responses are not licensed by
  CurrentMusic's MIT license and are not included in the source snapshot.

- **TZFC/bilibili-api** (GPL-3.0) is a separate locally installed API service. Its code
  is obtained from the [upstream fork](https://github.com/TZFC/bilibili-api) and is not bundled with CurrentMusic.
- **dash.js 5.3.0** (BSD-3-Clause) is distributed with the Web player. See the
  [Dash Industry Forum license](web/vendor/dashjs-LICENSE.md).
- **OpenJOC-Browser 0.2.1** and its OpenJOC WebAssembly decoder (Apache-2.0)
  provide the experimental Web binaural renderer. The bundled SADIE II D1 /
  KU100 profile includes measurements copyrighted by the University of York
  Audio Lab and distributed under Apache-2.0. See the [upstream notices and
  attribution](web/vendor/openjoc-v0.2.1/THIRD_PARTY_NOTICES.txt).

## Android 播放器与构建工具

- [AndroidX Media3 1.11.1](https://github.com/androidx/media/tree/1.11.1) 以 Apache License 2.0 发布。Android APK 使用 Media3 解析 JOC 音轨并调用 Android 媒体系统。
- [Gradle Wrapper 8.14.6](https://github.com/gradle/gradle/tree/v8.14.6) 以 Apache License 2.0 发布。构建工具中的 Wrapper 启动脚本和 JAR 来自官方发行版。
- [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)

## 流声引擎掌上客户端 Android

- Gradle 9.3.1 Wrapper (Apache-2.0), https://github.com/gradle/gradle.
  The upstream wrapper scripts and JAR retain their embedded notices.
- AndroidX Compose, Lifecycle, Activity, Media3 and AndroidX Test
  (Apache-2.0), https://github.com/androidx/androidx.
- OkHttp and MockWebServer (Apache-2.0), https://github.com/square/okhttp.
- Coil 2.7.0 (Apache-2.0), https://github.com/coil-kt/coil.
- Haze 2.2.0 (`haze`, `haze-blur`, `haze-glass`, Apache-2.0), https://github.com/chrisbanes/haze.
  The license notice is included in the APK under `assets/licenses/haze-Apache-2.0.txt`.
- JUnit 4 (EPL-1.0) and JSON-java (public domain), test dependencies.

- Android vector icons adapted from Lucide 0.468.0 (ISC; Feather-derived icons MIT),
  https://github.com/lucide-icons/lucide/tree/f12b0de177fbc2a6795e99be065887e72b237123.
  The original notice is included in the APK under `assets/licenses/lucide.txt`.

## 掌上客户端账号与安全组件

- AndroidX Credentials / Credentials Play Services Auth 1.6.0，Apache-2.0：
  https://developer.android.com/jetpack/androidx/releases/credentials 。许可副本随 APK 放在
  `assets/licenses/androidx-credentials-LICENSE.txt`。系统凭据交互由 Android 及所选凭据提供程序完成。
- ZXing Core 3.5.4，Apache-2.0：https://github.com/zxing/zxing/tree/zxing-3.5.4 。
  仅在设备上生成验证器二维码；许可随包保留在 `assets/licenses/zxing-LICENSE.txt`。
- Credentials Play Services Auth 的 Google Play 服务传递组件适用 Google 的 Android Software
  Development Kit License，不由本项目 MIT 覆盖；随包 `assets/licenses/google-play-services-NOTICE.txt`
  保留来源和许可入口：https://developer.android.com/studio/terms 。

## OpenCT 逐字歌词

- [6xingyv/accompanist-lyrics-ui](https://github.com/6xingyv/accompanist-lyrics-ui/tree/e56363845d6a5e31245bdebd70938e90de2d3d6b)
  © 2025 6xingyv，[Apache-2.0](android-native/app/src/main/assets/licenses/accompanist-lyrics-ui-Apache-2.0.txt)。
  `KaraokeTimeline.kt` 和 `KaraokeText.kt` 移植了 `RowRenderState.kt` 的扫描游标、渐变边缘插值和
  `LyricsRowRenderer.kt` 的平移遮罩绘制。OpenCT 改用毫秒长整型时间戳，按原文排版拆分换行、双向文字和重叠时段。
- [szzsuke/Mimikyu](https://github.com/szzsuke/Mimikyu/blob/a9e7fb2fef94de5293903e8f73d04144cf4b0d1d/app/src/main/java/com/lin0721/linmusic/core/player/LyricsPlaybackClock.kt)
  © 2026 rinchao0721，[MIT](android-native/app/src/main/assets/licenses/mimikyu-MIT.txt)。
  `LyricsPlaybackClock.kt` 移植播放位置推算与指数校正逻辑，增加同帧复用、采样间的逐帧校正和推算上限。

## OpenCT 原生影视模式

- AndroidX Media3 HLS and UI 1.11.1 (Apache-2.0), https://github.com/androidx/media.
  The native player uses these modules in addition to the existing Media3 session and ExoPlayer components.
- OpenCT independently implements a Compose client for the CurrentTV HTTPS API. It does not bundle
  CurrentTV web code, ArtPlayer, hls.js or third-party video content. Content rights remain with their owners.
- Coil GIF 2.7.0 (Apache-2.0), https://github.com/coil-kt/coil. Used for Current account avatar decorations.
- AndroidX Media3 Compose UI 1.11.1 and Media3 Compose UI Material3 1.11.1 (Apache-2.0),
  https://github.com/androidx/media. OpenCT uses the official `Player` controls and content
  frame; no demo application source, images or media assets are copied.

## OpenCM 原生空间音频解码（0.8.0）

- [chyinan/OpenJOC](https://github.com/chyinan/OpenJOC)（Apache-2.0，锁定提交
  `eb8b5f5bd6f2701ba79cb5797ffd9f32c3c7f279`）提供 E-AC-3 JOC 软件解码与双耳虚拟化。
  随包分发的 SADIE II D1 / KU100 HRTF 测量数据版权归 University of York Audio Lab 所有，
  按 Apache-2.0 分发；生产构建按固定 SHA-256 校验后复制到 `assets/spatial/`。
- [1254qwer/avs3a-rust](https://github.com/1254qwer/avs3a-rust)（MIT，锁定提交
  `c3dee09e746ce35fef288ce185007f69f9aec14d`）提供 AV3A（Audio Vivid）解码。
  规范模型权重与查找表受 UHD World Association Code Sharing Policy 约束，**不随仓库或 APK 分发**，
  仅在运行时从服务器 `/cm/spatial/av3a/assets/{name}` 下载并按清单校验后使用。
- 其余 Rust 依赖（`jni`、`rustfft`、`wide` 等）保留各自许可，生产构建由
  `android-native/spatial/scripts/collect-licenses.py` 汇总到 `assets/native-licenses/`。
- 软件双耳渲染不代表 Dolby 认证，也不等同于设备原生全景声输出效果。

## 独立站外检索服务

- SearXNG 2026.12.6-410179429，GNU Affero General Public License v3，
  https://github.com/searxng/searxng ，许可 https://github.com/searxng/searxng/blob/master/LICENSE 。
  通过独立 rootless Podman 服务运行，仅供服务端检索公开 B 站目录；不复制其源码或打包进 APK。
  官方镜像固定为 `docker.io/searxng/searxng@sha256:649ac027b32c7175cd21f7dfb52d2aac208a4366d8fdb5df9861320b8c377581`。
- Podman，Apache-2.0，https://github.com/containers/podman ，仅为部署运行时，不打包进 APK。


## NLtv Android native UI (current)

- COUI-Kit 2.3.0 (coui-ui, coui-icons), compose-coui-ui contributors, Apache-2.0. https://github.com/suqi8/coui — license from the supplied 2.3.0 source archive: android-native/app/src/main/assets/licenses/coui-2.3.0-LICENSE.txt. The older native reference module is retained but not included in this build.
