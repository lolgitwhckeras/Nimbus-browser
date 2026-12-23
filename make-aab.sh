#!/bin/bash
# Официальный .aab для Google Play: Gradle 8.9 + AGP 8.7.3.
# Кэши Gradle/AGP — в /var/tmp (вне workspace, чтобы не жечь лимит снапшота).
# Исходники общие с ручной сборкой (build.sh) — кода нет дублей:
# манифест копируется без package/versionCode/versionName (они в app/build.gradle).
set -e
source /home/user/android-env.sh
export GRADLE_USER_HOME=/var/tmp/gradle-home
G=/var/tmp/gradle-8.9/bin/gradle
if [ ! -x "$G" ]; then
  cd /var/tmp
  [ -f gradle-8.9-bin.zip ] || curl -sL -o gradle-8.9-bin.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip
  unzip -qo gradle-8.9-bin.zip
fi
cd /home/user/browser
mkdir -p gradle/app
# ВАЖНО: у версииName закрывающая «>» тега <manifest> — линию нельзя удалять
# целиком, только срезать атрибуты (иначе XML невалиден).
sed -e '/package="com.nimbus.browser"/d' \
    -e 's/ *android:versionCode="[0-9]*"//' \
    -e 's/ *android:versionName="[^"]*"//' \
    AndroidManifest.xml > gradle/app/AndroidManifest-stripped.xml
cd gradle
"$G" --no-daemon :app:bundleRelease
mkdir -p /home/user/play
cp app/build/outputs/bundle/release/app-release.aab /home/user/play/NimbusBrowser-v3.7.0-release.aab
BT=/var/tmp/bundletool.jar
[ -f "$BT" ] || curl -sL -o "$BT" https://github.com/google/bundletool/releases/download/1.18.3/bundletool-all-1.18.3.jar
java -jar "$BT" validate --bundle=/home/user/play/NimbusBrowser-v3.7.0-release.aab
ls -lh /home/user/play/
echo "AAB DONE"
