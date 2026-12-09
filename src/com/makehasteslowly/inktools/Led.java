package com.makehasteslowly.inktools;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

/**
 * Viwoods AiPaper Reader charge LED: the led_ctrl driver's "green" pin (GPIO39) lights white,
 * its "red" pin (GPIO37) lights orange. Both are plain GPIOs; root drives them with gpioset.
 */
final class Led {
    static final int WHITE_GPIO = 39;
    static final int ORANGE_GPIO = 37;

    private Led() {}

    static void set(boolean white, boolean orange) {
        Root.run("gpioset gpiochip0 " + WHITE_GPIO + "=" + (white ? 1 : 0) + " " + ORANGE_GPIO + "=" + (orange ? 1 : 0));
    }

    /** What the charger would show: orange while charging, white when full on power, off otherwise. */
    static void restoreCharging(Context c) {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int status = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL;
        set(full, charging);
    }
}
