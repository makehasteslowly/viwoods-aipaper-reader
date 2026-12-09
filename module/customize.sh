# FW is filled in by build_module.sh with the firmware the jar was taken from.
FW_EXPECTED="@FW@"
FW=$(getprop ro.build.display.id)
[ "$FW" = "$FW_EXPECTED" ] || abort "! This module was built for firmware $FW_EXPECTED (device has $FW)"
# Hide the stock precompiled services.* oat files so ART doesn't try to use them with the patched jar.
mkdir -p $MODPATH/system/framework/oat/arm64
for f in services.odex services.vdex services.art; do mknod $MODPATH/system/framework/oat/arm64/$f c 0 0; done
set_perm $MODPATH/system/framework/services.jar 0 0 0644
ui_print "- Patched services.jar installed for firmware $FW"
