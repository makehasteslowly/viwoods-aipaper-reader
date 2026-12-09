#!/system/bin/sh
# device.sh <command> - runs ON the device as root (fw-update.sh pushes and calls it).
# Never writes to the slot you are running except in `restore-stock` / `repatch-current`,
# and never touches anything but init_boot.
set -u
W=/data/local/tmp/fwupdate
MB=/data/adb/magisk
OTA_COMPONENTS="com.viwoods.settings/com.wisky.libupgrade.downloader.DownLoadService3
com.viwoods.settings/com.wisky.libupgrade.receiver.AutoServiceReceiver
com.viwoods.settings/com.wisky.libupgrade.receiver.OtaPromptRecoveryReceiver"
HOSTS_MOD=/data/adb/modules/viwoods_privacy_hosts

die() { echo "ERROR: $*"; exit 1; }
cur() { getprop ro.boot.slot_suffix; }
other() { [ "$(cur)" = "_a" ] && echo _b || echo _a; }
next() { s=$(bootctl get-active-boot-slot 2>/dev/null); [ "$s" = 0 ] && echo _a || echo _b; }

# 0 = stock, 1 = Magisk-patched, 2 = unknown/broken
img_state() {
    rm -rf "$W/chk" && mkdir -p "$W/chk" && cd "$W/chk" || return 2
    "$MB/magiskboot" unpack "$1" >/dev/null 2>&1 || { cd /; return 2; }
    "$MB/magiskboot" cpio ramdisk.cpio test >/dev/null 2>&1; r=$?
    cd / && rm -rf "$W/chk"
    case $r in 0) return 0;; 1) return 1;; *) return 2;; esac
}
state_name() { img_state "$1"; case $? in 0) echo stock;; 1) echo magisk;; *) echo unknown;; esac; }

mkdir -p "$W"
case "${1:-}" in
status)
    echo "firmware     $(getprop ro.build.display.id)"
    echo "running slot $(cur)   next boot slot $(next)"
    for s in _a _b; do echo "init_boot$s  $(state_name /dev/block/by-name/init_boot$s)"; done
    echo "ota updater  $(dumpsys package com.viwoods.settings | grep -A8 disabledComponents | grep -c libupgrade) of 3 components disabled"
    echo "hosts module $( [ -d $HOSTS_MOD ] && { [ -f $HOSTS_MOD/disable ] && echo disabled || echo enabled; } || echo absent)  hosts lines: $(wc -l < /system/etc/hosts)"
    echo "notif module $( [ -f /data/adb/modules/viwoods_notif_unblock/disable ] && echo disabled || echo enabled)"
    ;;
restore-stock)   # $2 = stock image already pushed for the running slot
    img="$2"; [ -f "$img" ] || die "no image $img"
    img_state "$img"; [ $? = 0 ] || die "$img is not a stock (unpatched) init_boot"
    dev=/dev/block/by-name/init_boot$(cur)
    [ "$(stat -c %s "$img")" -le "$(blockdev --getsize64 "$dev")" ] || die "image larger than partition"
    cp "$dev" "$W/init_boot$(cur).before-restore.img"
    dd if="$img" of="$dev" bs=1M conv=fsync 2>/dev/null || die "dd failed"
    [ "$(sha256sum < "$img" | cut -c1-64)" = "$(head -c "$(stat -c %s "$img")" "$dev" | sha256sum | cut -c1-64)" ] || die "verify failed"
    echo "init_boot$(cur) is stock again (root keeps working until the next reboot; do NOT reboot before the OTA)"
    ;;
ota-allow)
    for c in $OTA_COMPONENTS; do pm enable "$c" >/dev/null && echo "enabled $c"; done
    # Let the updater reach Viwoods without a reboot: drop the hosts bind mount for now.
    if grep -q " /system/etc/hosts " /proc/mounts; then umount -l /system/etc/hosts 2>/dev/null; fi
    echo "hosts lines now: $(wc -l < /system/etc/hosts)"
    ;;
patch-inactive)
    o=$(other)
    [ "$(next)" = "$o" ] || die "next boot slot is $(next), not $o: install the OTA first (and don't reboot)"
    dev=/dev/block/by-name/init_boot$o
    cat "$dev" > "$W/stock_init_boot$o.img"
    img_state "$W/stock_init_boot$o.img"; s=$?
    [ $s = 1 ] && { echo "init_boot$o is already patched"; exit 0; }
    [ $s = 0 ] || die "init_boot$o is not a recognisable boot image"
    cd "$MB" || die "no $MB"
    BOOTMODE=true KEEPVERITY=true KEEPFORCEENCRYPT=true PATCHVBMETAFLAG=false RECOVERYMODE=false \
        sh "$MB/boot_patch.sh" "$W/stock_init_boot$o.img" >"$W/patch.log" 2>&1 || { cat "$W/patch.log"; die "boot_patch failed"; }
    mv "$MB/new-boot.img" "$W/magisk_init_boot$o.img"
    img_state "$W/magisk_init_boot$o.img"; [ $? = 1 ] || die "patched image does not look patched"
    dd if="$W/magisk_init_boot$o.img" of="$dev" bs=1M conv=fsync 2>/dev/null || die "dd failed"
    [ "$(sha256sum < "$W/magisk_init_boot$o.img" | cut -c1-64)" = "$(head -c "$(stat -c %s "$W/magisk_init_boot$o.img")" "$dev" | sha256sum | cut -c1-64)" ] || die "verify failed"
    echo "init_boot$o patched; copies in $W"
    ;;
repatch-current)   # undo `restore-stock` if you change your mind before the OTA
    img="$2"; img_state "$img"; [ $? = 1 ] || die "$img is not Magisk-patched"
    dd if="$img" of=/dev/block/by-name/init_boot$(cur) bs=1M conv=fsync 2>/dev/null && echo "init_boot$(cur) patched again"
    ;;
lockdown)
    for c in $OTA_COMPONENTS; do pm disable "$c" >/dev/null && echo "disabled $c"; done
    [ -d $HOSTS_MOD ] && rm -f $HOSTS_MOD/disable
    echo "hosts module enabled for next boot"
    ;;
*) die "unknown command '${1:-}'";;
esac
