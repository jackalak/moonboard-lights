#!/bin/bash
# Builds BoardLights.apk without Gradle, using the Android SDK tools directly.
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
JDK=$(ls -d $HOME/Android/jdk-21* | head -1)
export PATH=$JDK/bin:$PATH
BT=$SDK/build-tools/35.0.0
JAR=$SDK/platforms/android-34/android.jar
rm -rf build && mkdir -p build/classes build/dex
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A assets \
  --min-sdk-version 29 --target-sdk-version 34 --version-code 46 --version-name 4.18 -0 gz -0 webp -0 bin
javac --release 8 -classpath "$JAR" -Xlint:-options \
  -d build/classes $(find src -name '*.java')
"$BT/d8" --min-api 29 --release --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q -j ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
KS=$HOME/.android/boardlights.keystore
if [ ! -f "$KS" ]; then
  mkdir -p "$HOME/.android"
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias boardlights \
    -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=Board Lights" >/dev/null
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --ks-key-alias boardlights \
  --out BoardLights.apk build/aligned.apk
ls -la BoardLights.apk
