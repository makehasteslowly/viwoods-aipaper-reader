package com.makehasteslowly.inktools;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

final class Prefs {
    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences("inktools", Context.MODE_PRIVATE);
    }

    static Set<String> invertApps(Context c) {
        return new HashSet<>(get(c).getStringSet("invert_apps", new HashSet<>()));
    }

    static void setInvertApps(Context c, Set<String> apps) {
        get(c).edit().putStringSet("invert_apps", new HashSet<>(apps)).apply();
    }

    static boolean ledEnabled(Context c) {
        return get(c).getBoolean("led_enabled", true);
    }

    static void setLedEnabled(Context c, boolean on) {
        get(c).edit().putBoolean("led_enabled", on).apply();
    }
}
