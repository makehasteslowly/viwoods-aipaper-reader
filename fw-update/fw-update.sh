#!/usr/bin/env bash
# fw-update.sh - keep root + the notification patch across a Viwoods firmware (OTA) update.
#
#   ./fw-update.sh status                       what slot/firmware/images look like now
#   ./fw-update.sh prepare <stock_init_boot.img> before the OTA: stock init_boot on the running slot,
#                                               updater on, hosts block lifted (root stays until reboot)
#   (install the update in Viwoods Settings - DO NOT REBOOT when it finishes)
#   ./fw-update.sh after-ota                    Magisk-patch the NEW slot's init_boot, save copies here
#   (reboot)
#   ./fw-update.sh finish                       rebuild the services.jar module for the new firmware,
#                                               updater off + hosts back on, then reboot
#   ./fw-update.sh undo <patched_init_boot.img> changed your mind before the OTA: re-patch running slot
#
# Needs: adb with root for the shell (Magisk -> Superuser -> Shell), python3, zipalign.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; REPO="$(dirname "$HERE")"
W=/data/local/tmp/fwupdate
S() { adb shell "su -c 'sh $W/device.sh $*'"; }
push_dev() { adb push "$HERE/device.sh" /data/local/tmp/fwupdate-device.sh >/dev/null && adb shell "su -c 'mkdir -p $W && cp /data/local/tmp/fwupdate-device.sh $W/device.sh'"; }
need_root() { [ "$(adb shell su -c id -u 2>/dev/null | tr -d '\r')" = 0 ] || { echo "No root over adb. Grant Shell in Magisk -> Superuser."; exit 1; }; }
fw() { adb shell getprop ro.build.display.id | tr -d '\r'; }

cmd=${1:-status}
need_root; push_dev
case "$cmd" in
status) S status ;;
prepare)
    img=${2:?give the stock init_boot image of the running slot (from your backup)}
    echo "Firmware $(fw). This writes $img to the RUNNING slot's init_boot."
    read -rp "Back-up done and image is from THIS firmware? Type yes: " a; [ "$a" = yes ] || exit 1
    adb push "$img" /data/local/tmp/fwupdate-stock.img >/dev/null
    S restore-stock /data/local/tmp/fwupdate-stock.img
    S ota-allow
    cat <<'T'

Now: Viwoods Settings -> System update -> install.
When it says it is done / asks to restart: DO NOT restart. Run:  ./fw-update.sh after-ota
(If it reboots on its own you lose root; see README "Updating firmware" -> fallback.)
T
    ;;
after-ota)
    S patch-inactive
    out="$HERE/images-$(date +%Y%m%d-%H%M)"; mkdir -p "$out"
    adb shell "su -c 'cp $W/*_init_boot_*.img /data/local/tmp/ 2>/dev/null; chmod 644 /data/local/tmp/*_init_boot_*.img'"
    for f in $(adb shell "ls /data/local/tmp/ | grep _init_boot_" | tr -d '\r'); do adb pull "/data/local/tmp/$f" "$out/" >/dev/null && echo "saved $out/$f"; done
    echo; echo "Reboot now (adb reboot). Then run:  ./fw-update.sh finish"
    ;;
finish)
    FW=$(fw); echo "New firmware: $FW"
    tmp=$(mktemp -d); adb pull /system/framework/services.jar "$tmp/services.jar" >/dev/null
    python3 "$REPO/patch_services.py" "$tmp/services.jar" "$tmp/patched.jar"
    zipalign -f -p 4 "$tmp/patched.jar" "$tmp/aligned.jar"
    (cd "$REPO" && ./build_module.sh "$tmp/aligned.jar" "$FW")
    adb push "$REPO/viwoods_notif_unblock-$FW.zip" /data/local/tmp/ >/dev/null
    adb shell "su -c 'magisk --install-module /data/local/tmp/viwoods_notif_unblock-$FW.zip'"
    S lockdown
    echo; echo "Reboot (adb reboot), then verify:"; echo "  adb shell cmd notification post -t Test test 'Notifications work!'"
    ;;
undo) img=${2:?give your Magisk-patched init_boot for the running slot}; adb push "$img" /data/local/tmp/fwupdate-patched.img >/dev/null; S repatch-current /data/local/tmp/fwupdate-patched.img ;;
*) sed -n '2,16p' "$0"; exit 1 ;;
esac
