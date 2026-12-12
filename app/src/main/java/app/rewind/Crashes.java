package app.rewind;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * Crash reports: when Rewind crashes, what happened is saved on this TV (only the newest few are kept) so it can
 * be read later on the phone &amp; computer page (About). Nothing is sent anywhere.
 */
final class Crashes {
    /** The newest reports kept; older ones are deleted. */
    static final int KEEP = 10;
    private static final int MAX_CHARS = 64 * 1024;
    private static File dir;

    private Crashes() {
    }

    /** Once, as early as possible: saves a report, then lets Android handle the crash as usual. */
    static synchronized void install(Context app) {
        if (dir != null) return;
        dir = new File(app.getFilesDir(), "crashes"); // not the cache: clearing the cache keeps them
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            // A slip in background work (a list, a picture, chat) only stops that piece of work: saved, and Rewind
            // keeps going. On the main thread, or when memory ran out, Android closes the app as usual.
            boolean background = t != android.os.Looper.getMainLooper().getThread() && e instanceof Exception;
            try {
                save(t, e, background);
            } catch (Throwable ignored) {
            }
            if (!background && before != null) before.uncaughtException(t, e);
        });
    }

    private static void save(Thread t, Throwable e, boolean keptRunning) throws Exception {
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        b.append("Time: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date(now))).append('\n')
                .append("Rewind: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
                .append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                .append("Thread: ").append(t.getName()).append(keptRunning ? " (background: Rewind kept running)" : "").append("\n\n")
                .append(Log.getStackTraceString(e));
        String text = b.length() > MAX_CHARS ? b.substring(0, MAX_CHARS) : b.toString();
        try (FileOutputStream out = new FileOutputStream(new File(dir, "crash-" + now + ".txt"))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        prune();
    }

    /** Newest first. */
    static File[] list() {
        File[] f = dir == null ? null : dir.listFiles((d, n) -> n.startsWith("crash-") && n.endsWith(".txt"));
        if (f == null) return new File[0];
        Arrays.sort(f, (a, b) -> b.getName().compareTo(a.getName()));
        return f;
    }

    private static void prune() {
        File[] f = list();
        for (int i = KEEP; i < f.length; i++) //noinspection ResultOfMethodCallIgnored
            f[i].delete();
    }

    static void clear() {
        for (File f : list()) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** The About tab's list: each report folds open; the newest first. */
    static String pageHtml() {
        File[] f = list();
        StringBuilder b = new StringBuilder();
        if (f.length == 0) return "<p class=muted style='margin:0'>" + esc(I18n.t("No crashes saved. Rewind hasn't crashed, or the reports were deleted.")) + "</p>";
        for (File x : f) {
            String text;
            try {
                text = read(x);
            } catch (Exception e) {
                continue;
            }
            String when = x.getName().substring(6, x.getName().length() - 4);
            try {
                when = new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(new Date(Long.parseLong(when)));
            } catch (NumberFormatException ignored) {
            }
            // The headline: the exception's first line.
            int at = text.indexOf("\n\n");
            String first = at < 0 ? "" : text.substring(at + 2);
            int nl = first.indexOf('\n');
            if (nl > 0) first = first.substring(0, nl);
            if (first.length() > 140) first = first.substring(0, 140) + "…";
            b.append("<details class=crash><summary><b>").append(esc(when)).append("</b> <span class=muted>")
                    .append(esc(first)).append("</span></summary><pre>").append(esc(text)).append("</pre></details>");
        }
        b.append("<div class=btns><button class=ghost onclick='clearCrashes()'>").append(esc(I18n.t("Delete crash reports"))).append("</button></div>");
        return b.toString();
    }

    /** A report's text (works on Android 7, unlike java.nio.file). */
    private static String read(File f) throws java.io.IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
