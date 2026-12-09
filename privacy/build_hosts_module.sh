#!/usr/bin/env bash
# build_hosts_module.sh [--with-ads]
# Builds viwoods_privacy_hosts.zip (Magisk module) from privacy/module/.
#   --with-ads  also merge the StevenBlack unified ads+malware hosts list (MIT,
#               https://github.com/StevenBlack/hosts), downloaded at build time.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; OUT="$PWD/viwoods_privacy_hosts.zip"; rm -f "$OUT"
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
cp -r "$HERE/module/." "$WORK/"
if [ "${1:-}" = "--with-ads" ]; then
  echo "- downloading StevenBlack unified hosts"
  curl -fsSL https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts -o "$WORK/sb.txt"
  { echo; echo "# --- StevenBlack unified hosts (ads + malware), MIT, $(date +%F) ---"
    grep -E '^0\.0\.0\.0 [^ ]+' "$WORK/sb.txt" | awk '{print "0.0.0.0 "$2}' | grep -v ' 0\.0\.0\.0$' ; } > "$WORK/ads.txt"
  # skip entries already present
  awk 'NR==FNR{seen[$2]=1; next} !( $1=="0.0.0.0" && seen[$2] )' "$WORK/system/etc/hosts" "$WORK/ads.txt" >> "$WORK/system/etc/hosts"
  rm "$WORK/sb.txt" "$WORK/ads.txt"
  sed -i 's/^description=.*/description=Blocks Viwoods\/Wisky + Chinese SDK endpoints, plus StevenBlack ads+malware list/' "$WORK/module.prop"
fi
echo "- hosts entries: $(grep -c '^0\.0\.0\.0' "$WORK/system/etc/hosts")"
(cd "$WORK" && zip -qr "$OUT" .)
echo "built $OUT"
