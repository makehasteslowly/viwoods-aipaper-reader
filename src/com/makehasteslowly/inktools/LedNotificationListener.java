package com.makehasteslowly.inktools;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** White LED while a dismissable notification from a real app is waiting; charger colours otherwise. */
public class LedNotificationListener extends NotificationListenerService {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Boolean lastOn;

    @Override public void onListenerConnected() { update(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { update(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { update(); }

    void update() {
        boolean on = false;
        if (Prefs.ledEnabled(this)) {
            try {
                for (StatusBarNotification s : getActiveNotifications()) {
                    if (counts(s)) { on = true; break; }
                }
            } catch (Exception ignored) {}
        }
        final boolean want = on;
        if (lastOn != null && lastOn == want) return;
        lastOn = want;
        io.execute(() -> {
            if (want) Led.set(true, false);
            else Led.restoreCharging(this);
        });
    }

    private boolean counts(StatusBarNotification s) {
        if (s.isOngoing() || !s.isClearable()) return false;
        String p = s.getPackageName();
        if (p.equals("android") || p.equals("com.android.systemui") || p.equals(getPackageName())) return false;
        Notification n = s.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return false;
        return (n.flags & Notification.FLAG_FOREGROUND_SERVICE) == 0;
    }

    /** Called by MainActivity after the switch changes. */
    static void refresh(android.content.Context c) {
        try {
            android.content.ComponentName cn = new android.content.ComponentName(c, LedNotificationListener.class);
            requestRebind(cn);
        } catch (Exception ignored) {}
    }
}
