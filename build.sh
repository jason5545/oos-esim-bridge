#!/bin/bash
# 編出 esim_bridge.apk（libxposed API 102 模組，作用域 com.android.phone）。
# 不用 Gradle：javac → d8 → aapt2 → zip 進 META-INF/xposed → zipalign → apksigner（debug key）。
# 用法：esim_bridge/build.sh [輸出資料夾，預設 esim_bridge/out]
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="${1:-$HERE/out}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/37.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
API_VER=102.0.0
API_DIR="$OUT/libxposed"
KEYSTORE="${KEYSTORE:-$HOME/.android/debug.keystore}"

mkdir -p "$OUT" "$API_DIR"

# libxposed API（compileOnly，不打包進 APK）
if [ ! -f "$API_DIR/classes.jar" ]; then
  curl -sSfL -o "$API_DIR/api.aar" \
    "https://repo1.maven.org/maven2/io/github/libxposed/api/$API_VER/api-$API_VER.aar"
  unzip -o -q "$API_DIR/api.aar" classes.jar -d "$API_DIR"
fi

BUILD="$OUT/build"
mkdir -p "$BUILD/classes" "$BUILD/dex"
find "$BUILD/classes" -name '*.class' -delete

javac --release 17 -nowarn -encoding UTF-8 \
  -cp "$PLATFORM:$API_DIR/classes.jar" \
  -d "$BUILD/classes" $(find "$HERE/src" -name '*.java')

"$BT/d8" --release --min-api 34 \
  --lib "$PLATFORM" --classpath "$API_DIR/classes.jar" \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class')

"$BT/aapt2" compile --dir "$HERE/res" -o "$BUILD/res.zip"
"$BT/aapt2" link -o "$BUILD/unsigned.apk" -I "$PLATFORM" \
  --manifest "$HERE/AndroidManifest.xml" "$BUILD/res.zip"

( cd "$BUILD/dex" && zip -q -X "$BUILD/unsigned.apk" classes.dex )
( cd "$HERE/meta" && zip -q -X -r "$BUILD/unsigned.apk" META-INF )

"$BT/zipalign" -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/esim_bridge.apk" "$BUILD/aligned.apk"
"$BT/apksigner" verify "$OUT/esim_bridge.apk"
echo "built: $OUT/esim_bridge.apk"
