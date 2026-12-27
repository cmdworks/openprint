#!/bin/sh
# Builds mfc-print.apk without Gradle. Needs ANDROID_HOME (platforms;android-34, build-tools;35.0.0) and a JDK.
# KEYSTORE (password "android", alias "mfc") must stay the same or phones cannot update the app.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
bt="$ANDROID_HOME/build-tools/35.0.0"
jar="$ANDROID_HOME/platforms/android-34/android.jar"
out="${OUT:-$here/out}"
rm -rf "$out/classes" "$out/gen"
mkdir -p "$out/classes" "$out/gen"
"$bt/aapt2" compile --dir "$here/res" -o "$out/res.zip"
"$bt/aapt2" link -o "$out/base.apk" -I "$jar" --manifest "$here/AndroidManifest.xml" "$out/res.zip" --java "$out/gen" \
  --min-sdk-version 24 --target-sdk-version 34 --version-code 9 --version-name 0.8.1
javac -encoding utf-8 -source 8 -target 8 -nowarn -classpath "$jar" -d "$out/classes" "$here"/src/com/mfc/print/*.java "$here"/src/io/nayuki/qrcodegen/*.java "$out"/gen/com/mfc/print/R.java
"$bt/d8" --min-api 24 --lib "$jar" --output "$out" $(find "$out/classes" -name '*.class')
(cd "$out" && zip -q -j base.apk classes.dex)
"$bt/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
"$bt/apksigner" sign --ks "$KEYSTORE" --ks-key-alias mfc --ks-pass pass:android --out "$out/mfc-print.apk" "$out/aligned.apk"
echo "$out/mfc-print.apk"
