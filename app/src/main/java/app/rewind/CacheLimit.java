package app.rewind;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps the cache folder (pictures, emotes, emote lists, hype maps, web pages) under the size chosen in
 * Settings → History & storage → Storage. When it's over, the oldest files go first, down to 90% of the limit.
 */
final class CacheLimit {
    static final int[] SIZES_MB = {100, 250, 500, 1000};
    /** The default, when the TV has room: otherwise the biggest size that's at most a quarter of the free space. */
    private static final int DEFAULT_MB = 500;
    /** How often it looks, at most (it's a quick walk over a few hundred files). */
    private static final long EVERY_MS = 30 * 60_000L;
    private static volatile long lastRun;
    private static final AtomicBoolean running = new AtomicBoolean();

    private CacheLimit() {
    }

    private static SharedPreferences prefs() {
        return Provider.app.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static int maxMb() {
        int chosen = prefs().getInt("cacheMaxMb", 0);
        return chosen > 0 ? chosen : defaultMb();
    }

    /** Not saved, so it follows the free space: a TV that fills up gets a smaller cache by itself. */
    private static volatile int defaultMb;
    private static volatile long defaultAt;

    static int defaultMb() {
        long now = System.currentTimeMillis();
        if (defaultMb > 0 && now - defaultAt < 10 * 60_000L) return defaultMb; // worked out again now and then
        defaultMb = workOutDefault();
        defaultAt = now;
        return defaultMb;
    }

    /** The cache's size when it was last measured (by a trim, in the background), so working out the default stays quick. */
    private static volatile long lastTotal;

    private static int workOutDefault() {
        File dir = Provider.app.getCacheDir();
        long room = (dir.getUsableSpace() + lastTotal) / 4; // what the cache holds counts as room too
        for (int i = SIZES_MB.length - 1; i >= 0; i--) {
            if (SIZES_MB[i] <= DEFAULT_MB && SIZES_MB[i] * (1L << 20) <= room) return SIZES_MB[i];
        }
        return SIZES_MB[0];
    }

    static void setMaxMb(int mb) {
        // Picking the default size keeps it automatic (it follows the free space from then on).
        prefs().edit().putInt("cacheMaxMb", mb == defaultMb() ? 0 : mb).apply();
        SIZE.forget();
        trim(true, true);
    }

    /**
     * The whole cache's size, for History &amp; storage: measured again only after it was cleared or trimmed, the limit
     * changed, or a minute on (pictures keep coming in), not each time the section is drawn. Not on the main thread.
     */
    private static final Cached<Long> SIZE = new Cached<>(60_000);

    static long size() {
        try {
            return SIZE.get(() -> bytesIn(Provider.app.getCacheDir()));
        } catch (java.io.IOException never) { // the walk throws none
            return 0;
        }
    }

    static String label(int mb) {
        return mb >= 1000 ? (mb / 1000) + " GB" : mb + " MB";
    }

    /** The pictures' own cache (it keeps itself to this, oldest first): a fifth of the limit, at most 24 MB. */
    static long httpBytes() {
        return Math.min(24L << 20, (maxMb() * (1L << 20)) / 5);
    }

    /**
     * Trims in the background. {@code force}: now, not only once in a while. {@code web}: the web pages' cache
     * may be cleared too if the rest isn't enough (only when nothing's playing: at start-up or from Settings).
     */
    static void trim(boolean force, boolean web) {
        long now = System.currentTimeMillis();
        if (Provider.app == null || (!force && now - lastRun < EVERY_MS)) return;
        if (!running.compareAndSet(false, true)) return;
        lastRun = now;
        new Thread(() -> {
            try {
                trimNow(web);
            } finally {
                running.set(false);
            }
        }, "cache-trim").start();
    }

    /**
     * A whole file's bytes, {@code most} at the most (a longer file is cut there). One reader for the small files the
     * app keeps: lists, saved stats, maps.
     */
    static byte[] read(File f, int most) throws java.io.IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[(int) Math.max(0, Math.min(f.length(), most))];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return n == b.length ? b : java.util.Arrays.copyOf(b, n);
        }
    }

    /**
     * The files, oldest first, each one's date read once: files are saved and touched while sorting (chats save
     * pictures), and a date that changed mid-sort broke the sort ("Comparison method violates its general
     * contract!"), which closed Sidestream.
     */
    static File[] oldestFirst(File[] files) {
        int n = files.length;
        long[] when = new long[n];
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            when[i] = files[i].lastModified();
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Long.compare(when[a], when[b]));
        File[] out = new File[n];
        for (int i = 0; i < n; i++) out[i] = files[order[i]];
        return out;
    }

    /** Keeps the newest {@code keep} files in {@code dir}; the older ones go. */
    static void keepNewest(File dir, int keep) {
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null || fs.length <= keep) return;
        File[] old = oldestFirst(fs);
        for (int i = 0; i < old.length - keep; i++) //noinspection ResultOfMethodCallIgnored
            old[i].delete();
    }

    private static void trimNow(boolean allowWeb) {
        File dir = Provider.app.getCacheDir();
        int measured = SIZE.stamp(); // a clear while this measures makes the total too old to keep
        long max = maxMb() * (1L << 20);
        File webDir = new File(dir, "WebView"), httpDir = new File(dir, "http");
        long web = bytesIn(webDir), http = bytesIn(httpDir);
        List<File> files = new ArrayList<>();
        File[] top = dir.listFiles();
        if (top != null) for (File f : top) if (!f.equals(webDir) && !f.equals(httpDir)) collect(f, files);
        long total = web + http;
        for (File f : files) total += f.length();
        lastTotal = total;
        SIZE.put(total, measured); // measured anyway: History & storage needn't walk it again
        if (total <= max) return;
        long keep = max / 10 * 9;
        for (File f : oldestFirst(files.toArray(new File[0]))) {
            if (total <= keep) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
        lastTotal = total;
        SIZE.put(total, measured);
        if (total > max && web > 0 && allowWeb) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (clearWebCache()) SIZE.forget();
            });
        }
    }

    /**
     * Empties the web pages' cache (main thread), through a page made only for that; false when there's no WebView
     * on this TV. Its renderer going away meanwhile only ends that page ({@link RewindWebClient}).
     */
    private static boolean clearWebCache() {
        try {
            android.webkit.WebView w = new android.webkit.WebView(Provider.app);
            w.setWebViewClient(new RewindWebClient());
            w.clearCache(true);
            w.destroy();
            return true;
        } catch (Throwable ignored) { // no WebView on this TV
            return false;
        }
    }

    /**
     * Clears the whole cache (from any thread): web pages on the main thread, then the files in the background
     * (the pictures' cache is set up again empty). {@code done} runs on the main thread.
     */
    static void clearAll(Runnable done) {
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            clearWebCache();
            new Thread(() -> {
                File dir = Provider.app.getCacheDir();
                android.net.http.HttpResponseCache c = android.net.http.HttpResponseCache.getInstalled();
                if (c != null) {
                    try {
                        c.delete();
                    } catch (Exception ignored) {
                    }
                }
                File[] in = dir.listFiles();
                if (in != null) for (File x : in) if (!x.getName().equals("WebView")) delete(x);
                Http.installCache(new File(dir, "http"));
                SIZE.forget();
                if (done != null) main.post(done);
            }, "cache-clear").start();
        });
    }

    private static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) delete(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    static long bytesIn(File f) {
        File[] in = f.listFiles();
        if (in == null) return f.isFile() ? f.length() : 0;
        long n = 0;
        for (File x : in) n += bytesIn(x);
        return n;
    }

    private static void collect(File f, List<File> out) {
        if (f.isDirectory()) {
            File[] in = f.listFiles();
            if (in != null) for (File g : in) collect(g, out);
        } else {
            out.add(f);
        }
    }
}
