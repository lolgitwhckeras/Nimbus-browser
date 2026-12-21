#!/bin/bash
# Официальный .aab для Google Play: Gradle 8.9 + AGP 8.7.3.
# Кэши Gradle/AGP — в /var/tmp (вне репозитория).
# Исходники общие с ручной сборкой (scripts/build.sh) — кода нет дублей:
# манифест копируется без package/versionCode/versionName (они в app/build.gradle).
#
# Переменные окружения (необязательно): ANDROID_HOME, ANDROID_ENV, OUT_DIR,
# NIMBUS_KEYSTORE, NIMBUS_KEYSTORE_PROPS — см. build.sh.
set -euo pipefail

P="$(cd "$(dirname "$0")/.." && pwd)"
[ -n "${ANDROID_ENV:-}" ] && source "$ANDROID_ENV"
: "${ANDROID_HOME:?ANDROID_HOME не задан (путь к Android SDK)}"
OUT_DIR="${OUT_DIR:-$P/dist}"
export NIMBUS_KEYSTORE="${NIMBUS_KEYSTORE:-$HOME/nimbus-release.keystore}"
export NIMBUS_KEYSTORE_PROPS="${NIMBUS_KEYSTORE_PROPS:-$HOME/nimbus-release-keystore.txt}"
export GRADLE_USER_HOME=/var/tmp/gradle-home
G=/var/tmp/gradle-8.9/bin/gradle
if [ ! -x "$G" ]; then
  cd /var/tmp
  [ -f gradle-8.9-bin.zip ] || curl -sL -o gradle-8.9-bin.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip
  unzip -qo gradle-8.9-bin.zip
fi

cd "$P"
mkdir -p gradle/app
# ВАЖНО: у версииName закрывающая «>» тега <manifest> — линию нельзя удалять
# целиком, только срезать атрибуты (иначе XML невалиден).
sed -e '/package="com.nimbus.browser"/d' \
    -e 's/ *android:versionCode="[0-9]*"//' \
    -e 's/ *android:versionName="[^"]*"//' \
    "$P/app/AndroidManifest.xml" > gradle/app/AndroidManifest-stripped.xml
cd gradle

"$G" --no-daemon :app:bundleRelease
mkdir -p "$OUT_DIR"
AAB="$OUT_DIR/NimbusBrowser-v3.6.4-release.aab"
cp app/build/outputs/bundle/release/app-release.aab "$AAB"
BT=/var/tmp/bundletool.jar
[ -f "$BT" ] || curl -sL -o "$BT" https://github.com/google/bundletool/releases/download/1.18.3/bundletool-all-1.18.3.jar
java -jar "$BT" validate --bundle="$AAB"
ls -lh "$OUT_DIR"
echo "AAB DONE: $AAB"
