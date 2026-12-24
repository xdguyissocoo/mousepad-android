#!/bin/bash
# Build ChessBot.apk without Gradle: aapt2 + javac + d8 + apksigner.
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${ANDROID_JAR:-}" ]; then
  if [ -n "${ANDROID_HOME:-}" ] && [ -f "$ANDROID_HOME/platforms/android-33/android.jar" ]; then
    ANDROID_JAR="$ANDROID_HOME/platforms/android-33/android.jar"
  elif [ -f "/data/user/0/ai.antigem/files/usr/tmp/android-33.jar" ]; then
    ANDROID_JAR="/data/user/0/ai.antigem/files/usr/tmp/android-33.jar"
  else
    echo "ERROR: android.jar (API 33) not found. Set ANDROID_JAR=..." >&2
    exit 1
  fi
fi

AAPT2="${AAPT2:-aapt2}"
D8="${D8:-d8}"
APKSIGNER="${APKSIGNER:-apksigner}"
JAVAC="${JAVAC:-javac}"
KEYTOOL="${KEYTOOL:-keytool}"

BUILD=build/apk-build
APP=app/src/main
OUT="${OUT:-../ChessBot.apk}"
KEYSTORE="${KEYSTORE:-keystore/debug.keystore}"

for tool in "$AAPT2" "$D8" "$APKSIGNER" "$JAVAC" "$KEYTOOL"; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "ERROR: '$tool' not found on PATH" >&2
    exit 1
  fi
done

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/apk"

echo "==> Compile resources"
"$AAPT2" compile --dir "$APP/res" -o "$BUILD/res.zip"

echo "==> Link resources"
"$AAPT2" link -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 33 \
  -o "$BUILD/apk/base.apk" \
  "$BUILD/res.zip"

echo "==> Compile Java"
find "$BUILD/gen" "$APP/java" -name "*.java" > "$BUILD/sources.txt"
"$JAVAC" -source 1.8 -target 1.8 -nowarn \
  -classpath "$ANDROID_JAR:libs/chesslib.jar" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

echo "==> Dex (app + chesslib)"
find "$BUILD/classes" -name "*.class" > "$BUILD/classes.txt"
"$D8" --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD/apk" \
  libs/chesslib.jar @"$BUILD/classes.txt"

echo "==> Package"
cp "$BUILD/apk/base.apk" "$BUILD/apk/unsigned.apk"
( cd "$BUILD/apk" && zip -q -u unsigned.apk classes.dex )
# Native library stored uncompressed under lib/<abi>/ (required for extractNativeLibs=true)
mkdir -p "$BUILD/native/lib/arm64-v8a"
ln -sf "$PWD/$APP/jniLibs/arm64-v8a/libstockfish.so" "$BUILD/native/lib/arm64-v8a/libstockfish.so"
( cd "$BUILD/native" && zip -q -0 -u "$OLDPWD/$BUILD/apk/unsigned.apk" lib/arm64-v8a/libstockfish.so )

echo "==> Sign"
mkdir -p "$(dirname "$KEYSTORE")"
if [ ! -f "$KEYSTORE" ]; then
  echo "    creating keystore at $KEYSTORE"
  "$KEYTOOL" -genkeypair \
    -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=ChessAI, OU=Dev, O=Antigem, L=NA, S=NA, C=US" 2>/dev/null
fi

"$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$BUILD/apk/unsigned.apk"
rm -f "$OUT.idsig"

echo "==> Done: $(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")"
ls -lh "$OUT"
