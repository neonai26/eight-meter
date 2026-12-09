#!/usr/bin/env bash
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"

BASE="$(cd "$(dirname "$0")" && pwd)"
BUILD="$BASE/build"
OUT_DIR="$(cd "$BASE/.." && pwd)/releases"
KEYSTORE="${KEYSTORE_PATH:-$BUILD/debug.jks}"
KS_PASS="${KEYSTORE_PASS:-eightmeter123}"
KS_ALIAS="${KEYSTORE_ALIAS:-eightmeter}"

rm -rf "$BUILD"
mkdir -p "$BUILD/compiled_res" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/test_classes" "$OUT_DIR"

"$BT/aapt2" compile --dir "$BASE/res" -o "$BUILD/compiled_res/res.zip"
"$BT/aapt2" link \
  -I "$PLATFORM" \
  --manifest "$BASE/AndroidManifest.xml" \
  -A "$BASE/assets" \
  -R "$BUILD/compiled_res/res.zip" \
  --java "$BUILD/gen" \
  --auto-add-overlay \
  -o "$BUILD/unaligned.apk"

find "$BASE/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
javac --release 11 -encoding UTF-8 -classpath "$PLATFORM" -d "$BUILD/classes" @"$BUILD/sources.txt"

javac --release 11 -encoding UTF-8 -classpath "$BUILD/classes:$PLATFORM" -d "$BUILD/test_classes" "$BASE/ProtocolSelfTest.java"
java -cp "$BUILD/test_classes:$BUILD/classes:$PLATFORM" ProtocolSelfTest "$BASE/assets/bfg_v14_firmware.bin"

CLASS_FILES=$(find "$BUILD/classes" -name "*.class")
"$BT/d8" --min-api 24 --lib "$PLATFORM" --output "$BUILD/dex" $CLASS_FILES

python3 - << PYEOF
import zipfile
with zipfile.ZipFile("$BUILD/unaligned.apk", "a", compression=zipfile.ZIP_DEFLATED) as zf:
    zf.write("$BUILD/dex/classes.dex", "classes.dex")
PYEOF

"$BT/zipalign" -f -p 4 "$BUILD/unaligned.apk" "$BUILD/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair \
    -keystore "$KEYSTORE" \
    -storepass "$KS_PASS" \
    -keypass "$KS_PASS" \
    -alias "$KS_ALIAS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=EightMeter"
fi

FINAL_APK="$OUT_DIR/8号计量_v1.0.0.apk"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KS_ALIAS" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KS_PASS" \
  --out "$FINAL_APK" \
  "$BUILD/aligned.apk"

"$BT/apksigner" verify --verbose "$FINAL_APK"
