#!/system/bin/sh
# viwoods_notif_unblock firmware guard (installed by the module, removed on uninstall)
MOD=/data/adb/modules/viwoods_notif_unblock
EXPECTED="@FW@"
[ -d "$MOD" ] || exit 0
FW=$(getprop ro.build.display.id)
if [ "$FW" != "$EXPECTED" ] && [ ! -f "$MOD/disable" ]; then
  touch "$MOD/disable"
  echo "$(date) firmware $FW != $EXPECTED: module disabled" >> "$MOD/guard.log"
fi
