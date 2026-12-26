#!/bin/bash
# Builds, without Gradle, using the Android SDK tools directly:
#   BoardLights.apk  the install file (Android 10 and later)
#   BoardLights.aab  the same app in the form Google Play takes; nobody can install this one directly
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
JDK=$(ls -d $HOME/Android/jdk-21* | head -1)
export PATH=$JDK/bin:$PATH
BT=$SDK/build-tools/36.0.0
JAR=$SDK/platforms/android-36/android.jar
BUNDLETOOL=$HOME/Android/bundletool/lib     # bundletool's jars (github.com/google/bundletool)
rm -rf build && mkdir -p build/classes build/dex
"$BT/aapt2" compile --dir res -o build/res.zip
LINK=(-I "$JAR" --manifest AndroidManifest.xml -A assets --min-sdk-version 29 --target-sdk-version 36
  --version-code 54 --version-name 4.26 -0 gz -0 webp -0 bin build/res.zip)
"$BT/aapt2" link -o build/base.apk "${LINK[@]}"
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

# Google Play's form of the same classes, pictures and data.
rm -f BoardLights.aab
if [ -d "$BUNDLETOOL" ]; then
  "$BT/aapt2" link --proto-format -o build/proto.apk "${LINK[@]}"
  mkdir -p build/module/manifest build/module/dex
  (cd build/module && unzip -q ../proto.apk && mv AndroidManifest.xml manifest/ && cp ../dex/classes.dex dex/ && zip -q -r ../base.zip .)
  # The app's data is packed already: it stays as it is.
  echo '{"compression": {"uncompressedGlob": ["assets/**.gz", "assets/**.webp", "assets/**.bin", "assets/**.jpg", "assets/**.png"]}}' > build/bundle.json
  java -cp "$BUNDLETOOL/*" com.android.tools.build.bundletool.BundleToolMain build-bundle \
    --modules=build/base.zip --config=build/bundle.json --output=BoardLights.aab
  jarsigner -keystore "$KS" -storepass android BoardLights.aab boardlights >/dev/null
  ls -la BoardLights.aab
else
  echo "No bundletool in $BUNDLETOOL: BoardLights.aab (for Google Play) was not made."
fi
