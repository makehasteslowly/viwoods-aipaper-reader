package com.makehasteslowly.inktools;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

final class Prefs {
    private Prefs() {}

    /** Light kinds, highest priority first. */
    static final String[] KINDS = {"call", "msg", "other"};
    static final String[] KIND_LABELS = {"Incoming calls", "Messages, email, missed calls", "Other notifications"};
    private static final int[] DEF_COLOR = {2, 0, 0};    // both, green, green
    private static final int[] DEF_PATTERN = {3, 2, 1};  // strobe, slow blink, steady

    static SharedPreferences get(Context c) { return c.getSharedPreferences("inktools", Context.MODE_PRIVATE); }

    static Set<String> invertApps(Context c) { return new HashSet<>(get(c).getStringSet("invert_apps", new HashSet<>())); }
    static void setInvertApps(Context c, Set<String> apps) { get(c).edit().putStringSet("invert_apps", new HashSet<>(apps)).apply(); }

    static boolean ledEnabled(Context c) { return get(c).getBoolean("led_enabled", true); }
    static void setLedEnabled(Context c, boolean on) { get(c).edit().putBoolean("led_enabled", on).apply(); }

    static int color(Context c, int kind) { return get(c).getInt("color_" + KINDS[kind], DEF_COLOR[kind]); }
    static int pattern(Context c, int kind) { return get(c).getInt("pattern_" + KINDS[kind], DEF_PATTERN[kind]); }
    static void setLight(Context c, int kind, int color, int pattern) {
        get(c).edit().putInt("color_" + KINDS[kind], color).putInt("pattern_" + KINDS[kind], pattern).apply();
    }

    /** AI key: action index (AiKeyWatcher.ACTIONS) for 1, 2 or 3 quick presses. Default: x3 toggles the frontlight. */
    static int aiKeyAction(Context c, int presses) {
        return get(c).getInt("aikey_" + presses, presses == 3 ? 1 : presses == 1 ? 4 : 0);
    }
    /** Package opened by the "Open app" action for this press count (default for one press: Claude). */
    static String aiKeyApp(Context c, int presses) {
        return get(c).getString("aikey_app_" + presses, presses == 1 ? "com.anthropic.claude" : null);
    }
    static void setAiKeyApp(Context c, int presses, String pkg) { get(c).edit().putString("aikey_app_" + presses, pkg).apply(); }
    static void setAiKeyAction(Context c, int presses, int action) { get(c).edit().putInt("aikey_" + presses, action).apply(); }
    static boolean aiKeyEnabled(Context c) { return get(c).getBoolean("aikey_enabled", true); }
    static void setAiKeyEnabled(Context c, boolean on) { get(c).edit().putBoolean("aikey_enabled", on).apply(); }

    /** Minutes a blink keeps the CPU awake before settling to steady (saves battery while asleep). */
    static int blinkMinutes(Context c) { return get(c).getInt("blink_minutes", 10); }
    static void setBlinkMinutes(Context c, int m) { get(c).edit().putInt("blink_minutes", m).apply(); }
}
