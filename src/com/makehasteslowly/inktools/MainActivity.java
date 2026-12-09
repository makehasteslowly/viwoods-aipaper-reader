package com.makehasteslowly.inktools;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One plain, high-contrast screen: status, notification light, auto-invert, fonts, refresh. */
public class MainActivity extends Activity {
    private static final String FONT_DIR = "/data/vendor/fonts/custom/";
    private static final String FONT_PROP = "persist.sys.custom_font";
    private static final int PICK_FONT = 1;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private boolean hasRoot;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, dp(48), pad, dp(96));
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        io.execute(() -> {
            hasRoot = Root.available();
            String current = Root.run("getprop " + FONT_PROP);
            String list = Root.run("ls " + FONT_DIR);
            main.post(() -> build(current == null ? "" : current, list == null ? "" : list));
        });
    }

    private void build(String currentFont, String fontList) {
        root.removeAllViews();
        title("Ink Tools");

        // ---- status
        header("Setup");
        status("Root (Magisk)", hasRoot, null);
        status("Accessibility service", InkAccessibilityService.instance != null,
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        status("Notification access", notificationAccess(),
                v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        boolean secure = checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
        status("Secure settings (for auto-invert)", secure, secure ? null : v -> io.execute(() -> {
            String r = Root.run("pm grant " + getPackageName() + " android.permission.WRITE_SECURE_SETTINGS");
            main.post(() -> {
                if (r == null) toastNote("Root was refused. Grant Ink Tools in Magisk \u2192 Superuser, then try again.");
                recreate();
            });
        }));

        // ---- refresh
        header("Refresh");
        note("Add the “Refresh” tile to quick settings, or flash from here.");
        button("Flash now", v -> {
            InkAccessibilityService s = InkAccessibilityService.instance;
            if (s != null) s.flash(); else toastNote("Turn on the accessibility service first.");
        });

        // ---- notification light
        header("Notification light");
        note("The charge LED keeps its normal colours (orange charging, green full). When something is waiting, it shows the light you pick below until you clear it.");
        Switch led = new Switch(this);
        led.setText("Use the LED for notifications");
        led.setTextSize(18);
        led.setChecked(Prefs.ledEnabled(this));
        led.setPadding(0, dp(8), 0, dp(8));
        led.setOnCheckedChangeListener((sw, on) -> {
            Prefs.setLedEnabled(this, on);
            LedNotificationListener.refresh(this);
        });
        root.addView(led);
        for (int k = 0; k < Prefs.KINDS.length; k++) {
            final int kind = k;
            int pat = Prefs.pattern(this, k);
            String desc = pat == 0 ? "Off" : Led.COLORS[Prefs.color(this, k)] + " \u00b7 " + Led.PATTERNS[pat];
            button(Prefs.KIND_LABELS[k] + ":  " + desc, v -> chooseLight(kind));
        }
        int mins = Prefs.blinkMinutes(this);
        button("Blink for " + mins + " min, then steady", v -> {
            String[] opts = {"2 min", "5 min", "10 min", "30 min", "60 min"};
            int[] vals = {2, 5, 10, 30, 60};
            new AlertDialog.Builder(this).setTitle("Blinking keeps the device awake. Stop blinking after:")
                    .setItems(opts, (d, i) -> { Prefs.setBlinkMinutes(this, vals[i]); LedNotificationListener.refresh(this); recreate(); })
                    .show();
        });
        note("Calls strobe while ringing (up to 3 min). Steady light costs no battery.");

        // ---- AI key
        header("AI key");
        note("Quick presses of the AI key. Default: press 3 times to turn the frontlight off or back on.");
        Switch ak = new Switch(this);
        ak.setText("Use the AI key");
        ak.setTextSize(18);
        ak.setChecked(Prefs.aiKeyEnabled(this));
        ak.setPadding(0, dp(8), 0, dp(8));
        ak.setOnCheckedChangeListener((sw, on) -> {
            Prefs.setAiKeyEnabled(this, on);
            InkAccessibilityService s2 = InkAccessibilityService.instance;
            if (s2 != null) s2.setAiKeyEnabled(on);
        });
        root.addView(ak);
        String[] counts = {"Press once", "Press twice", "Press 3 times"};
        for (int n = 1; n <= 3; n++) {
            final int presses = n;
            int act = Prefs.aiKeyAction(this, n);
            String what = act == 4 ? "Open " + appLabel(Prefs.aiKeyApp(this, n)) : AiKeyWatcher.ACTIONS[act];
            button(counts[n - 1] + ":  " + what, v ->
                    new AlertDialog.Builder(this).setTitle(counts[presses - 1])
                            .setSingleChoiceItems(AiKeyWatcher.ACTIONS, Prefs.aiKeyAction(this, presses), (d, i) -> {
                                Prefs.setAiKeyAction(this, presses, i); d.dismiss();
                                if (i == 4) pickApp(pkg -> { Prefs.setAiKeyApp(this, presses, pkg); recreate(); });
                                else recreate();
                            }).show());
        }

        // ---- auto invert
        header("Auto-invert");
        Set<String> inv = Prefs.invertApps(this);
        note(inv.isEmpty() ? "No apps chosen. Colours invert while a chosen app is in front, for apps that only have a dark theme."
                : "Inverting: " + TextUtils.join(", ", labels(inv)));
        button("Choose apps", v -> chooseInvertApps());

        // ---- fonts
        header("System font");
        note("Current: " + (currentFont.isEmpty() ? "Viwoods default" : new File(currentFont).getName())
                + "\nApps pick up a new font when they restart; reboot to change it everywhere.");
        for (String f : fontList.split("\n")) {
            if (!(f.endsWith(".ttf") || f.endsWith(".otf"))) continue;
            String path = FONT_DIR + f;
            Button fb = button((path.equals(currentFont) ? "✓ " : "") + f.replaceAll("\\.(ttf|otf)$", ""), v -> setFont(path));
            try { fb.setTypeface(Typeface.createFromFile(path)); } catch (Exception ignored) {}
        }
        LinearLayout frow = row();
        smallButton(frow, "Import .ttf", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            startActivityForResult(i, PICK_FONT);
        });
        smallButton(frow, "Viwoods default", v -> setFont(""));
        root.addView(frow);
    }

    // ---------------------------------------------------------------- actions

    private void setFont(String path) {
        io.execute(() -> {
            Root.run("setprop " + FONT_PROP + " " + (path.isEmpty() ? "''" : Root.q(path)));
            main.post(this::recreate);
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req != PICK_FONT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        io.execute(() -> {
            try {
                String name = queryName(uri).replaceAll("[^A-Za-z0-9._-]", "_");
                if (!(name.endsWith(".ttf") || name.endsWith(".otf"))) { main.post(() -> toastNote("Pick a .ttf or .otf file.")); return; }
                File tmp = new File(getCacheDir(), name);
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[65536]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                // Fonts must be readable by every app: system-owned, 644, labelled like Viwoods' own.
                Root.run("cp " + Root.q(tmp.getAbsolutePath()) + " " + FONT_DIR + " && chown system:system " + FONT_DIR + Root.q(name)
                        + " && chmod 644 " + FONT_DIR + Root.q(name) + " && restorecon " + FONT_DIR + Root.q(name));
                tmp.delete();
                main.post(this::recreate);
            } catch (Exception e) {
                main.post(() -> toastNote("Import failed: " + e.getMessage()));
            }
        });
    }

    private String queryName(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        }
        return "font.ttf";
    }

    private void chooseLight(int kind) {
        new AlertDialog.Builder(this).setTitle(Prefs.KIND_LABELS[kind] + ": pattern")
                .setSingleChoiceItems(Led.PATTERNS, Prefs.pattern(this, kind), (d, pat) -> {
                    d.dismiss();
                    if (pat == 0) { Prefs.setLight(this, kind, Prefs.color(this, kind), 0); LedNotificationListener.refresh(this); recreate(); return; }
                    new AlertDialog.Builder(this).setTitle(Prefs.KIND_LABELS[kind] + ": colour")
                            .setSingleChoiceItems(Led.COLORS, Prefs.color(this, kind), (d2, col) -> {
                                d2.dismiss();
                                Prefs.setLight(this, kind, col, pat);
                                // Preview for 4 s, then back to whatever should be showing.
                                io.execute(() -> {
                                    Led.show(col, pat);
                                    try { Thread.sleep(4000); } catch (InterruptedException ignored) {}
                                    main.post(() -> LedNotificationListener.refresh(this));
                                });
                                recreate();
                            }).show();
                }).show();
    }

    private String appLabel(String pkg) {
        if (pkg == null) return "(choose)";
        try { PackageManager pm = getPackageManager(); return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception e) { return pkg + " (not installed)"; }
    }

    private void pickApp(java.util.function.Consumer<String> done) {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        List<String[]> items = new ArrayList<>();
        for (ResolveInfo r : apps) items.add(new String[]{r.loadLabel(pm).toString(), r.activityInfo.packageName});
        Collections.sort(items, (a, z) -> a[0].compareToIgnoreCase(z[0]));
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) labels[i] = items.get(i)[0];
        new AlertDialog.Builder(this).setTitle("Open which app?")
                .setItems(labels, (d, i) -> done.accept(items.get(i)[1])).show();
    }

    private void chooseInvertApps() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        List<String[]> items = new ArrayList<>();
        for (ResolveInfo r : apps) {
            String p = r.activityInfo.packageName;
            if (p.equals(getPackageName())) continue;
            items.add(new String[]{r.loadLabel(pm).toString(), p});
        }
        Collections.sort(items, (a, z) -> a[0].compareToIgnoreCase(z[0]));
        Set<String> chosen = Prefs.invertApps(this);
        String[] labels = new String[items.size()];
        boolean[] checked = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) { labels[i] = items.get(i)[0]; checked[i] = chosen.contains(items.get(i)[1]); }
        new AlertDialog.Builder(this)
                .setTitle("Invert these apps")
                .setMultiChoiceItems(labels, checked, (d, i, on) -> { if (on) chosen.add(items.get(i)[1]); else chosen.remove(items.get(i)[1]); })
                .setPositiveButton("Save", (d, w) -> { Prefs.setInvertApps(this, chosen); recreate(); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private List<String> labels(Set<String> pkgs) {
        List<String> out = new ArrayList<>();
        PackageManager pm = getPackageManager();
        for (String p : pkgs) {
            try { out.add(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString()); }
            catch (Exception e) { out.add(p); }
        }
        Collections.sort(out);
        return out;
    }

    private boolean notificationAccess() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(new ComponentName(this, LedNotificationListener.class).flattenToString());
    }

    // ---------------------------------------------------------------- tiny UI kit (black on white, no animation)

    private void title(String s) {
        TextView t = text(s, 30, true);
        t.setPadding(0, 0, 0, dp(8));
    }

    private void header(String s) {
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2));
        lp.topMargin = dp(24);
        root.addView(line, lp);
        text(s, 22, true).setPadding(0, dp(10), 0, dp(4));
    }

    private void note(String s) { text(s, 16, false).setPadding(0, dp(2), 0, dp(8)); }
    private void toastNote(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }

    private void status(String label, boolean ok, View.OnClickListener fix) {
        LinearLayout r = row();
        TextView t = new TextView(this);
        t.setText((ok ? "✓  " : "✗  ") + label);
        t.setTextSize(17);
        t.setTextColor(Color.BLACK);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        r.addView(t);
        if (!ok && fix != null) smallButton(r, "Fix", fix);
        root.addView(r);
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.BLACK);
        if (bold) t.setTypeface(t.getTypeface(), Typeface.BOLD);
        root.addView(t);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button btn = styled(s, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        lp.topMargin = dp(6);
        root.addView(btn, lp);
        return btn;
    }

    private void smallButton(LinearLayout r, String s, View.OnClickListener l) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
        lp.setMargins(dp(3), dp(6), dp(3), 0);
        r.addView(styled(s, l), lp);
    }

    private Button styled(String s, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(s);
        btn.setAllCaps(false);
        btn.setTextSize(17);
        btn.setTextColor(Color.BLACK);
        btn.setStateListAnimator(null);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setStroke(dp(2), Color.BLACK);
        bg.setCornerRadius(dp(8));
        btn.setBackground(bg);
        btn.setGravity(Gravity.CENTER);
        btn.setOnClickListener(l);
        return btn;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
