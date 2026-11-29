#!/usr/bin/env bash
# ============================================================================
# TG LAN Proxy - build APK without Gradle
#
# Requirements:
#   - JDK 17+ (javac, keytool)
#   - Android SDK build-tools 35.x  (aapt2, d8, zipalign, apksigner)
#   - android.jar from platform android-35
#
# Override paths via environment variables:
#   BT=/path/to/build-tools/35.0.1
#   PLATFORM=/path/to/android.jar
#   KEYSTORE=/path/to/keystore  KS_PASS=...  ALIAS=...
#
# The zxing-core jar is downloaded automatically into libs/ if missing.
# ============================================================================
set -euo pipefail
cd "$(dirname "$0")"

BT="${BT:-$HOME/Android/Sdk/build-tools/35.0.1}"
PLATFORM="${PLATFORM:-$HOME/Android/Sdk/platforms/android-35/android.jar}"
KEYSTORE="${KEYSTORE:-keystore/tglan.keystore}"
KS_PASS="${KS_PASS:-tglan2024}"
ALIAS="${ALIAS:-tglan}"

OUT=build
APK_NAME="TG-LAN-Proxy-v1.1.apk"
ZXING_JAR="libs/zxing-core-3.5.3.jar"
ZXING_URL="https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar"

[ -x "$BT/aapt2" ] || { echo "ERROR: aapt2 not found at $BT/aapt2"; echo "Set BT=/path/to/android/build-tools/35.0.1"; exit 1; }
[ -f "$PLATFORM" ] || { echo "ERROR: android.jar not found at $PLATFORM"; echo "Set PLATFORM=/path/to/platforms/android-35/android.jar"; exit 1; }

# locate javac / keytool
if ! command -v javac >/dev/null 2>&1; then
    for j in "${JAVA_HOME:-/nonexistent}"/bin/javac /usr/lib/jvm/*/bin/javac; do
        if [ -x "$j" ]; then export PATH="$(dirname "$j"):$PATH"; break; fi
    done
fi
command -v javac >/dev/null 2>&1 || { echo "ERROR: javac not found (install JDK 17+)"; exit 1; }

if [ ! -f "$ZXING_JAR" ]; then
    echo "Downloading zxing-core 3.5.3 ..."
    mkdir -p libs
    curl -fSL -o "$ZXING_JAR" "$ZXING_URL"
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "[1/7] aapt2 compile"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

echo "[2/7] aapt2 link"
"$BT/aapt2" link -o "$OUT/app.unsigned.apk" \
    -I "$PLATFORM" \
    --manifest AndroidManifest.xml \
    --java "$OUT/gen" \
    --auto-add-overlay \
    "$OUT/res.zip"

echo "[3/7] javac"
find src -name '*.java' > "$OUT/sources.txt"
find "$OUT/gen" -name '*.java' >> "$OUT/sources.txt"
javac --release 8 -nowarn \
    -classpath "$PLATFORM:$ZXING_JAR" \
    -d "$OUT/classes" \
    @"$OUT/sources.txt"

echo "[4/7] d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.list"
# shellcheck disable=SC2046
"$BT/d8" --release --min-api 26 --lib "$PLATFORM" \
    --output "$OUT/dex" \
    $(cat "$OUT/classes.list") "$ZXING_JAR"

echo "[5/7] pack classes.dex"
cp "$OUT/app.unsigned.apk" "$OUT/app.unaligned.apk"
zip -q -j "$OUT/app.unaligned.apk" "$OUT/dex/classes.dex"

echo "[6/7] zipalign"
"$BT/zipalign" -f 4 "$OUT/app.unaligned.apk" "$OUT/app.aligned.apk"

echo "[7/7] sign"
if [ ! -f "$KEYSTORE" ]; then
    echo "Generating new keystore: $KEYSTORE"
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -alias "$ALIAS" \
        -keyalg RSA -keysize 2048 -validity 10950 \
        -storepass "$KS_PASS" -keypass "$KS_PASS" \
        -dname "CN=TG LAN Proxy, OU=Dev, O=TGLan, C=RU"
fi
"$BT/apksigner" sign \
    --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --min-sdk-version 26 \
    --out "$APK_NAME" "$OUT/app.aligned.apk"

"$BT/apksigner" verify --print-certs "$APK_NAME"
echo ""
echo "Done: $APK_NAME ($(du -h "$APK_NAME" | cut -f1))"
