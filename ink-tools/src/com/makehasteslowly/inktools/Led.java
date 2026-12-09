package com.makehasteslowly.inktools;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

/**
 * Viwoods AiPaper Reader charge LED: two GPIOs on the led_ctrl node.
 * GPIO39 ("green" in the device tree) looks green/mint, GPIO37 ("red") looks orange, both together look white-ish.
 * Charger defaults: orange while charging, green when full, off otherwise.
 * Blink patterns run as one root shell loop whose PID is kept in a file so it can be stopped.
 */
final class Led {
    static final int GREEN_GPIO = 39;
    static final int ORANGE_GPIO = 37;
    private static final String PID = "/data/local/tmp/inktools_led.pid";

    static final String[] COLORS = {"Green", "Orange", "Both (white)"};
    static final String[] PATTERNS = {"Off", "Steady", "Slow blink", "Strobe"};

    private Led() {}

    private static String pins(int color, boolean on) {
        boolean g = on && (color == 0 || color == 2), o = on && (color == 1 || color == 2);
        return "gpioset gpiochip0 " + GREEN_GPIO + "=" + (g ? 1 : 0) + " " + ORANGE_GPIO + "=" + (o ? 1 : 0);
    }

    private static String stopLoop() {
        return "[ -f " + PID + " ] && kill $(cat " + PID + ") 2>/dev/null; rm -f " + PID + "; ";
    }

    /** color: index into COLORS; pattern: index into PATTERNS. Blocks briefly; call off the UI thread. */
    static void show(int color, int pattern) {
        if (pattern == 0) { Root.run(stopLoop() + pins(color, false)); return; }
        if (pattern == 1) { Root.run(stopLoop() + pins(color, true)); return; }
        String on = pattern == 3 ? "0.12" : "0.6", off = pattern == 3 ? "0.12" : "2.4";
        String loop = "while true; do " + pins(color, true) + "; sleep " + on + "; " + pins(color, false) + "; sleep " + off + "; done";
        // Detached loop: survives this su call, recorded by PID.
        Root.run(stopLoop() + "setsid sh -c " + Root.q(loop) + " </dev/null >/dev/null 2>&1 & echo $! > " + PID);
    }

    static void set(boolean green, boolean orange) {
        Root.run(stopLoop() + "gpioset gpiochip0 " + GREEN_GPIO + "=" + (green ? 1 : 0) + " " + ORANGE_GPIO + "=" + (orange ? 1 : 0));
    }

    /** Hand the LED back to its normal charger meaning. */
    static void restoreCharging(Context c) {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int status = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        set(status == BatteryManager.BATTERY_STATUS_FULL, status == BatteryManager.BATTERY_STATUS_CHARGING);
    }
}
