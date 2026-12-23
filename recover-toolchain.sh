#!/bin/bash
# Восстановление тулчейна, если /var/tmp/nimbus-toolchain пропал (sandbox может
# вычистить всё вне /home/user). Занимает несколько минут, нужен интернет.
set -e
T=/var/tmp/nimbus-toolchain
mkdir -p "$T"
cd "$T"
[ -d jdk ] || { curl -LO https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz
  tar xzf OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz && rm OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz; }
[ -d android-sdk ] || { curl -LO https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q commandlinetools-linux-11076708_latest.zip && rm commandlinetools-linux-11076708_latest.zip
  mkdir -p android-sdk/cmdline-tools && mv cmdline-tools android-sdk/cmdline-tools/latest; }
yes | android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root="$T/android-sdk" "platforms;android-36" "build-tools;37.0.0" "platform-tools" >/dev/null
echo "toolchain recovered"
