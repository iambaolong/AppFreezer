#!/usr/bin/env bash
# 打包脚本：修改源码后，记得同时递增 gradle.properties 里的 appVersionCode / appVersionName
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="$PWD/buildenv/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_USER_HOME="$PWD/buildenv/gradle-home"
export ANDROID_HOME="$PWD/buildenv/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

GRADLE="$PWD/buildenv/gradle-8.7/bin/gradle"
# 优先离线；缺少依赖时再联网补齐（缓存在 buildenv/gradle-home）
if ! "$GRADLE" --offline --no-daemon -q :app:assembleRelease >/dev/null 2>&1; then
  "$GRADLE" --no-daemon -q :app:assembleRelease
fi

VERSION_NAME=$(grep -E '^appVersionName=' gradle.properties | cut -d= -f2 | tr -d '[:space:]')
mkdir -p dist
OUT="dist/AppFreezer-${VERSION_NAME}.apk"
cp app/build/outputs/apk/release/app-release.apk "$OUT"

APKSIGNER="$PWD/buildenv/android-sdk/build-tools/34.0.0/apksigner"
AAPT2="$PWD/buildenv/android-sdk/build-tools/34.0.0/aapt2"
"$APKSIGNER" verify "$OUT" >/dev/null
"$AAPT2" dump badging "$OUT" | head -5

echo
echo "打包完成：$PWD/$OUT"
