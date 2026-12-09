package com.makehasteslowly.inktools;

import android.content.Context;
import android.util.Log;
import java.lang.reflect.Method;

/**
 * Viwoods frontlight through android.os.enote.ENoteSetting (public vendor class; no permission needed).
 * Channels: 1 = cold, 2 = warm, 0..255. Methods are resolved on ENoteSetting itself because
 * getInstance() returns a subclass whose members are hidden-API blocked.
 * NEVER call anything else on this class from here: it also has doMasterClear() (factory reset).
 */
final class Frontlight {
    private Frontlight() {}

    private static Object inst;
    private static Method get, set, full;

    private static synchronized boolean init() {
        if (inst != null) return true;
        try {
            Class<?> c = Class.forName("android.os.enote.ENoteSetting");
            inst = c.getMethod("getInstance").invoke(null);
            get = c.getMethod("getBrightness", int.class);
            set = c.getMethod("setBrightness", int.class, int.class);
            full = c.getMethod("sendOneFullFrame");
            return inst != null;
        } catch (Exception e) {
            Log.w("InkTools", "ENoteSetting unavailable: " + e);
            return false;
        }
    }

    static synchronized void toggle(Context ctx) {
        if (!init()) return;
        try {
            int cold = (int) get.invoke(inst, 1), warm = (int) get.invoke(inst, 2);
            if (cold > 0 || warm > 0) {
                Prefs.get(ctx).edit().putInt("fl_cold", cold).putInt("fl_warm", warm).apply();
                set.invoke(inst, 1, 0);
                set.invoke(inst, 2, 0);
            } else {
                int c = Prefs.get(ctx).getInt("fl_cold", 25), w = Prefs.get(ctx).getInt("fl_warm", 0);
                if (c == 0 && w == 0) c = 25;
                set.invoke(inst, 1, c);
                set.invoke(inst, 2, w);
            }
        } catch (Exception e) {
            Log.w("InkTools", "frontlight: " + e);
        }
    }

    static void fullRefresh() {
        if (!init()) return;
        try { full.invoke(inst); } catch (Exception e) { Log.w("InkTools", "full refresh: " + e); }
    }
}
