#!/usr/bin/env bash
# Builds viwoods_privacy_hosts.zip (Magisk module) from privacy/module/.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; OUT="$PWD/viwoods_privacy_hosts.zip"; rm -f "$OUT"
(cd "$HERE/module" && zip -qr "$OUT" .)
echo "built $OUT"
