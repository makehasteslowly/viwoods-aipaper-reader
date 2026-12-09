package com.makehasteslowly.inktools;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Picks the most important waiting notification (ringing call > message > other) and shows that kind's
 * colour and pattern. With nothing waiting, the LED goes back to the charger colours.
 * Blinking needs the CPU awake, so a wake lock is held for at most N minutes, then the light turns steady.
 */
public class LedNotificationListener extends NotificationListenerService {
    private static final int NONE = -1;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private String shown = "";
    private final Runnable settle = this::settleToSteady;

    static volatile LedNotificationListener instance;

    @Override public void onListenerConnected() { instance = this; update(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { update(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { update(); }
    @Override public void onListenerDisconnected() { instance = null; release(); io.execute(() -> Led.restoreCharging(this)); }

    void update() {
        int kind = NONE;
        if (Prefs.ledEnabled(this)) {
            try {
                for (StatusBarNotification s : getActiveNotifications()) {
                    int k = kindOf(s);
                    if (k != NONE && (kind == NONE || k < kind) && Prefs.pattern(this, k) != 0) kind = k;
                }
            } catch (Exception ignored) {}
        }
        int color = kind == NONE ? 0 : Prefs.color(this, kind);
        int pattern = kind == NONE ? 0 : Prefs.pattern(this, kind);
        String key = kind + ":" + color + ":" + pattern;
        if (key.equals(shown)) return;
        shown = key;
        main.removeCallbacks(settle);
        release();
        if (kind == NONE) { io.execute(() -> Led.restoreCharging(this)); return; }
        if (pattern >= 2) {
            long ms = kind == 0 ? 3 * 60_000L : Prefs.blinkMinutes(this) * 60_000L;
            wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "inktools:led");
            wake.acquire(ms + 5_000);
            main.postDelayed(settle, ms);
        }
        final int c = color, p = pattern;
        io.execute(() -> Led.show(c, p));
    }

    private void settleToSteady() {
        String[] parts = shown.split(":");
        if (parts.length != 3 || parts[0].equals(String.valueOf(NONE))) return;
        int color = Integer.parseInt(parts[1]);
        shown = parts[0] + ":" + color + ":1";
        io.execute(() -> { Led.show(color, 1); main.post(this::release); });
    }

    private void release() {
        if (wake != null && wake.isHeld()) wake.release();
        wake = null;
    }

    /** 0 = ringing call, 1 = message/email/missed call, 2 = other, NONE = ignore. */
    private int kindOf(StatusBarNotification s) {
        Notification n = s.getNotification();
        String p = s.getPackageName();
        if (p.equals("android") || p.equals("com.android.systemui") || p.equals(getPackageName())) return NONE;
        String cat = n.category == null ? "" : n.category;
        if (cat.equals(Notification.CATEGORY_CALL)) {
            boolean ringing = n.fullScreenIntent != null || (n.flags & Notification.FLAG_INSISTENT) != 0;
            return ringing ? 0 : NONE;   // an ongoing call in progress is not an alert
        }
        if (s.isOngoing() || !s.isClearable()) return NONE;
        if ((n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_FOREGROUND_SERVICE)) != 0) return NONE;
        if (cat.equals(Notification.CATEGORY_MESSAGE) || cat.equals(Notification.CATEGORY_EMAIL)
                || cat.equals(Notification.CATEGORY_MISSED_CALL)) return 1;
        return 2;
    }

    /** Called by MainActivity after a setting changes. */
    static void refresh(Context c) {
        LedNotificationListener l = instance;
        if (l != null) { l.main.post(() -> { l.shown = ""; l.update(); }); return; }
        try { requestRebind(new ComponentName(c, LedNotificationListener.class)); } catch (Exception ignored) {}
    }
}
