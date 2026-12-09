package com.makehasteslowly.inktools;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/** Follows the app in front for auto-invert, and owns the overlay window for the e-ink flash. */
public class InkAccessibilityService extends AccessibilityService {
    static volatile InkAccessibilityService instance;
    private static final String INVERT = "accessibility_display_inversion_enabled";
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean weInverted;
    private String lastPkg = "";

    private AiKeyWatcher aiKey;

    @Override protected void onServiceConnected() {
        instance = this;
        aiKey = new AiKeyWatcher(this, this::flash);
        if (Prefs.aiKeyEnabled(this)) aiKey.start();
    }
    @Override public void onDestroy() { instance = null; if (aiKey != null) aiKey.stop(); super.onDestroy(); }

    void setAiKeyEnabled(boolean on) {
        if (aiKey == null) return;
        if (on) aiKey.start(); else aiKey.stop();
    }
    @Override public void onInterrupt() {}

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        // The shade, keyboards and our own windows are not app switches.
        if (pkg.equals(lastPkg) || pkg.equals("com.android.systemui") || pkg.equals(getPackageName())
                || pkg.startsWith("org.futo.inputmethod") || pkg.contains("inputmethod") || pkg.contains("viwoodsime")) return;
        lastPkg = pkg;
        applyInvert(Prefs.invertApps(this).contains(pkg));
    }

    private void applyInvert(boolean want) {
        try {
            boolean on = Settings.Secure.getInt(getContentResolver(), INVERT, 0) == 1;
            if (want && !on) {
                Settings.Secure.putInt(getContentResolver(), INVERT, 1);
                weInverted = true;
            } else if (!want && on && weInverted) {   // only ever undo an inversion we made
                Settings.Secure.putInt(getContentResolver(), INVERT, 0);
                weInverted = false;
            }
        } catch (SecurityException ignored) {
            // WRITE_SECURE_SETTINGS not granted yet; MainActivity shows how.
        }
    }

    /** Ghosting flush: full black, then full white, then gone. Two panel paints each (~230 ms apart). */
    void flash() {
        main.post(() -> {
            WindowManager wm = getSystemService(WindowManager.class);
            View v = new View(this);
            v.setBackgroundColor(Color.BLACK);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE);
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            lp.windowAnimations = 0;
            wm.addView(v, lp);
            main.postDelayed(() -> v.setBackgroundColor(Color.WHITE), 500);
            main.postDelayed(() -> { try { wm.removeView(v); } catch (Exception ignored) {} }, 1000);
        });
    }

    /** Close the shade, then flash once it is gone. */
    void closeShadeAndFlash() {
        performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        main.postDelayed(this::flash, 600);
    }
}
