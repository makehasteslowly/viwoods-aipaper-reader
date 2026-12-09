#!/usr/bin/env bash
# debloat.sh [restore] - remove (for user 0) Viwoods/Wisky cloud apps, Chinese-vendor apps and
# MediaTek test tools. Nothing is deleted from /system; `./debloat.sh restore` brings everything back.
# Tested on AiPaper Reader fw 1.5.10. KEEP: com.viwoods.settings, com.viwoods.refresh.service (e-ink!),
# com.viwoods.viwoodsime.latin (default keyboard, no INTERNET permission).
set -u
PKGS=(
  com.tencent.weread.eink        # Tencent WeRead
  com.jd.app.reader              # JD Read
  com.viwoods.viwoodsai          # Viwoods AI (cloud)
  com.viwoods.vistore            # Viwoods app store
  com.viwoods.lantransfer        # LAN transfer (DCloud uni-app + Tencent/Amap SDKs)
  com.viwoods.transfer           # Viwoods cloud transfer
  com.viwoods.share              # Viwoods share
  com.viwoods.screencast         # screen cast
  com.viwoods.viwoodsrepository  # Viwoods cloud repository
  com.viwoods.viwoodsime         # Pinyin keyboard (has INTERNET)
  com.viwoods.viwoodsime.mozc    # Japanese keyboard (has INTERNET)
  com.viwoods.viwoodsime.korean  # Korean keyboard (has INTERNET)
  com.mediatek.ygps com.mediatek.lbs.em2.ui com.mediatek.autodialer com.mediatek.voicecommand
  com.mediatek.atci.service com.debug.loggerui com.mediatek.aovtestapp com.mediatek.simrecovery
  com.mediatek.mdmlsample        # MediaTek test/debug tools
  com.facebook.orca              # Facebook Messenger (preinstalled)
  com.nytimes.android            # New York Times (preinstalled)
)
for p in "${PKGS[@]}"; do
  if [ "${1:-}" = restore ]; then printf '%s: ' "$p"; adb shell cmd package install-existing "$p"
  else printf '%s: ' "$p"; adb shell pm uninstall --user 0 "$p"; fi
done
