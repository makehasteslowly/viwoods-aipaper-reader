package com.makehasteslowly.inktools;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

/**
 * Listens to the Viwoods "AI KEY" input device (KEY_F1) through a root getevent process
 * and counts quick presses: 1, 2 or 3 presses within the window trigger an action.
 * getevent only reads; the key still reaches Android as before.
 */
final class AiKeyWatcher {
    private static final String TAG = "InkTools";
    private static final long WINDOW_MS = 450;   // max gap between presses of one gesture

    static final String[] ACTIONS = {"Nothing", "Toggle frontlight", "Full refresh", "Flash (overlay)", "Open app"};

    private final Context ctx;
    private final Runnable flash;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private Process proc;
    private int presses;
    private final Runnable fire = this::fire;

    AiKeyWatcher(Context ctx, Runnable flash) { this.ctx = ctx; this.flash = flash; }

    void start() {
        if (running) return;
        running = true;
        Thread t = new Thread(this::loop, "aikey");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        running = false;
        if (proc != null) proc.destroy();
    }

    private static String findDevice() {
        // /proc/bus/input/devices: N: Name="AI KEY" ... H: Handlers=eventX
        String dev = Root.run("awk '/^N: Name=\"AI KEY\"/{f=1} f&&/^H:/{if(match($0,/event[0-9]+/)){print substr($0,RSTART,RLENGTH)}; exit}' /proc/bus/input/devices");
        return dev == null || dev.isEmpty() ? null : "/dev/input/" + dev.trim();
    }

    private void loop() {
        // Viwoods launches system setting CustomAiKey's app on EVERY press, which breaks counting.
        // Ink Tools owns the key while enabled; "Open app" replaces that setting.
        String cur = Root.run("settings get system CustomAiKey");
        if (cur != null && !cur.equals("none")) {
            Prefs.get(ctx).edit().putString("viwoods_custom_ai_key", cur).apply();
            Root.run("settings put system CustomAiKey none");
        }
        while (running) {
            String dev = findDevice();
            if (dev == null) { sleep(30_000); continue; }
            try {
                proc = new ProcessBuilder(Root.suPath(), "-c", "exec getevent -lq " + dev).redirectErrorStream(true).start();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                    String line;
                    while (running && (line = r.readLine()) != null) {
                        if (line.contains("KEY_F1") && line.contains("DOWN")) main.post(this::press);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "aikey: " + e);
            }
            if (running) sleep(3_000);   // su refused or getevent died: retry
        }
    }

    private void press() {
        presses++;
        main.removeCallbacks(fire);
        if (presses >= 3) fire(); else main.postDelayed(fire, WINDOW_MS);
    }

    private void fire() {
        int n = Math.min(presses, 3);
        presses = 0;
        int action = Prefs.aiKeyAction(ctx, n);
        Log.i(TAG, "aikey x" + n + " -> " + ACTIONS[action]);
        switch (action) {
            case 1: new Thread(() -> Frontlight.toggle(ctx)).start(); break;
            case 2: Frontlight.fullRefresh(); break;
            case 3: flash.run(); break;
            case 4: openApp(Prefs.aiKeyApp(ctx, n)); break;
            default: break;
        }
    }

    private void openApp(String pkg) {
        if (pkg == null) return;
        android.content.Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { Log.w(TAG, "aikey: no launcher for " + pkg); return; }
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { ctx.startActivity(i); } catch (Exception e) { Log.w(TAG, "aikey: open " + pkg + ": " + e); }
    }

    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }
}
