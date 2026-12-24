#!/data/user/0/ai.antigem/files/usr/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

APP_NAME="MousePad"
APP_SHORT="MousePad"

MODE="${1:-lite}"
ANDROID_JAR="/data/user/0/ai.antigem/files/usr/tmp/android-33.jar"
AAPT2="/data/user/0/ai.antigem/files/usr/bin/aapt2"
JAVAC="/data/user/0/ai.antigem/files/usr/bin/javac"
D8="/data/user/0/ai.antigem/files/usr/bin/d8"
APKSIGNER="/data/user/0/ai.antigem/files/usr/bin/apksigner"
ZIPALIGN="/data/user/0/ai.antigem/files/usr/bin/zipalign"

BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/apk" "$BUILD/obj"

if [ "$MODE" = "lite" ]; then
  # Low-detection build: no Accessibility service, no MediaProjection, no phone HTTP server
  cp -r app/src/main/res "$BUILD/res"
  rm -f "$BUILD/res/xml/accessibility_service_config.xml"
  cp app/src/lite/res/values/strings.xml "$BUILD/res/values/strings.xml"
  cp -r app/src/main/java "$BUILD/src"
  rm -f "$BUILD/src/com/linkctrl/app/PhoneAccessibilityService.java" \
        "$BUILD/src/com/linkctrl/app/PhoneScreenServerService.java" \
        "$BUILD/src/com/linkctrl/app/LcKeyboardService.java"
  cp -r app/src/lite/java/. "$BUILD/src/"
  MANIFEST=app/src/lite/AndroidManifest.xml
  # Keystores are in app/ directory
  KEYSTORE="app/linkctrl-lite.jks"
  KS_PASS="linkctrl2026lite"
  KEY_PASS="linkctrl2026lite"
  KEY_ALIAS=linkctrl
  OUT="$BUILD/${APP_NAME}-Lite.apk"
  echo "==> Mode: LITE (phone -> PC only)"
else
  cp -r app/src/main/res "$BUILD/res"
  cp -r app/src/main/java "$BUILD/src"
  MANIFEST=app/src/main/AndroidManifest.xml
  KEYSTORE="app/linkctrl-release.jks"
  KS_PASS="linkctrl2026"
  KEY_PASS="linkctrl2026"
  KEY_ALIAS=linkctrl
  OUT="$BUILD/${APP_NAME}.apk"
  echo "==> Mode: FULL (both directions)"
fi

echo "==> Compile resources"
"$AAPT2" compile --dir "$BUILD/res" -o "$BUILD/res.zip"

echo "==> Link resources"
"$AAPT2" link -I "$ANDROID_JAR" \
  --manifest "$MANIFEST" \
  --java "$BUILD/gen" \
  -o "$BUILD/apk/base.apk" \
  "$BUILD/res.zip"

echo "==> Compile Java"
find "$BUILD/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
"$JAVAC" -source 1.8 -target 1.8 -classpath "$ANDROID_JAR" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "==> Dex"
find "$BUILD/classes" -name "*.class" > "$BUILD/classes.txt"
"$D8" --lib "$ANDROID_JAR" --output "$BUILD/apk" @"$BUILD/classes.txt"

echo "==> Package APK"
cd "$BUILD/apk"
cp base.apk ${APP_NAME}-unaligned.apk
zip -q -u ${APP_NAME}-unaligned.apk classes.dex
cd ../..

if [ -x "$ZIPALIGN" ]; then
  echo "==> Zipalign"
  "$ZIPALIGN" -f 4 "$BUILD/apk/${APP_NAME}-unaligned.apk" "$BUILD/apk/${APP_NAME}-unsigned.apk"
else
  cp "$BUILD/apk/${APP_NAME}-unaligned.apk" "$BUILD/apk/${APP_NAME}-unsigned.apk"
fi

echo "==> Sign"
SIGN_ARGS=(sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS")
if [ -n "$KEY_ALIAS" ]; then SIGN_ARGS+=(--ks-key-alias "$KEY_ALIAS"); fi
"$APKSIGNER" "${SIGN_ARGS[@]}" --out "$OUT" "$BUILD/apk/${APP_NAME}-unsigned.apk"

echo "==> Done"
ls -lh "$OUT"