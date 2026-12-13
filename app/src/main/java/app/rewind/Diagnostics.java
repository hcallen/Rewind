package app.rewind;

import android.content.Context;
import android.os.SystemClock;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** Anonymous local measurements. No channel, device, or file names leave the app. */
final class Diagnostics {
    private static volatile Diagnostics latest;
    private final long start = SystemClock.uptimeMillis();
    private volatile long init = -1, layout = -1, live = -1, ready = -1;
    private long checkStart;

    static Diagnostics begin() {
        Diagnostics d = new Diagnostics();
        latest = d;
        return d;
    }

    void initialized() {
        init = SystemClock.uptimeMillis() - start;
    }

    void firstLayout() {
        layout = SystemClock.uptimeMillis() - start;
        if (ready >= 0 && ready < layout) ready = layout;
    }

    void checking() {
        if (live < 0) checkStart = SystemClock.uptimeMillis();
    }

    void checked() {
        if (live < 0) live = SystemClock.uptimeMillis() - checkStart;
    }

    /** How long each service took in the most recent check of who's live (-1: it didn't answer). */
    private static final Map<Service, Long> SERVICE_MS = java.util.Collections.synchronizedMap(new java.util.EnumMap<>(Service.class));

    static void serviceChecked(Service s, long ms) {
        SERVICE_MS.put(s, ms);
    }

    void ready() {
        if (ready < 0) ready = SystemClock.uptimeMillis() - start;
    }

    // Elapsed time to the first poll that observes Twitch PLAYING. No stream identifiers.
    private static volatile String twitchPlayback;

    static void twitchPlayed(long ms, boolean reused, boolean retry) {
        String mode = retry ? "Fresh retry" : reused ? "Reused player" : "Fresh player";
        twitchPlayback = I18n.t(mode) + " · " + ms + " ms";
    }

    static Map<String, String> startup() {
        Map<String, String> rows = new LinkedHashMap<>();
        Diagnostics d = latest;
        if (d != null) {
            timing(rows, "App setup", d.init);
            timing(rows, "First layout", d.layout);
            timing(rows, "Live check", d.live);
            timing(rows, "Remote ready", d.ready);
        }
        String playback = twitchPlayback;
        if (playback != null) rows.put(I18n.t("Twitch playback"), playback);
        // Each service in the latest check of who's live (they run side by side).
        synchronized (SERVICE_MS) {
            for (Map.Entry<Service, Long> e : SERVICE_MS.entrySet()) {
                rows.put(I18n.f("%s check", e.getKey().label), e.getValue() < 0 ? I18n.t("No answer") : e.getValue() + " ms");
            }
        }
        return rows;
    }

    private static void timing(Map<String, String> rows, String label, long ms) {
        rows.put(label, ms < 0 ? "…" : ms + " ms");
    }

    /** Built on a worker thread by both History screens. Values are sizes on disk. */
    static final class Storage {
        final Map<String, String> rows = new LinkedHashMap<>();
        long cache;

        Storage() {
            Context c = Provider.app;
            File root = c.getCacheDir();
            long images = 0, web = 0, other = 0;
            File[] files = root.listFiles();
            if (files != null) for (File f : files) {
                long bytes = CacheLimit.bytesIn(f);
                switch (f.getName()) {
                    case "http": case "emotes": images += bytes; break;
                    case "WebView": web += bytes; break;
                    default: other += bytes;
                }
            }
            cache = images + web + other;
            rows.put("Cache", Stats.bytes(cache) + " / " + CacheLimit.label(CacheLimit.maxMb()));
            rows.put("Pictures and emotes", Stats.bytes(images));
            rows.put("Web pages", Stats.bytes(web));
            rows.put("Other cache", Stats.bytes(other));
            File prefs = new File(c.getDataDir(), "shared_prefs");
            rows.put("History and stats", Stats.bytes(new File(prefs, "progress.xml").length() + new File(prefs, "stats.xml").length()));
            rows.put("Follows and settings", Stats.bytes(new File(prefs, "follows.xml").length() + new File(prefs, "settings.xml").length()));
            rows.put("Free space", Stats.bytes(root.getUsableSpace()));
        }
    }
}
