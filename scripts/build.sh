#!/bin/bash
# Сборка Nimbus Browser без Gradle: aapt2 + javac + d8 + zipalign + apksigner
# Использование:
#   bash scripts/build.sh          — ЛИЧНАЯ сборка (debug-ключ; ставится поверх старой)
#   bash scripts/build.sh release  — ОФИЦИАЛЬНАЯ (релизный ключ; APK для теста/раздачи)
# Официальный .aab для Google Play — отдельный скрипт: bash scripts/make-aab.sh
#
# Настройка через переменные окружения (всё необязательно):
#   ANDROID_HOME    — путь к Android SDK (нужны platforms;android-36, build-tools;37.0.0)
#   JAVA_HOME       — JDK 17 (если не задан, берётся java из PATH)
#   ANDROID_ENV     — файл, который нужно source-нуть перед сборкой (например, с ANDROID_HOME)
#   OUT_DIR         — куда класть APK (по умолчанию ./dist)
#   NIMBUS_KEYSTORE / NIMBUS_KEYSTORE_PROPS — релизный keystore и файл паролей
#                     (по умолчанию $HOME/nimbus-release.keystore и $HOME/nimbus-release-keystore.txt)
set -euo pipefail

P="$(cd "$(dirname "$0")/.." && pwd)"
[ -n "${ANDROID_ENV:-}" ] && source "$ANDROID_ENV"
: "${ANDROID_HOME:?ANDROID_HOME не задан (путь к Android SDK)}"

BT=$ANDROID_HOME/build-tools/37.0.0
AJ=$ANDROID_HOME/platforms/android-36/android.jar
[ -x "$BT/aapt2" ] || { echo "нет build-tools 37.0.0 в $ANDROID_HOME"; exit 1; }
[ -f "$AJ" ] || { echo "нет platforms/android-36 в $ANDROID_HOME"; exit 1; }

FLAVOR="${1:-personal}"
OUT_DIR="${OUT_DIR:-$P/dist}"
mkdir -p "$OUT_DIR"
case "$FLAVOR" in
  personal)
    MAN="$P/app/AndroidManifest-dev.xml"
    OUT="$OUT_DIR/NimbusBrowser-v3.7.6.apk"
    KS="$P/debug.keystore"; KSP=android; KA=androiddebugkey
    if [ ! -f "$KS" ]; then
      echo "== debug keystore не найден, создаю стандартный android debug-ключ =="
      keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null
    fi ;;
  release)
    MAN="$P/app/AndroidManifest.xml"
    OUT="$OUT_DIR/NimbusBrowser-v3.7.6-release.apk"
    KF="${NIMBUS_KEYSTORE_PROPS:-$HOME/nimbus-release-keystore.txt}"
    KS="${NIMBUS_KEYSTORE:-$HOME/nimbus-release.keystore}"
    [ -f "$KF" ] || { echo "нет файла паролей: $KF"; exit 1; }
    KSP=$(awk -F': ' '/^storepass:/{print $2}' "$KF")
    KA=$(awk -F': ' '/^alias:/{print $2}' "$KF") ;;
  *) echo "usage: build.sh [personal|release]"; exit 2 ;;
esac

B="$P/build"
rm -rf "$B"
mkdir -p "$B/gen" "$B/classes" "$B/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$P/app/res" -o "$B/res.zip"

echo "== aapt2 link ($FLAVOR) =="
"$BT/aapt2" link -o "$B/unsigned.apk" -I "$AJ" \
  --manifest "$MAN" \
  --min-sdk-version 26 --target-sdk-version 36 \
  --version-code 65 --version-name 3.7.6 \
  --auto-add-overlay --java "$B/gen" \
  "$B/res.zip"

echo "== javac =="
javac -source 11 -target 11 -encoding UTF-8 -nowarn \
  -classpath "$AJ" -d "$B/classes" \
  $(find "$P/app/src" "$B/gen" -name '*.java')

echo "== d8 =="
"$BT/d8" --min-api 26 --lib "$AJ" --output "$B/dex" \
  $(find "$B/classes" -name '*.class')

echo "== pack dex =="
(cd "$B/dex" && jar uf "$B/unsigned.apk" classes.dex)

echo "== zipalign (16 KB страницы, как требует Android 15+/16) =="
"$BT/zipalign" -f -P 16 4 "$B/unsigned.apk" "$B/aligned.apk"

echo "== sign ($FLAVOR) =="
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KSP" \
  --key-pass "pass:$KSP" --ks-key-alias "$KA" \
  --out "$OUT" "$B/aligned.apk"
rm -f "$OUT.idsig"

echo "== verify =="
"$BT/apksigner" verify --print-certs "$OUT" | head -4
"$BT/aapt2" dump badging "$OUT" 2>/dev/null | head -6
ls -lh "$OUT"
echo "DONE ($FLAVOR): $OUT"
