#!/usr/bin/env bash
# Build NexusWorks Open APK: aapt2 (manifest/resources) + javac + d8 + apksigner.
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR="${ANDROID_JAR:-}"
if [ -z "$ANDROID_JAR" ]; then
  for c in \
    "${ANDROID_HOME:-}/platforms/android-35/android.jar" \
    "${ANDROID_SDK_ROOT:-}/platforms/android-35/android.jar" \
    "$HOME/.local/share/android-sdk/platforms/android-35/android.jar" \
    "$HOME/.local/share/android-sdk/android-35/android.jar"; do
    if [ -f "$c" ]; then ANDROID_JAR="$c"; break; fi
  done
fi
if [ -z "$ANDROID_JAR" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "android.jar (API 35) not found; set ANDROID_JAR or ANDROID_HOME" >&2
  exit 1
fi

for t in aapt2 javac d8 zip apksigner keytool; do
  command -v "$t" >/dev/null 2>&1 || { echo "missing tool: $t" >&2; exit 1; }
done

rm -rf build dist
mkdir -p build/classes build/dex dist

echo "[1/5] aapt2 link"
aapt2 link -o build/base.apk --manifest AndroidManifest.xml -I "$ANDROID_JAR"

echo "[2/5] javac"
mapfile -t SOURCES < <(find src -name '*.java' | sort)
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d build/classes "${SOURCES[@]}"

echo "[3/5] d8"
mapfile -t CLASSES < <(find build/classes -name '*.class' | sort)
d8 --min-api 26 --lib "$ANDROID_JAR" --output build/dex "${CLASSES[@]}"

echo "[4/5] package"
cp build/base.apk build/unsigned.apk
zip -q -j build/unsigned.apk build/dex/classes.dex

echo "[5/5] sign"
if [ ! -f keystore/nexusworks.ks ]; then
  mkdir -p keystore
  keytool -genkeypair -keystore keystore/nexusworks.ks -alias nexusworks \
    -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=NexusWorks Open,O=NexusWorks,C=TH" >/dev/null 2>&1
fi
apksigner sign --ks keystore/nexusworks.ks --ks-pass pass:android --key-pass pass:android \
  --out dist/nexusworks-open.apk build/unsigned.apk
apksigner verify --verbose dist/nexusworks-open.apk | head -6

ls -lh dist/nexusworks-open.apk
echo "built dist/nexusworks-open.apk"
