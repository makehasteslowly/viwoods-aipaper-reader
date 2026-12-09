#!/usr/bin/env bash
# build.sh - builds ink-tools.apk with plain SDK tools (no Gradle).
# Needs: ANDROID_HOME (default ~/Android/Sdk), build-tools, a platform android.jar, JDK 17+.
set -euo pipefail
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
JAR=$(ls "$SDK"/platforms/*/android.jar | sort -V | tail -1)
HERE="$(cd "$(dirname "$0")" && pwd)"; OUT="$HERE/out"; rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
"$BT/aapt2" compile --dir "$HERE/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest "$HERE/AndroidManifest.xml" --java "$OUT/gen" "$OUT/res.zip" --auto-add-overlay
javac --release 17 -nowarn -classpath "$JAR" -d "$OUT/classes" $(find "$HERE/src" "$OUT/gen" -name '*.java')
"$BT/d8" --release --min-api 30 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
cp "$OUT/base.apk" "$OUT/unsigned.apk"; (cd "$OUT/dex" && zip -qj "$OUT/unsigned.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KS=${KEYSTORE:-$HOME/.android/debug.keystore}
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:${KS_PASS:-android} --key-pass pass:${KEY_PASS:-android} --out "$HERE/ink-tools.apk" "$OUT/aligned.apk"
echo "built $HERE/ink-tools.apk"
