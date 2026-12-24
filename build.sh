#!/usr/bin/env bash
# CurrentMusic APK 构建脚本（Gradle 打包 Android 与 Media3，使用本地签名密钥）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-/opt/android-sdk}"
BT="$SDK/build-tools/34.0.0"
WEB="$ROOT/web"
OUT="${1:-/tmp/cm-apk}"
case "$OUT" in
  /*) ;;
  *) OUT="$PWD/$OUT" ;;
esac
VERSION_FILE="$WEB/src/version.js"
DEFAULT_VER_NAME="$(sed -n "s/.*name: '\([^']*\)'.*/\1/p" "$VERSION_FILE")"
DEFAULT_VER_CODE="$(sed -n 's/.*code: \([0-9]*\).*/\1/p' "$VERSION_FILE")"
VER_NAME="${VER_NAME:-$DEFAULT_VER_NAME}"
VER_CODE="${VER_CODE:-$DEFAULT_VER_CODE}"
KS="$ROOT/keystore.jks"
APK_FINAL="$ROOT/dist/CurrentMusic-v${VER_NAME}.apk"

command -v java >/dev/null || { echo "缺少 JDK"; exit 1; }

# 发版时同步前端兜底版本号（浏览器/无 NativeApi 时用它比较更新）。
# 必须与 APK 的 versionName/versionCode 一致，否则网页端会把新版本判成旧版本。
if [ "$VER_NAME" != "1.0.0" ]; then
  sed -i "s/export const WEB_VERSION = .*/export const WEB_VERSION = { name: '$VER_NAME', code: $VER_CODE };/" "$WEB/src/version.js"
fi

echo "==> [1/6] 构建前端 (esbuild)"
(cd "$WEB" && node build.mjs >/dev/null)

echo "==> [2/6] 清理输出目录 $OUT"
rm -rf "$OUT" && mkdir -p "$OUT"

echo "==> [3–5/6] Gradle 构建 Android 与 Media3"
ANDROID_HOME="$SDK" "$ROOT/gradlew" -p "$ROOT" --no-daemon :app:assembleRelease \
  "-PcmBuildDir=$OUT/android" "-PcmVersionName=$VER_NAME" "-PcmVersionCode=$VER_CODE"
"$BT/zipalign" -f 4 "$OUT/android/outputs/apk/release/app-release-unsigned.apk" "$OUT/aligned.apk"

echo "==> [6/6] 签名"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass "${CM_KS_PASS:-currentmusic}" -keypass "${CM_KS_PASS:-currentmusic}" \
    -alias cm -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=CurrentMusic, OU=CurrentMusic, O=Rcst20, L=Internet, ST=Internet, C=CN"
  echo "已生成自签名 keystore: $KS"
fi
mkdir -p "$ROOT/dist"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:"${CM_KS_PASS:-currentmusic}" \
  --out "$APK_FINAL" "$OUT/aligned.apk"
"$BT/apksigner" verify "$APK_FINAL" && echo "签名校验通过"

echo "==> 同步网页版静态资源"
WEB_DIR="$ROOT/data/app"
mkdir -p "$WEB_DIR"
python3 "$ROOT/tools/deploy-web.py" --target "$WEB_DIR"
echo "    网页版已同步 → $WEB_DIR（$(du -sh "$WEB_DIR" | cut -f1)）"

echo "==> 完成: $APK_FINAL ($(du -h "$APK_FINAL" | cut -f1))"
"$BT/aapt" dump badging "$APK_FINAL" | head -6
