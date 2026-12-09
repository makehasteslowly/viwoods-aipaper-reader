#!/usr/bin/env bash
# build_module.sh <patched+zipaligned services.jar> <firmware version, e.g. 1.5.10>
# Produces viwoods_notif_unblock-<fw>.zip (Magisk module). Contains YOUR jar; don't redistribute it.
set -euo pipefail
JAR=${1:?usage: build_module.sh services.aligned.jar <fw>}; FW=${2:?firmware version (adb shell getprop ro.build.display.id)}
HERE="$(cd "$(dirname "$0")" && pwd)"; WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
cp -r "$HERE/module/." "$WORK/"
mkdir -p "$WORK/system/framework"; cp "$JAR" "$WORK/system/framework/services.jar"
sed -i "s/@FW@/$FW/" "$WORK/customize.sh" "$WORK/guard.sh"
OUT="$PWD/viwoods_notif_unblock-$FW.zip"; rm -f "$OUT"
(cd "$WORK" && zip -qr0 "$OUT" .)
echo "built $OUT"
