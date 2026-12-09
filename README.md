# Viwoods AiPaper Reader: unlock, root and fix

Everything I found and built for the **Viwoods AiPaper Reader** (tested on **firmware 1.5.10, Android 16**):
unlocking the bootloader, root with Magisk, and what that makes possible.

> ⚠️ **Unlocking the bootloader wipes your device.** Patching system files can
> bootloop it. Read the whole guide, make backups, and continue at your own risk.
> No warranty. Not affiliated with Viwoods.

## What you get

| | Needs root? |
|---|---|
| [**Notifications that actually work**](#the-problem) (Viwoods blocks almost all apps) | yes |
| [**Viwoods/China tracking blocked**, plus optional ad blocking and debloat](#privacy-cut-off-viwoods--china-data-flows-privacy) | yes |
| [**Charge LED as a notification light**](#ink-tools-app) (steady / blink / strobe per type) | yes |
| [**AI key remapping**](#ink-tools-app) (e.g. 1 press = open an app, 3 presses = frontlight) | yes |
| [**Any font system-wide**](#ink-tools-app) | yes |
| [**Auto-invert** for dark-only apps](#ink-tools-app) | no* |
| [**KOReader e-ink refresh**](#koreader) | no |
| [**Android navigation buttons**](#android-navigation-buttons-no-patch-needed) | no |
| [Keeping root across firmware updates](#updating-firmware) | yes |

\*needs a one-time `pm grant` over adb.

**Why unlock at all?** Viwoods:
- hard-codes a notification allowlist into the Android framework
- ships a restricted ADB
- has its stock apps talk to Viwoods/Wisky servers and Chinese SDKs

None of that can be changed in Settings. Root needs an unlocked bootloader, and the
AiPaper Reader's bootloader *can* be unlocked.

---

## The problem

Viwoods firmware adds a hard-coded allowlist to the Android framework
(`/system/framework/services.jar`, `NotificationManagerService.enqueueNotificationInternal`):

```java
if (!ALLOWED_PKGS.contains(pkg)) {          // ALLOWED_PKGS = {"com.android.dialer", "com.android.mms"}
    Slog.i(TAG, "eink project,Blocked notification from package: " + pkg);
    return false;
}
```

(Google Play Services and Digital Wellbeing are also let through.) Every other app's
notifications are thrown away before notification listeners ever see them.
**No setting, property, appops value or Do Not Disturb option changes this.**

Check whether your device is affected:

```bash
adb logcat -c
adb shell cmd notification post -t Test test 'hello'
adb logcat -d -s NotificationService:* | grep -i "eink project"
# "eink project,Blocked notification from package: com.android.shell"  → affected
```

## The fix

1. Unlock the bootloader.
2. Root with Magisk.
3. Patch **your own** `services.jar` so that one branch always takes the "allowed" path.
4. Install it as a Magisk module, which keeps the patch systemless and removable.

This repo has **no Viwoods binaries**. You patch the jar pulled from your own device.

| File | Purpose |
|---|---|
| `patch_services.py` | Finds the allowlist check, rewrites `if-nez → goto/16`, fixes dex checksums, rebuilds the jar |
| `build_module.sh` | Wraps the patched jar into a Magisk module locked to your firmware version |
| `module/` | Magisk module template |
| `privacy/` | Optional: hosts module that blocks Viwoods/China endpoints, plus a reversible debloat script |
| `fw-update/` | Keep root and the patch across a Viwoods firmware update |
| `ink-tools/` | Ink Tools app: LED notification light, AI key, fonts, auto-invert (APK in [Releases](../../releases)) |

### Requirements

- `adb` and `fastboot` (Android platform-tools)
- Android SDK **build-tools** (`dexdump`, `zipalign`)
- Python 3
- [Magisk](https://github.com/topjohnwu/Magisk/releases) (tested with v31.1)
- A USB-C cable that carries data

---

## Step by step

### 0. Viwoods restricted ADB

Viwoods ships a modified `adbd`. Until it's unlocked, every shell command returns
`error: not support command`. The community *viwoods-unlock* script (XDA) unlocks it by
setting `persist.wisky.hold_enable_adb`. **You have to do this again after every wipe.**

### 1. Back up

The bootloader unlock **wipes userdata**. Export your notes and documents, and copy
internal storage (`adb pull /sdcard`). If your firmware ships with root (`su`), also dump
your partitions and app data so you can recover:

```bash
adb exec-out "su 0 sh -c 'cat /dev/block/by-name/init_boot_a'" > init_boot_a.img   # repeat per partition
adb exec-out "su 0 sh -c 'tar -cf - -C / data/data'" > data_data.tar
```

Compare `sha256sum` on the device with your copy. Partitions that are mounted read-write
(e.g. `nvcfg`) can change while you read them, so dump them again if they don't match.

**At minimum, keep the stock `init_boot` for your active slot.** It's your way back.

### 2. Unlock the bootloader

```bash
adb reboot bootloader
fastboot flashing get_unlock_ability   # must say: unlock_ability is true
fastboot flashing unlock               # → now PRESS / HOLD VOLUME UP on the device
fastboot reboot bootloader
fastboot getvar unlocked               # must say: unlocked: yes   (and secure: no)
```

> 🔑 **The trap:** `fastboot flashing unlock` prints **OKAY even if you didn't
> confirm on the device**, and nothing changes. **Always check `getvar unlocked` after
> rebooting to the bootloader.** Flashing Magisk onto a bootloader that's still locked
> causes an AVB failure and bootloop.

Boot Android. The first boot wipes the device, and verified boot then reports `orange`.

### 3. Root with Magisk

Patch the **stock `init_boot`** for your active slot (`fastboot getvar current-slot`),
either in the Magisk app (*Install → Select and Patch a File*) or from the command line on
the device using the files in the APK (`lib/arm64-v8a/lib*.so` renamed to `magiskboot`,
`magiskinit`, `magisk`, `init-ld`, `magiskpolicy`, `busybox`, plus
`assets/boot_patch.sh` and `assets/util_functions.sh`):

```bash
# inside /data/local/tmp/mp on the device, as root
export BOOTMODE=true KEEPVERITY=true KEEPFORCEENCRYPT=true PATCHVBMETAFLAG=false
sh boot_patch.sh /data/local/tmp/mp/init_boot_a.img     # → new-boot.img
```

```bash
adb pull /data/local/tmp/mp/new-boot.img magisk_init_boot.img
adb reboot bootloader
fastboot flash init_boot_a magisk_init_boot.img
fastboot reboot
adb shell ps -A | grep magiskd      # Magisk daemon running
```

**Root for `adb shell`:** Magisk 31 silently rejects `su` from ADB (logcat:
`Magisk: su: request rejected (2000)`), with no prompt. Grant it in the Magisk app under
**Superuser → + → Shell (com.android.shell) ☑**. Then check: `adb shell su -c id` → `uid=0(root)`.

If the Magisk app asks for *additional setup*, let it finish. Alternatively, copy the same
binaries and `util_functions.sh` into `/data/adb/magisk/` (owner root, mode 755).

### 4. Patch services.jar

```bash
adb pull /system/framework/services.jar
python3 patch_services.py services.jar services.patched.jar
zipalign -f -p 4 services.patched.jar services.aligned.jar
```

Example output (firmware 1.5.10):

```
[classes2.dex] found: 2a55b6: 3902 1700   |0051: if-nez v2, 0068 // +0017
[classes2.dex] patched at 0x2a55b6 -> goto/16 +0x17
```

The script:
- finds the `"eink project,Blocked…"` string inside `enqueueNotificationInternal`
- finds the `if-nez` right after `ALLOWED_PKGS.contains()`
- replaces it with `goto/16` to the same target, which is the same size, so nothing else moves
- recomputes the dex SHA-1 and adler32 header fields
- keeps the dex entries *stored* (uncompressed) when it rebuilds the jar

It refuses to run on a jar that is already patched or has an unrecognized layout.

**Manual check:**
`dexdump -d classes2.dex | grep -B12 'eink project,Blocked'` should show the
`goto/16` where the `if-nez` was.

### 5. Build and install the module

```bash
FW=$(adb shell getprop ro.build.display.id | tr -d '\r')
./build_module.sh services.aligned.jar "$FW"
adb push viwoods_notif_unblock-$FW.zip /data/local/tmp/
adb shell su -c "magisk --install-module /data/local/tmp/viwoods_notif_unblock-$FW.zip"
adb reboot
```

The module:
- replaces `services.jar` systemlessly
- hides the stock precompiled `oat/arm64/services.{odex,vdex,art}` (with `mknod c 0 0`), because they no longer match the patched jar
- refuses to install on a firmware version other than the one the jar came from

### 6. Verify

```bash
adb shell cmd notification post -t Test test 'Notifications work!'
adb shell dumpsys notification --noredact | grep 'pkg=com.android.shell'   # record present
adb logcat -d -s NotificationService:* | grep -i "eink project"           # nothing
```

Reinstalled apps still need the notification permission (Android 13+ asks for it).

---

## Privacy: cut off Viwoods / China data flows (`privacy/`)

Reading the strings in the Viwoods system apps and the framework turns up these endpoints:

| Where | Endpoints |
|---|---|
| Viwoods cloud (Settings, AI, store, transfer, share, framework) | `api.viwoods.com`, `my.viwoods.com`, `sg.viwoods.com`, `apitest/mytest.viwoods.com` |
| Wisky (Viwoods' parent company, China) | `api.wisky.com.cn`, `apisz.wisky.com.cn` |
| DCloud uni-app analytics (in LAN Transfer) | `hac1/has1/cdn/….dcloud.net.cn` |
| Tencent / Amap maps SDKs (in LAN Transfer) | `map.qq.com`, `apis.map.qq.com`, `webapi.amap.com`, `at.alicdn.com` |
| Baidu Pan (in Files) | `pan.baidu.com`, `openapi.baidu.com`, `d.pcs.baidu.com` |

**1. Hosts module.** It blocks all of the above at the DNS level, so the apps you keep can't reach them either. Settings, Files and Reader keep working offline.

```bash
cd privacy && ./build_hosts_module.sh            # Viwoods/China endpoints only
# or: ./build_hosts_module.sh --with-ads         # also merge StevenBlack ads+malware (~80k domains)
adb push viwoods_privacy_hosts.zip /data/local/tmp/
adb shell "su -c 'magisk --install-module /data/local/tmp/viwoods_privacy_hosts.zip'"
adb reboot
adb shell ping -c1 api.viwoods.com     # → 127.0.0.1
```

This replaces `/system/etc/hosts`, so don't combine it with Magisk's *Systemless hosts* or AdAway.
If you use one of those, add the entries from `privacy/module/system/etc/hosts` to it instead.

**2. Debloat.** It removes the cloud and Chinese-vendor apps for user 0: Tencent WeRead, JD Read, Viwoods AI, Store, Transfer, LAN Transfer, Share, ScreenCast, Repository, the Pinyin/Japanese/Korean keyboards (all three have internet access), MediaTek test tools, and the preinstalled Facebook Messenger and New York Times apps.

```bash
./privacy/debloat.sh            # remove
./privacy/debloat.sh restore    # undo
```

**3. Stop the "System Upgrade Service" (needs adb root).** `pm disable` on these is refused for the
shell user, so do it as root. `fw-update.sh` turns them back on for an update and off afterwards.

```bash
for c in downloader.DownLoadService3 receiver.AutoServiceReceiver receiver.OtaPromptRecoveryReceiver; do
  adb shell "su -c 'pm disable com.viwoods.settings/com.wisky.libupgrade.$c'"
done
```

**Keep** `com.viwoods.settings`, `com.viwoods.refresh.service` (e-ink refresh) and the default
Latin keyboard `com.viwoods.viwoodsime.latin` (it has no internet permission).

**What you lose:** Viwoods account and cloud sync, Viwoods AI, the Viwoods store and **OTA updates**. Blocked OTAs also protect the notification patch.
If you replace the Viwoods launcher (e.g. with inkOS), keep the Viwoods launcher installed as a fallback. The hosts module stops it from phoning home.

## Android navigation buttons (no patch needed)

Viwoods' own apps hide the navigation bar (like a full-screen app), and Viwoods' bottom-swipe gesture
gets in the way of Android's "swipe to reveal the bar". Two stock Android settings bring
back ◁ ○ □ everywhere except the home screen:

```bash
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton
adb shell settings put secure nav_bar_force_visible 1     # show the bar even when an app asks to hide it
```

Revert with `...navbar.gestural` and `nav_bar_force_visible 0`. Recents opens Viwoods' task switcher,
so keep the Viwoods launcher installed even if you use another home app. No root needed for this part.

## Ink Tools app

A small app for the things Viwoods' Settings can't do. Source is in [`ink-tools/`](ink-tools);
the APK is attached to [Releases](../../releases). Root (Magisk) is needed for the LED, the
AI key and fonts.

After installing, open it and tap **Fix** on each setup line:
- grant root in the Magisk prompt
- turn on the accessibility service and notification access
- tap Secure settings

| Feature | How it works |
|---|---|
| **Notification light** | The charge LED is two GPIOs on the `led_ctrl` node: GPIO39 (green) and GPIO37 (orange); both together look white. Ink Tools drives them with `gpioset`. Each type (ringing call, message/email/missed call, other) gets a colour and a pattern: steady, slow blink or strobe. With nothing waiting, the LED goes back to the charger colours (orange charging, green full). Blinking keeps the CPU awake, so it settles to steady after a set time. |
| **AI key** | The AI key is input device `AI KEY` → `KEY_F1`. Ink Tools counts quick presses (1, 2 or 3) and runs an action: toggle frontlight, full refresh, flash, or open an app. Viwoods' own system setting `CustomAiKey` launches its app on *every* press, so Ink Tools sets it to `none` while it owns the key and saves the old value. |
| **System font** | The framework's `Typeface.create` reads `persist.sys.custom_font`, the full path of a TTF in `/data/vendor/fonts/custom/` (system:system, 644, label `custom_font_data_file`). Ink Tools imports any `.ttf`/`.otf` and switches between them. Apps pick the font up when they restart. |
| **Auto-invert** | Turns on Android's colour inversion only while an app you chose is in front. It never undoes an inversion you turned on yourself. |
| **Flash** | A full-screen black-then-white overlay to clear ghosting. Viwoods' pull-down panel also has its own Refresh button. |

**Frontlight from code:** `android.os.enote.ENoteSetting.getBrightness(1 cold | 2 warm)` and
`setBrightness(channel, 0..255)` are callable from any app. **Don't** call anything else on that class
blindly: it also has `doMasterClear()` (factory reset), `reboot()` and `powerOff()`.

**Root from apps:** Magisk puts `su` in `/system/xbin`, but Viwoods ships that directory as
`root:shell 0750`, so apps can't run it there and root apps fail silently. Use `/debug_ramdisk/su`.

Build it yourself with `ink-tools/build.sh` (plain SDK tools, no Gradle). It uses the debug key by
default; `RELEASE=1` signs with your own keystore.

## KOReader

The panel is driven by a software TCON in the Viwoods framework. Partial updates happen
automatically; full ghost-clearing refreshes come from
`android.os.enote.ENoteSetting.sendOneFullFrame()`, which works from any app without permissions.
I wrote a KOReader driver that uses it, tested on the device:
**[koreader/android-luajit-launcher#637](https://github.com/koreader/android-luajit-launcher/pull/637)**.
Until it's merged and released, stock KOReader treats the device as a normal tablet.

## What doesn't work (so you don't have to try)

- **GPS:** the MT6789 GNSS stack runs and the antenna amplifier pin switches on during a session,
  but every satellite comes in at 0 dB-Hz, even by a window. That points to no antenna, not a software block.
- **Fingerprint swipe gestures:** the Goodix sensor is on the power button. Its navigation code exists,
  but Viwoods never enables navigation mode, and the sensor sleeps while the device is unlocked.
  Light taps can't be detected. Use the AI key instead.
- **Viwoods AI:** needs the Viwoods cloud, which the privacy module blocks. Map the AI key to another app instead.
- **Third-party quick-settings tiles:** Viwoods replaces Android's quick settings with its own panel.

## Updating firmware

A Viwoods OTA installs to the other A/B slot with a stock `init_boot`, so you'd lose root and the
patch. `fw-update/fw-update.sh` keeps root by patching the new slot **before** you reboot into it
(the same idea as Magisk's *Install to inactive slot*). Your data is kept.

1. **Wait** until others confirm the new firmware is fine. **Back up** (Step 1).
2. Check where you are: `./fw-update/fw-update.sh status`
3. `./fw-update/fw-update.sh prepare <stock init_boot of the running slot>`:
   - Writes your stock `init_boot` back to the running slot, because incremental OTAs check it. Root keeps working until you reboot.
   - Re-enables the updater.
   - Lifts the hosts block for this boot.
4. Install the update in **Viwoods Settings**. When it finishes, **don't restart**.
5. `./fw-update/fw-update.sh after-ota`:
   - Dumps the new slot's `init_boot`, Magisk-patches it on the device and writes it back.
   - Saves stock and patched copies under `fw-update/images-*`.
6. `adb reboot`. The firmware guard disables the old notification module on the new firmware, so it boots clean.
7. `./fw-update/fw-update.sh finish`:
   - Pulls the new `services.jar`, patches it and builds and installs the module for the new firmware.
   - Turns the updater off and the hosts module back on.

   Then reboot and verify (Step 6).

The script refuses to patch unless the device is set to boot the other slot, and it only ever writes `init_boot`.
If you change your mind after `prepare`, run `./fw-update/fw-update.sh undo <your patched init_boot>`.

**Fallback (the update rebooted on its own):** you're on the new firmware without root. Get the new
`init_boot` from the OTA package (`payload-dumper-go -p init_boot payload.bin`) and do Steps 3–5 by hand.
**Never** flash images or modules built for another firmware version.

## Recovery

| Situation | Fix |
|---|---|
| Patch misbehaves | Remove the module in the Magisk app, or `adb shell su -c "magisk --remove-modules"` |
| Bootloop after installing the module | Boot to Android safe mode (hold **Vol Down** during boot), which disables Magisk modules; or flash stock init_boot |
| Bootloop, fastboot still works | `fastboot flash init_boot_a <stock init_boot_a.img>` |
| Only preloader / BROM | [mtkclient](https://github.com/bkerler/mtkclient) (MediaTek); restore from your partition dumps |

## Notes

- **Firmware guard:** the module installs `/data/adb/post-fs-data.d/viwoods_notif_unblock_guard.sh`.
  It runs before Magisk loads modules, and if the firmware differs from the one the jar was built for,
  it disables the module (logged in `/data/adb/modules/viwoods_notif_unblock/guard.log`).
  After an update you therefore boot **unpatched instead of bootlooping**. Uninstalling the module removes the guard.
- **Performance:** with the stock odex hidden, `system_server` runs `services.jar` via JIT,
  which may be slightly slower.
- **Other Viwoods models:** probably the same mechanism. Check the logcat for the
  `eink project` message. `patch_services.py` finds the branch by pattern rather than by a
  fixed offset.

## License

MIT. See [LICENSE](LICENSE). Not affiliated with Viwoods.
