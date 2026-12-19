package app.rewind;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Crash reports: when Sidestream crashes, what happened is saved on this TV (only the newest few are kept) so it can
 * be read later on the phone &amp; computer page (About). Nothing is sent anywhere.
 * <p>
 * Each report holds what's needed to find the cause: the error with every cause, the state at the time (screen,
 * what was playing, memory, network, heat, settings that change playback), the device's specs, and the last events
 * before it. Crashes Java can't catch (Sidestream not responding, a crash in native code, Android closing it for memory)
 * are read back from Android's own record the next time Sidestream starts (Android 11 and later).
 * No links, titles or channel names go in: a report can be shared as it is.
 */
final class Crashes {
    /** The newest reports kept; older ones are deleted. */
    static final int KEEP = 10;
    static final int MAX_CHARS = 64 * 1024;
    /** Room kept for everything after the error, so a very long trace never pushes the context out. */
    static final int CONTEXT_CHARS = 16 * 1024;
    private static File dir;
    private static long started;

    private Crashes() {
    }

    /** Once, as early as possible: saves a report, then lets Android handle the crash as usual. */
    static synchronized void install(Context app) {
        if (dir != null) return;
        started = SystemClock.elapsedRealtime();
        dir = new File(app.getFilesDir(), "crashes"); // not the cache: clearing the cache keeps them
        // The last run's trail, kept aside before this run writes its own: Android's record of how that run ended reads it.
        //noinspection ResultOfMethodCallIgnored
        new File(dir, TRAIL_FILE).renameTo(new File(dir, TRAIL_BEFORE));
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            // A slip in background work (a list, a picture, chat) only stops that piece of work: saved, and Sidestream
            // keeps going. On the main thread, or when memory ran out, Android closes the app as usual.
            boolean background = t != android.os.Looper.getMainLooper().getThread() && e instanceof Exception;
            try {
                save(app, t, e, background);
            } catch (Throwable ignored) {
            }
            if (!background && before != null) before.uncaughtException(t, e);
        });
        Workers.run(() -> {
            try {
                readExits(app);
            } catch (Throwable ignored) {
            }
        });
    }

    // ---------------- what happened just before: a short trail of events ----------------

    /** The last events (screens, streams, player errors, memory warnings), newest last; repeats are counted, not added. */
    static final class Trail {
        private final int size;
        private final ArrayDeque<Object[]> events = new ArrayDeque<>(); // {time (Long), text, count (Integer)}

        Trail(int size) {
            this.size = size;
        }

        synchronized void add(long time, String text) {
            Object[] last = events.peekLast();
            if (last != null && last[1].equals(text)) {
                last[0] = time;
                last[2] = (Integer) last[2] + 1;
                return;
            }
            events.addLast(new Object[]{time, text, 1});
            while (events.size() > size) events.removeFirst();
        }

        /** One line per event: "21:40:17  Video decoder c2.mtk.avc.decoder (×3)" (the time read in the TV's time zone). */
        synchronized List<String> lines() {
            SimpleDateFormat f = new SimpleDateFormat("HH:mm:ss", Locale.ROOT); // only here: once per report, not per event
            List<String> out = new ArrayList<>();
            for (Object[] e : events) out.add(f.format(new Date((Long) e[0])) + "  " + e[1] + ((Integer) e[2] == 1 ? "" : " (×" + e[2] + ")"));
            return out;
        }
    }

    private static final Trail TRAIL = new Trail(40);
    static final String TRAIL_FILE = "trail.txt", TRAIL_BEFORE = "trail-before.txt";

    /**
     * The last run's kept trail, if it was the run Android's record is about (same process id): its "Where: …" line
     * first, then its events. Empty when it's another run's.
     */
    static List<String> lastRun(String kept, int pid) {
        List<String> out = new ArrayList<>(Arrays.asList(kept.split("\n")));
        if (out.size() < 2 || !out.get(0).equals("Pid: " + pid) || !out.get(1).startsWith("Where: ")) return new ArrayList<>();
        out.remove(0);
        return out;
    }

    /** Notes an event for the next report (and Android's log). Keep links, titles and channel names out of it. */
    static void log(String event) {
        android.util.Log.i("Sidestream", event);
        note(event);
    }

    /** A problem worth knowing about that Sidestream got past: in Android's log with its error, and in the trail. */
    static void warn(String event, Throwable e) {
        if (e == null) android.util.Log.w("Sidestream", event);
        else android.util.Log.w("Sidestream", event, e);
        note(e == null ? event : event + " (" + e.getClass().getSimpleName() + ")");
    }

    /** Only into the trail (and, a moment later, its file). */
    static void note(String event) {
        TRAIL.add(System.currentTimeMillis(), withoutLinks(event));
        keepSoon();
    }

    // The trail is also kept in a file, so a freeze or a native crash (read back at the next start) has it too.
    // Written at most every 2 s, off the main thread, and only when it changed.
    private static final java.util.concurrent.atomic.AtomicBoolean keepQueued = new java.util.concurrent.atomic.AtomicBoolean();
    private static String kept;

    private static void keepSoon() {
        if (dir == null || !keepQueued.compareAndSet(false, true)) return;
        App.MAIN.postDelayed(() -> Workers.run(() -> {
            keepQueued.set(false);
            try {
                String text = "Pid: " + android.os.Process.myPid() + "\nWhere: " + where() + "\n" + String.join("\n", TRAIL.lines());
                if (changed(text)) write(new File(dir, TRAIL_FILE), text);
            } catch (Throwable ignored) {
            }
        }), 2000);
    }

    /** True only when the trail's text differs from what was last written (nothing is written again unchanged). */
    static synchronized boolean changed(String text) {
        if (text.equals(kept)) return false;
        kept = text;
        return true;
    }

    /** The screen in front and what plays on it: "MultiView · Kick live". */
    static String where() {
        android.app.Activity a = App.current();
        return (a == null ? "No screen" : a.getClass().getSimpleName() + (App.visible() ? "" : " (in the background)")) + " · " + NowOnTv.summary();
    }

    /** What plays, for a report, in services and live or past only (no titles, channels or links): "Kick live, Twitch past (highlighted: Twitch)"; "nothing". */
    static String playing(List<NowOnTv.Now> streams) {
        StringBuilder b = new StringBuilder();
        String on = null;
        int n = 0;
        for (NowOnTv.Now s : streams) {
            if (s.title.isEmpty() && s.service.isEmpty()) continue;
            if (b.length() > 0) b.append(", ");
            b.append(s.service.isEmpty() ? "?" : s.service).append(s.live ? " live" : " past");
            if (s.active) on = s.service;
            n++;
        }
        if (n == 0) return "nothing";
        return n > 1 && on != null ? b + " (highlighted: " + on + ")" : b.toString();
    }

    // ---------------- the report ----------------

    /** The error with all its causes. (Android's Log.getStackTraceString returns nothing when a cause is a lost connection.) */
    static String trace(Throwable e) {
        StringWriter w = new StringWriter();
        try (PrintWriter p = new PrintWriter(w)) {
            e.printStackTrace(p);
        }
        return w.toString().trim();
    }

    /**
     * A report: the header lines, a blank line, the error (its first line is the report's headline on the phone page),
     * then each section under its title. The error is cut, never the context, when it's too long.
     */
    static String report(Map<String, String> header, String error, Map<String, List<String>> sections) {
        StringBuilder head = new StringBuilder();
        for (Map.Entry<String, String> h : header.entrySet()) head.append(h.getKey()).append(": ").append(h.getValue()).append('\n');
        StringBuilder rest = new StringBuilder();
        for (Map.Entry<String, List<String>> s : sections.entrySet()) {
            if (s.getValue().isEmpty()) continue;
            rest.append("\n\n").append(s.getKey()).append('\n');
            for (String line : s.getValue()) rest.append("  ").append(line).append('\n');
        }
        error = withoutLinks(error);
        String tail = rest.length() > CONTEXT_CHARS ? rest.substring(0, CONTEXT_CHARS) : rest.toString();
        int room = MAX_CHARS - head.length() - 1 - tail.length();
        String err = error.length() > room ? error.substring(0, Math.max(0, room - 2)) + "\n…" : error;
        return head + "\n" + err + tail;
    }

    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile(
            "(https?://)([^/?#\\s\"'<>]+)(?:[/?#][^\\s\"'<>]*)?|([a-z][a-z0-9+.-]*://)[^\\s\"'<>]*", java.util.regex.Pattern.CASE_INSENSITIVE);

    /**
     * Links in a text (Android's own errors quote the address they failed on) cut to their site, other kinds
     * (lbry://@channel/video) to their kind: what was watched stays out.
     */
    static String withoutLinks(String text) {
        if (text.indexOf("://") < 0) return text;
        java.util.regex.Matcher m = LINK.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String authority = m.group(2);
            String site = authority == null ? m.group(3)
                    : m.group(1) + authority.substring(authority.lastIndexOf('@') + 1) + "/";
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(site + "…"));
        }
        return m.appendTail(out).toString();
    }

    private static void save(Context c, Thread t, Throwable e, boolean keptRunning) throws Exception {
        String error = trace(e); // first: whatever else fails below, the error itself is kept
        long now = System.currentTimeMillis();
        Map<String, String> header = header(now);
        header.put("Thread", t.getName() + (keptRunning ? " (background: Sidestream kept running)" : ""));
        write(now, report(header, error, context(c, true, TRAIL.lines())));
        if (!keptRunning) ReopenAfterUpdate.mark(c.getFilesDir(), false); // closed: a later update mustn't jump in front of another app
    }

    private static Map<String, String> header(long when) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date(when)));
        h.put("Sidestream", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
        h.put("Device", Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        return h;
    }

    /** The sections after the error: the state now (when it's this process's own crash), the device, the last events. */
    private static Map<String, List<String>> context(Context c, boolean now, List<String> events) {
        Map<String, List<String>> s = new LinkedHashMap<>();
        if (now) {
            List<String> state = new ArrayList<>();
            safely(state, () -> state(c, state));
            s.put("State at the crash", state);
        }
        List<String> device = new ArrayList<>();
        safely(device, () -> {
            // In a crash only what's known already (nothing slow at the worst moment); read back later, all of it.
            for (Map.Entry<String, String> e : Diagnostics.specs(c, now).entrySet()) device.add(e.getKey() + ": " + e.getValue());
        });
        s.put("This TV", device);
        s.put("Recent events (oldest first)", events);
        return s;
    }

    /** Runs one part of a report; if it fails (memory ran out…), says so and the rest goes on. */
    private static void safely(List<String> into, Runnable part) {
        try {
            part.run();
        } catch (Throwable x) {
            into.add("(couldn't be read: " + x.getClass().getSimpleName() + ")");
        }
    }

    private static void state(Context c, List<String> out) {
        long up = (SystemClock.elapsedRealtime() - started) / 1000;
        out.add("Running for: " + (up >= 3600 ? up / 3600 + " h " : "") + (up % 3600) / 60 + " min " + up % 60 + " s");
        out.add("Where: " + where());
        Diagnostics.Device d = new Diagnostics.Device();
        d.sample(c);
        for (String k : new String[]{"Memory", "Java heap", "CPU", "Network", "Storage", "Heat"}) {
            String v = d.rows.get(k);
            if (v != null) out.add(k + ": " + v);
        }
        if (d.state != 0) out.add("TV state: " + Diagnostics.Device.STATES[d.state]);
        Store st = new Store(c);
        int q = st.maxQuality();
        out.add("Settings: menu language " + I18n.locale().toLanguageTag() + " · low memory mode " + (st.lowMemory() ? "on" : "off")
                + " · highest quality " + (q <= 0 ? "Auto" : q + "p"));
    }

    private static void write(long when, String text) throws Exception {
        write(new File(dir, "crash-" + when + ".txt"), text);
        prune();
    }

    private static void write(File f, String text) throws Exception {
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    // ---------------- crashes Java can't catch: read back from Android at the next start ----------------

    /** Android's reasons (ApplicationExitInfo) worth a report; a Java crash already wrote its own. */
    static boolean worthReport(int reason, int importance) {
        switch (reason) {
            case android.app.ApplicationExitInfo.REASON_ANR:
            case android.app.ApplicationExitInfo.REASON_CRASH_NATIVE:
            case android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE:
            case android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE:
                return true;
            case android.app.ApplicationExitInfo.REASON_LOW_MEMORY: // only while on screen; in the background that's Android tidying up
                return importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
            default:
                return false;
        }
    }

    /** The headline for one of Android's reasons. */
    static String exitWords(int reason) {
        switch (reason) {
            case android.app.ApplicationExitInfo.REASON_ANR: return "Sidestream stopped responding (ANR)";
            case android.app.ApplicationExitInfo.REASON_CRASH_NATIVE: return "Sidestream crashed in native code (a player, a web page or the TV's system)";
            case android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "Sidestream couldn't start";
            case android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "Android closed Sidestream for using too much of the TV";
            case android.app.ApplicationExitInfo.REASON_LOW_MEMORY: return "Android closed Sidestream: the TV ran out of memory";
            default: return "Sidestream closed (reason " + reason + ")";
        }
    }

    private static void readExits(Context c) throws Exception {
        if (Build.VERSION.SDK_INT < 30 || dir == null) return;
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        File seenFile = new File(dir, "exits-seen");
        long seen = seenUpTo(readOrEmpty(seenFile), System.currentTimeMillis());
        int left = 3; // at the most, newest first: the Java crashes' own reports aren't pushed out
        long newest = seen;
        String kept = readOrEmpty(new File(dir, TRAIL_BEFORE));
        for (android.app.ApplicationExitInfo x : am.getHistoricalProcessExitReasons(null, 0, 16)) {
            long when = x.getTimestamp();
            newest = Math.max(newest, when);
            if (when <= seen || !worthReport(x.getReason(), x.getImportance()) || left-- <= 0) continue;
            Map<String, String> header = header(when);
            header.put("Sidestream", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ", now: it may have been older then)");
            // (Not Android's process state summary: a web page's engine fills it with its own data.)
            List<String> run = lastRun(kept, x.getPid());
            if (!run.isEmpty()) header.put("Where", run.remove(0).substring("Where: ".length()));
            header.put("Memory then", "Sidestream " + Stats.bytes(x.getRss() * 1024) + " (PSS " + Stats.bytes(x.getPss() * 1024) + ")");
            StringBuilder error = new StringBuilder(exitWords(x.getReason()));
            if (x.getDescription() != null) error.append(": ").append(x.getDescription());
            if (x.getReason() == android.app.ApplicationExitInfo.REASON_ANR) { // a frozen app's threads, as Android saw them: the main thread first
                try (java.io.InputStream in = x.getTraceInputStream()) {
                    if (in != null) error.append("\n\n").append(mainFirst(readUpTo(in, 256 * 1024)));
                }
            }
            write(when, report(header, error.toString(), context(c, false, run)));
        }
        if (newest > seen) write(seenFile, String.valueOf(newest));
    }

    /**
     * The newest of Android's records already read; the first time (just updated to a Sidestream that reads them), a day
     * ago: not every old one Android kept, each with today's details.
     */
    static long seenUpTo(String kept, long now) {
        try {
            return Long.parseLong(kept.trim());
        } catch (NumberFormatException e) {
            return now - 24 * 3600_000L;
        }
    }

    /** An ANR trace with the main thread's stack moved to the top (it's what froze); the rest after it. */
    static String mainFirst(String trace) {
        int at = trace.indexOf("\n\"main\"");
        if (at < 0) return trace;
        int end = trace.indexOf("\n\n", at + 1);
        if (end < 0) end = trace.length();
        return trace.substring(at + 1, end).trim() + "\n\n" + (trace.substring(0, at) + trace.substring(end)).trim();
    }

    /** A stream's text, {@code max} bytes at the most (Android's trace of a freeze). */
    private static String readUpTo(java.io.InputStream in, int max) throws java.io.IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; b.size() < max && (n = in.read(buf)) > 0; ) b.write(buf, 0, Math.min(n, max - b.size()));
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    // ---------------- the list ----------------

    /** Newest first. */
    static File[] list() {
        File[] f = dir == null ? null : dir.listFiles((d, n) -> n.startsWith("crash-") && n.endsWith(".txt"));
        if (f == null) return new File[0];
        Arrays.sort(f, (a, b) -> Long.compare(stamp(b), stamp(a)));
        return f;
    }

    /** The time in a report's name (crash-1734390000000.txt). */
    private static long stamp(File f) {
        try {
            return Long.parseLong(f.getName().substring(6, f.getName().length() - 4));
        } catch (RuntimeException e) {
            return 0;
        }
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
        if (f.length == 0) return "<p class=muted style='margin:0'>" + J.escHtml(I18n.t("No crashes saved. Sidestream hasn't crashed, or the reports were deleted.")) + "</p>";
        for (File x : f) {
            String text;
            try {
                text = read(x);
            } catch (Exception e) {
                continue;
            }
            String when = new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(new Date(stamp(x)));
            b.append("<details class=crash><summary><b>").append(J.escHtml(when)).append("</b> <span class=muted>")
                    .append(J.escHtml(headline(text))).append("</span></summary><pre>").append(J.escHtml(text)).append("</pre></details>");
        }
        b.append("<div class=btns><button class=ghost onclick='clearCrashes()'>").append(J.escHtml(I18n.t("Delete crash reports"))).append("</button></div>");
        return b.toString();
    }

    /** A report's headline: the error's first line (after the header's blank line), at most 140 characters. */
    static String headline(String text) {
        int at = text.indexOf("\n\n");
        String first = at < 0 ? "" : text.substring(at + 2);
        int nl = first.indexOf('\n');
        if (nl > 0) first = first.substring(0, nl);
        return first.length() > 140 ? first.substring(0, 140) + "…" : first;
    }

    /** A report's text (the app's one reader for its small files). */
    private static String read(File f) throws java.io.IOException {
        return new String(CacheLimit.read(f, 1024 * 1024), StandardCharsets.UTF_8);
    }

    /** A small file's text, or "" when it isn't there. */
    private static String readOrEmpty(File f) {
        try {
            return read(f);
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
