package com.makehasteslowly.inktools;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Runs shell commands through su (Magisk). Every call blocks: never call from the UI thread. */
final class Root {
    private Root() {}

    // Viwoods ships /system/xbin as root:shell 0750, so apps cannot reach Magisk's su there.
    private static final String[] SU_PATHS = {"/debug_ramdisk/su", "/system/bin/su", "/sbin/su", "/system/xbin/su"};

    static String suPath() { return su(); }

    private static String su() {
        for (String s : SU_PATHS) if (new java.io.File(s).canExecute()) return s;
        return "su";
    }

    static String run(String cmd) {
        try {
            Process p = new ProcessBuilder(su(), "-c", cmd).redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) out.append(line).append('\n');
            }
            p.waitFor();
            android.util.Log.i("InkTools", "su rc=" + p.exitValue() + " cmd=" + cmd + " out=" + out);
            return p.exitValue() == 0 ? out.toString().trim() : null;
        } catch (Exception e) {
            android.util.Log.w("InkTools", "su failed: " + e);
            return null;
        }
    }

    static boolean available() {
        String id = run("id -u");
        return "0".equals(id);
    }

    /** Single-quote an argument for sh. */
    static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
