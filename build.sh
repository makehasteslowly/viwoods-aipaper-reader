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
# Signing: debug key by default. RELEASE=1 signs with your own key:
#   KEYSTORE (default ~/.config/inktools-release/release.jks), KS_ALIAS (inktools),
#   KS_PASS_FILE (a file holding the password; default next to the keystore).
if [ "${RELEASE:-0}" = 1 ]; then
  KEYSTORE=${KEYSTORE:-$HOME/.config/inktools-release/release.jks}
  KS_PASS_FILE=${KS_PASS_FILE:-$(dirname "$KEYSTORE")/password}
  "$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "${KS_ALIAS:-inktools}" --ks-pass file:"$KS_PASS_FILE" \
      --out "$HERE/ink-tools.apk" "$OUT/aligned.apk"
else
  "$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android \
      --out "$HERE/ink-tools.apk" "$OUT/aligned.apk"
fi
echo "built $HERE/ink-tools.apk"
