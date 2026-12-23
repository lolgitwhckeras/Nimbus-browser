#!/bin/bash
# Сборка Nimbus Browser без Gradle: aapt2 + javac + d8 + zipalign + apksigner
# Использование:
#   bash build.sh          — ЛИЧНАЯ сборка (debug-ключ; ставится поверх старой)
#   bash build.sh release  — ОФИЦИАЛЬНАЯ (релизный ключ; APK для теста/раздачи)
# Официальный .aab для Google Play — отдельный скрипт: bash make-aab.sh
set -e
source /home/user/android-env.sh
P=/home/user/browser
BT=$ANDROID_HOME/build-tools/37.0.0
AJ=$ANDROID_HOME/platforms/android-36/android.jar
FLAVOR="${1:-personal}"
mkdir -p /home/user/play
case "$FLAVOR" in
  personal)
    MAN="$P/AndroidManifest-dev.xml"
    OUT=/home/user/NimbusBrowser-v3.7.6.apk
    KS="$P/debug.keystore"; KSP=android; KA=androiddebugkey ;;
  release)
    MAN="$P/AndroidManifest.xml"
    OUT=/home/user/play/NimbusBrowser-v3.7.6-release.apk
    KF=/home/user/nimbus-release-keystore.txt
    KS=/home/user/nimbus-release.keystore
    KSP=$(awk -F': ' '/^storepass:/{print $2}' "$KF")
    KA=$(awk -F': ' '/^alias:/{print $2}' "$KF") ;;
  *) echo "usage: build.sh [personal|release]"; exit 2 ;;
esac
rm -rf "$P/build"
mkdir -p "$P/build/gen" "$P/build/classes" "$P/build/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$P/res" -o "$P/build/res.zip"

echo "== aapt2 link ($FLAVOR) =="
"$BT/aapt2" link -o "$P/build/unsigned.apk" -I "$AJ" \
  --manifest "$MAN" \
  --min-sdk-version 26 --target-sdk-version 36 \
  --version-code 65 --version-name 3.7.6 \
  --auto-add-overlay --java "$P/build/gen" \
  "$P/build/res.zip"

echo "== javac =="
javac -source 11 -target 11 -encoding UTF-8 -nowarn \
  -classpath "$AJ" -d "$P/build/classes" \
  $(find "$P/src" "$P/build/gen" -name '*.java')

echo "== d8 =="
"$BT/d8" --min-api 26 --lib "$AJ" --output "$P/build/dex" \
  $(find "$P/build/classes" -name '*.class')

echo "== pack dex =="
(cd "$P/build/dex" && jar uf "$P/build/unsigned.apk" classes.dex)

echo "== zipalign (16 KB страницы, как требует Android 15+/16) =="
"$BT/zipalign" -f -P 16 4 "$P/build/unsigned.apk" "$P/build/aligned.apk"

echo "== sign ($FLAVOR) =="
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KSP" \
  --key-pass "pass:$KSP" --ks-key-alias "$KA" \
  --out "$OUT" "$P/build/aligned.apk"
rm -f "$OUT.idsig"

echo "== verify =="
"$BT/apksigner" verify --print-certs "$OUT" | head -4
"$BT/aapt2" dump badging "$OUT" 2>/dev/null | head -6
ls -lh "$OUT"
echo "DONE ($FLAVOR): $OUT"
