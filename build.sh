#!/bin/bash
# 模屋 — build script (no Gradle). Requires: JDK 17, android.jar (platform-34),
# aapt / apksigner / zipalign (Ubuntu apt packages), r8.jar (provides d8).
set -euo pipefail
P="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-/opt/android-sdk}"
JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-arm64}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:/usr/local/bin:/usr/bin:/bin"
AJ="$SDK/platforms/android.jar"
R8="$SDK/lib/r8.jar"
OUT="$P/build"
mkdir -p "$P/assets"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex"

python3 "$P/tools/inject.py"
cp "$P/tools/adapter.js" "$P/assets/adapter.js"

find "$P/src" -name '*.java' > "$OUT/sources.txt"
javac --release 8 -nowarn -Xlint:none -cp "$AJ" -d "$OUT/classes" @"$OUT/sources.txt"

(cd "$OUT/classes" && jar cf "$OUT/app.jar" .)
java -cp "$R8" com.android.tools.r8.D8 --release --min-api 23 --lib "$AJ" --output "$OUT/dex" "$OUT/app.jar"

aapt package -f -M "$P/AndroidManifest.xml" -S "$P/res" -A "$P/assets" \
  -I "$AJ" -F "$OUT/base.apk" \
  --min-sdk-version 23 --target-sdk-version 33

(cd "$OUT/dex" && zip -q "$OUT/base.apk" classes.dex)

if [ ! -f "$OUT/debug.keystore" ]; then
  keytool -genkeypair -keystore "$OUT/debug.keystore" -storepass android -keypass android \
    -alias mowu -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Mowu Debug" >/dev/null 2>&1
fi

zipalign -f 4 "$OUT/base.apk" "$OUT/aligned.apk"
apksigner sign --ks "$OUT/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --min-sdk-version 23 --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT/mowu.apk" "$OUT/aligned.apk"
echo "--- verify ---"
apksigner verify --verbose "$OUT/mowu.apk" | head -6
ls -la "$OUT/mowu.apk"
