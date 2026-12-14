package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Watch-time statistics, kept on the TV: totals per day, service, channel, category, hour of the
 * day, and live / past / multi-view. Added up in memory and saved about once a minute.
 */
final class Stats {
    static final String PREFS = "stats";

    /** What is playing. */
    static final class Item {
        Service service;
        String channelKey = "", channelName = "", category = "";
        String kind = "past"; // past, live or multi

        static Item of(Video v) {
            Item i = new Item();
            i.service = v.service;
            i.channelKey = Ui.channelOf(v).key();
            i.channelName = v.channelName;
            i.category = v.category;
            i.kind = "past";
            return i;
        }

        static Item of(Channel c, String kind) {
            Item i = new Item();
            i.service = c.service;
            i.channelKey = c.key();
            i.channelName = c.name;
            i.category = c.liveCategory;
            i.kind = kind;
            return i;
        }
    }

    /** A player tells the ticker what is on and whether it is playing. */
    interface Source {
        Item item();

        boolean playing();

        /**
         * Its share of the data used that isn't counted by a player itself (web page players), by size on screen;
         * 0 for a player that reports its own downloads through {@link Stats#streamBytes}.
         */
        default long dataWeight() {
            return 1;
        }

        /** Bytes downloaded since last asked, for a player that counts its own (see dataWeight). */
        default long takeBytes() {
            return 0;
        }

        /** Downloading its stream: playing, also when it isn't the picked one in multi-view (watch time counts only that one). */
        default boolean streaming() {
            return playing();
        }
    }

    static final class WatchClock {
        long last;
        boolean playing;

        long update(long now, boolean active) {
            long elapsed = playing ? now - last : 0;
            last = now;
            playing = active;
            return elapsed > 0 && elapsed < 3 * Ticker.EVERY_MS ? elapsed : 0;
        }
    }

    /** Counts watch time for one player while it is on screen. */
    static final class Ticker {
        private static final long EVERY_MS = 5_000;
        private final Source source;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final WatchClock clock = new WatchClock();
        private boolean counted, running;
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                try {
                    account();
                    Item it = source.item();
                    takeBytes(it);
                    if (it != null && it.service != null && source.streaming()) watching(source, it.service, source.dataWeight());
                } catch (Exception ignored) { // counting never stops playback
                }
                main.postDelayed(this, EVERY_MS);
            }
        };

        Ticker(Source source) {
            this.source = source;
        }

        void start() {
            if (running) return;
            running = true;
            clock.update(SystemClock.elapsedRealtime(), source.playing());
            main.postDelayed(tick, EVERY_MS);
        }

        // Credit the interval that just ended to the previous state.
        void changed() {
            if (running && clock.playing != source.playing()) account();
        }

        private void account() {
            long d = clock.update(SystemClock.elapsedRealtime(), source.playing());
            if (d > 0) {
                Item it = source.item();
                if (it != null && it.service != null) {
                    if (!counted) {
                        counted = true;
                        addSession();
                    }
                    add(it, d);
                }
            }
        }

        /** What the player downloaded goes on its stream's service. */
        private void takeBytes(Item it) {
            long b = source.takeBytes();
            if (b > 0 && it != null && it.service != null) streamBytes(it.service, b);
        }

        void stop() {
            main.removeCallbacks(tick);
            try {
                if (running) account();
                takeBytes(source.item());
            } catch (Exception ignored) {
            }
            running = false;
            sampleData(); // its data so far goes on its service before it leaves the list
            forget(source);
            flush();
        }
    }

    private static final Map<String, Long> pending = new HashMap<>();
    private static final Map<String, String> names = new HashMap<>();
    private static long pendingSince;
    private static int pendingSessions;

    private Stats() {
    }

    static SharedPreferences prefs() {
        return Provider.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String day(long t) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(t);
    }

    /** Week id: year and week of the year (weeks start on Monday). */
    static String week(long t) {
        Calendar c = Calendar.getInstance();
        c.setFirstDayOfWeek(Calendar.MONDAY);
        c.setMinimalDaysInFirstWeek(4);
        c.setTimeInMillis(t);
        return c.getWeekYear() + "-W" + c.get(Calendar.WEEK_OF_YEAR);
    }

    private static synchronized void addSession() {
        pendingSessions++;
    }

    private static synchronized void add(Item it, long ms) {
        long now = System.currentTimeMillis();
        bump("day:" + day(now), ms);
        bump("week:" + week(now), ms);
        bump("svc:" + it.service.name(), ms);
        bump("kind:" + it.kind, ms);
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        bump("hour:" + hour, ms);
        bump("dsvc:" + day(now) + "|" + it.service.name(), ms); // for the charts' colours
        bump("hsvc:" + hour + "|" + it.service.name(), ms);
        bump("total", ms);
        if (!it.channelKey.isEmpty()) {
            bump("ch:" + it.channelKey, ms);
            bump("wch:" + week(now) + "|" + it.channelKey, ms);
            if (!it.channelName.isEmpty()) names.put("chn:" + it.channelKey, it.channelName);
        }
        // Per service: Kick's "Just Chatting" and Twitch's are told apart ("cat:" alone, from before, has no service).
        if (it.category != null && !it.category.isEmpty()) bump("cats:" + it.service.name() + "|" + it.category, ms);
        if (pendingSince == 0) pendingSince = now;
        if (now - pendingSince > 60_000) flush();
    }

    private static void bump(String k, long ms) {
        Long v = pending.get(k);
        pending.put(k, (v == null ? 0 : v) + ms);
    }

    /** Saves what has been added up; checks the daily reminder. */
    static synchronized void flush() {
        if (pending.isEmpty() && pendingSessions == 0 && names.isEmpty()) return;
        SharedPreferences p = prefs();
        SharedPreferences.Editor e = p.edit();
        for (Map.Entry<String, Long> x : pending.entrySet()) e.putLong(x.getKey(), p.getLong(x.getKey(), 0) + x.getValue());
        for (Map.Entry<String, String> x : names.entrySet()) e.putString(x.getKey(), x.getValue());
        if (pendingSessions > 0) e.putInt("sessions", p.getInt("sessions", 0) + pendingSessions);
        if (!p.contains("since")) e.putLong("since", System.currentTimeMillis());
        if (netLast >= 0) e.putLong("net:last", netLast).putLong("net:boot", System.currentTimeMillis() - SystemClock.elapsedRealtime());
        // Weekly channel totals are only needed for the recap: keep the last few weeks.
        String oldestDay = day(System.currentTimeMillis() - 15 * 86_400_000L);
        String keep1 = week(System.currentTimeMillis()), keep2 = week(System.currentTimeMillis() - 7 * 86_400_000L);
        for (String k : p.getAll().keySet()) {
            if (k.startsWith("wch:") && !k.startsWith("wch:" + keep1 + "|") && !k.startsWith("wch:" + keep2 + "|")) e.remove(k);
            // Days split by service only colour the two-week charts.
            if (k.startsWith("dsvc:") || k.startsWith("net:dsvc:")) {
                int a = k.indexOf(':', 4) + 1, b = k.indexOf('|');
                if (b > a && k.substring(a, b).compareTo(oldestDay) < 0) e.remove(k);
            }
        }
        e.apply();
        pending.clear();
        names.clear();
        pendingSessions = 0;
        pendingSince = 0;
        remindIfDue(p);
    }

    // ---------------- reading ----------------

    static synchronized long get(String key) {
        Long extra = pending.get(key);
        return prefs().getLong(key, 0) + (extra == null ? 0 : extra);
    }

    static long today() {
        return get("day:" + day(System.currentTimeMillis()));
    }

    static long lastDays(int n) {
        long sum = 0;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < n; i++) {
            sum += get("day:" + day(cal.getTimeInMillis()));
            cal.add(java.util.Calendar.DAY_OF_MONTH, -1);
        }
        return sum;
    }

    static long channel(Channel c) {
        return get("ch:" + c.key());
    }

    /** Days in a row with some watching, ending today (or yesterday); and the longest run. */
    static int[] streaks() {
        SharedPreferences p = prefs();
        long since = p.getLong("since", System.currentTimeMillis());
        int days = (int) Math.min(800, (System.currentTimeMillis() - since) / 86_400_000L + 2);
        int current = 0, longest = 0, run = 0;
        boolean counting = true;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < days; i++) {
            boolean watched = get("day:" + day(cal.getTimeInMillis())) >= 60_000;
            cal.add(java.util.Calendar.DAY_OF_MONTH, -1);
            if (watched) {
                run++;
                if (counting) current++;
            } else {
                if (i > 0) counting = false; // today may not have started yet
                longest = Math.max(longest, run);
                run = 0;
            }
        }
        return new int[]{current, Math.max(longest, run)};
    }

    /** Totals by key prefix ("ch:", "svc:", "cat:"), largest first. */
    static List<Map.Entry<String, Long>> top(String prefix, int n) {
        flush();
        List<Map.Entry<String, Long>> out = new ArrayList<>();
        for (Map.Entry<String, ?> x : prefs().getAll().entrySet()) {
            if (x.getKey().startsWith(prefix) && x.getValue() instanceof Long) {
                out.add(new java.util.AbstractMap.SimpleEntry<>(x.getKey().substring(prefix.length()), (Long) x.getValue()));
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }

    /** A most-watched category: its name, the service it's on (null for time saved before services were kept). */
    static final class Category {
        final String name;
        final Service service;
        final long ms;

        Category(String name, Service service, long ms) {
            this.name = name;
            this.service = service;
            this.ms = ms;
        }

        /** "Just Chatting · Kick". */
        String label() {
            return service == null ? name : name + " · " + service.label;
        }

        int color() {
            return service == null ? 0xFFFFC34A : service.color;
        }
    }

    /**
     * Category time saved before services were kept ("cat:Name") moves to its service when the watch history
     * shows that category on one service only. A name seen on several (like Just Chatting) stays as it was.
     * Only does anything while such old entries are left (a restored backup may bring some back).
     */
    private static synchronized void sortOldCategories() {
        SharedPreferences p = prefs();
        boolean old = false;
        for (String k : p.getAll().keySet()) old |= k.startsWith("cat:");
        if (!old || Provider.app == null) return;
        Map<String, java.util.Set<Service>> seen = new java.util.HashMap<>();
        for (Map.Entry<String, ?> e : Provider.app.getSharedPreferences("progress", android.content.Context.MODE_PRIVATE).getAll().entrySet()) {
            int colon = e.getKey().indexOf(':');
            Service s = colon > 0 ? Service.tryOf(e.getKey().substring(0, colon)) : null;
            if (s == null || !(e.getValue() instanceof String)) continue;
            try {
                String cat = new org.json.JSONObject((String) e.getValue()).optString("category", "");
                if (!cat.isEmpty()) {
                    java.util.Set<Service> set = seen.get(cat);
                    if (set == null) seen.put(cat, set = java.util.EnumSet.noneOf(Service.class));
                    set.add(s);
                }
            } catch (org.json.JSONException ignored) {
            }
        }
        SharedPreferences.Editor ed = p.edit();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (!e.getKey().startsWith("cat:") || !(e.getValue() instanceof Long)) continue;
            String cat = e.getKey().substring(4);
            java.util.Set<Service> on = seen.get(cat);
            if (on == null || on.size() != 1) continue;
            String to = "cats:" + on.iterator().next().name() + "|" + cat;
            ed.putLong(to, p.getLong(to, 0) + (Long) e.getValue()).remove(e.getKey());
        }
        ed.apply();
    }

    /** The most-watched categories, each on its own service, largest first. */
    static List<Category> topCategories(int n) {
        sortOldCategories();
        List<Category> out = new ArrayList<>();
        for (Map.Entry<String, Long> e : top("cats:", Integer.MAX_VALUE)) {
            int bar = e.getKey().indexOf('|');
            Service s = bar > 0 ? Service.tryOf(e.getKey().substring(0, bar)) : null;
            if (s != null) out.add(new Category(e.getKey().substring(bar + 1), s, e.getValue()));
        }
        for (Map.Entry<String, Long> e : top("cat:", Integer.MAX_VALUE)) out.add(new Category(e.getKey(), null, e.getValue()));
        Collections.sort(out, (a, b) -> Long.compare(b.ms, a.ms));
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }

    /** "Name · Kick": a most-watched channel with its service (key = "KICK:id"). Used by the TV and the phone page. */
    static String channelLabel(String key) {
        int colon = key.indexOf(':');
        Service s = colon > 0 ? Service.tryOf(key.substring(0, colon)) : null;
        return s == null ? channelName(key) : channelName(key) + " · " + s.label;
    }

    static String channelName(String key) {
        String n = prefs().getString("chn:" + key, "");
        return n.isEmpty() ? key.substring(key.indexOf(':') + 1) : n;
    }

    /** Discards unflushed in-memory counters (called when restoring a backup). */
    static synchronized void clearPending() {
        pending.clear();
        names.clear();
        pendingSessions = 0;
        pendingSince = 0;
    }

    static synchronized void reset() {
        clearPending();
        netLast = -1;
        exactPending = 0;
        chatRead.set(0);
        prefs().edit().clear().apply();
    }

    /** "3 h 20 m", "45 m" or "under a minute". */
    static String time(long ms) {
        long m = ms / 60_000;
        if (m < 1) return ms > 0 ? I18n.t("under a minute") : I18n.f("%d m", 0);
        return m >= 60 ? I18n.f("%d h %d m", m / 60, m % 60) : I18n.f("%d m", m);
    }

    // ---------------- data used ----------------

    /**
     * Rewind's own network traffic (Android counts it per app, video pages included), sampled every half minute
     * while a Rewind screen shows. A sample is shared out among the services being watched then; the rest is
     * browsing (pictures, lists, chat).
     */
    private static final long DATA_EVERY_MS = 30_000;
    /** The counter at the last sample (bytes since the TV started), or -1 before the first. */
    private static long netLast = -2;
    /** Players playing lately: their service, share of the data (see Source.dataWeight) and when they last were. */
    private static final Map<Source, Object[]> watchedAt = new java.util.IdentityHashMap<>();
    /** Bytes the players counted themselves (already on their services), still to come out of the next sample. */
    private static long exactPending;
    private static final Handler dataMain = new Handler(Looper.getMainLooper());
    private static final Runnable dataTick = new Runnable() {
        @Override
        public void run() {
            sampleData();
            if (App.visible()) dataMain.postDelayed(this, DATA_EVERY_MS);
        }
    };

    /** A Rewind screen came on: sampling runs (again) until none shows. */
    static void startDataSampling() {
        dataMain.removeCallbacks(dataTick);
        dataMain.postDelayed(dataTick, DATA_EVERY_MS);
    }

    private static synchronized void watching(Source src, Service s, long weight) {
        watchedAt.put(src, new Object[]{s, weight, SystemClock.elapsedRealtime()});
    }

    /** Reads back the last sample once per run; returns when the TV started. */
    private static long loadNetLast() {
        long boot = System.currentTimeMillis() - SystemClock.elapsedRealtime();
        if (netLast == -2) {
            netLast = prefs().getLong("net:last", -1);
            // The counter starts again from zero when the TV restarts: everything since then is new.
            if (netLast >= 0 && Math.abs(prefs().getLong("net:boot", 0) - boot) > 120_000) netLast = 0;
        }
        return boot;
    }

    private static synchronized void forget(Source src) {
        watchedAt.remove(src);
    }

    /** What a player downloaded for a stream (it counts its own): straight onto that service. */
    static synchronized void streamBytes(Service s, long bytes) {
        loadNetLast();
        if (netLast < 0) return; // counting starts with the first sample, so the totals agree
        netTo(s.name(), bytes, System.currentTimeMillis());
        exactPending += bytes;
    }

    static synchronized void sampleData() {
        int uid = android.os.Process.myUid();
        long rx = android.net.TrafficStats.getUidRxBytes(uid), tx = android.net.TrafficStats.getUidTxBytes(uid);
        if (rx < 0 || tx < 0) return; // not counted on this TV
        long now = rx + tx;
        long boot = loadNetLast();
        long d = netLast < 0 ? 0 : now >= netLast ? now - netLast : now;
        netLast = now;
        if (d <= 0) {
            if (!prefs().contains("net:last")) prefs().edit().putLong("net:last", now).putLong("net:boot", boot).apply();
            return;
        }
        long t = System.currentTimeMillis();
        bump("net:day:" + day(t), d);
        bump("net:total", d);
        // Players that count their own downloads have put them on their services already; the rest is shared out
        // among the web page players by size on screen, or is browsing when none is playing.
        long counted = Math.min(d, exactPending);
        exactPending -= counted;
        long rest = d - counted;
        // Chat comes out of what's left (never more: compressed answers count a little high).
        long chat = Math.min(rest, chatRead.getAndSet(0));
        if (chat > 0) netTo(CHAT, chat, t);
        rest -= chat;
        long recent = SystemClock.elapsedRealtime() - 3 * Ticker.EVERY_MS, total = 0;
        Map<Service, Long> share = new java.util.EnumMap<>(Service.class);
        for (java.util.Iterator<Object[]> it = watchedAt.values().iterator(); it.hasNext(); ) {
            Object[] w = it.next();
            if ((Long) w[2] < recent) {
                it.remove(); // stopped or closed
                continue;
            }
            long weight = (Long) w[1];
            if (weight <= 0) continue;
            Long had = share.get((Service) w[0]);
            share.put((Service) w[0], (had == null ? 0 : had) + weight);
            total += weight;
        }
        if (rest > 0) {
            if (total == 0) netTo(BROWSE, rest, t);
            else for (Map.Entry<Service, Long> e : share.entrySet()) netTo(e.getKey().name(), (long) (rest * (e.getValue() / (double) total)), t);
        }
        if (pendingSince == 0) pendingSince = t;
        if (t - pendingSince > 60_000) flush();
    }

    /** Not a service: menus, lists and pictures. */
    static final String BROWSE = "BROWSE";
    /** Not a service: chat messages, emotes and badges. */
    static final String CHAT = "CHAT";
    /** Chat bytes counted where they're read (sockets and chat downloads), still to come out of the next sample. */
    private static final java.util.concurrent.atomic.AtomicLong chatRead = new java.util.concurrent.atomic.AtomicLong();

    /** Chat traffic, counted where it's read; any thread. */
    static void chatBytes(long n) {
        if (n > 0) chatRead.addAndGet(n);
    }

    private static void netTo(String who, long bytes, long t) {
        bump(who.equals(BROWSE) ? "net:browse" : who.equals(CHAT) ? "net:chat" : "net:svc:" + who, bytes);
        bump("net:dsvc:" + day(t) + "|" + who, bytes);
    }

    /** A chart's columns split into parts: services (and browsing for data), plus what came before the split was kept. */
    static final class Stacks {
        final List<String> keys = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        long[][] parts; // [column][key]
        long max = 1;
    }

    static final String OTHER = "OTHER";
    static final int CHAT_COLOR = 0xFFE7C76A;

    /**
     * Columns from totals (totalPrefix + column) split by service (partPrefix + column + "|" + service):
     * "day:"/"dsvc:" and "net:day:"/"net:dsvc:" by day, "hour:"/"hsvc:" by hour.
     */
    static synchronized Stacks stacks(String totalPrefix, String partPrefix, String[] cols) {
        List<String> all = new ArrayList<>();
        for (Service s : Service.values()) all.add(s.name());
        all.add(CHAT);
        all.add(BROWSE);
        long[][] raw = new long[cols.length][all.size() + 1];
        boolean[] used = new boolean[all.size() + 1];
        Stacks st = new Stacks();
        for (int c = 0; c < cols.length; c++) {
            long total = get(totalPrefix + cols[c]), sum = 0;
            for (int k = 0; k < all.size(); k++) {
                long v = get(partPrefix + cols[c] + "|" + all.get(k));
                raw[c][k] = v;
                sum += v;
                if (v > 0) used[k] = true;
            }
            raw[c][all.size()] = Math.max(0, total - sum);
            if (raw[c][all.size()] > 0) used[all.size()] = true;
            st.max = Math.max(st.max, Math.max(total, sum));
        }
        List<Integer> idx = new ArrayList<>();
        for (int k = 0; k <= all.size(); k++) {
            if (!used[k]) continue;
            idx.add(k);
            String key = k == all.size() ? OTHER : all.get(k);
            Service s = k < Service.values().length ? Service.values()[k] : null;
            st.keys.add(key);
            st.colors.add(s != null ? s.color : key.equals(CHAT) ? CHAT_COLOR : key.equals(BROWSE) ? 0xFF8B949E : 0xFF56606A);
            st.names.add(s != null ? s.label : key.equals(CHAT) ? "Chat" : key.equals(BROWSE) ? "Browsing" : "Other");
        }
        st.parts = new long[cols.length][idx.size()];
        for (int c = 0; c < cols.length; c++) for (int i = 0; i < idx.size(); i++) st.parts[c][i] = raw[c][idx.get(i)];
        return st;
    }

    static long dataToday() {
        return get("net:day:" + day(System.currentTimeMillis()));
    }

    static long dataLastDays(int n) {
        long sum = 0;
        Calendar cal = Calendar.getInstance();
        for (int i = 0; i < n; i++) {
            sum += get("net:day:" + day(cal.getTimeInMillis()));
            cal.add(Calendar.DAY_OF_MONTH, -1);
        }
        return sum;
    }

    /** " · 52%" of the total; " · <1%" for a sliver; nothing without a total. */
    static String pct(long v, long total) {
        if (total <= 0 || v <= 0) return "";
        long p = Math.round(100.0 * v / total);
        return p < 1 ? " · <1%" : " · " + Math.min(100, p) + "%";
    }

    /** "1.4 GB", "350 MB", "12 KB". */
    static String bytes(long b) {
        if (b >= 1_000_000_000L) return String.format(Locale.ROOT, b >= 10_000_000_000L ? "%.0f GB" : "%.1f GB", b / 1e9);
        if (b >= 1_000_000L) return String.format(Locale.ROOT, "%.0f MB", b / 1e6);
        return String.format(Locale.ROOT, "%.0f KB", b / 1e3);
    }

    /** A size on the TV, small ones too: "640 B", "3.2 KB", "48 KB", "2 MB". */
    static String size(long b) {
        if (b < 1000) return b + " B";
        if (b < 10_000) return String.format(Locale.ROOT, "%.1f KB", b / 1e3);
        return bytes(b);
    }

    /** What the stats take up on the TV. */
    static long storedBytes() {
        long n = 0;
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) n += e.getKey().length() + String.valueOf(e.getValue()).length();
        return n;
    }

        // ---------------- daily reminder and weekly recap ----------------

    /** Hours of watching a day before a reminder; 0 = off. */
    static int reminderHours() {
        return prefs().getInt("remindHours", 0);
    }

    static void setReminderHours(int h) {
        prefs().edit().putInt("remindHours", h).apply();
    }

    private static void remindIfDue(SharedPreferences p) {
        int h = p.getInt("remindHours", 0);
        if (h <= 0) return;
        String today = day(System.currentTimeMillis());
        if (today.equals(p.getString("remindedOn", ""))) return;
        if (p.getLong("day:" + today, 0) < h * 3_600_000L) return;
        p.edit().putString("remindedOn", today).apply();
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(Provider.app, I18n.t("⏰ You've watched " + Stats.time(p.getLong("day:" + today, 0)) + " today"), Toast.LENGTH_LONG).show());
    }

    /** Once a week, on the first visit: a short look back at last week. */
    static void weeklyRecap(Activity a) {
        SharedPreferences p = prefs();
        long now = System.currentTimeMillis();
        String thisWeek = week(now), lastWeek = week(now - 7 * 86_400_000L);
        if (thisWeek.equals(p.getString("recapFor", ""))) return;
        p.edit().putString("recapFor", thisWeek).apply();
        long total = p.getLong("week:" + lastWeek, 0);
        if (total < 10 * 60_000) return;
        long before = p.getLong("week:" + week(now - 14 * 86_400_000L), 0);
        String topKey = "";
        long topMs = 0;
        for (Map.Entry<String, ?> x : p.getAll().entrySet()) {
            if (x.getKey().startsWith("wch:" + lastWeek + "|") && x.getValue() instanceof Long && (Long) x.getValue() > topMs) {
                topMs = (Long) x.getValue();
                topKey = x.getKey().substring(x.getKey().indexOf('|') + 1);
            }
        }
        final String top = topKey;
        final long topTime = topMs;
        Sheet.show(a, "Your week on Rewind", rows -> {
            rows.add(new Sheet.Row("⏱  " + time(total) + " watched", before > 0 ? (total >= before ? "Up " : "Down ") + time(Math.abs(total - before)) + " on the week before" : null, () -> {
            }, true));
            if (!top.isEmpty()) rows.add(new Sheet.Row("🏆  Most watched: " + channelName(top), time(topTime), () -> {
            }, true));
            rows.add(new Sheet.Row("📊  See all your stats", null, () -> a.startActivity(new android.content.Intent(a, StatsActivity.class)), false));
        });
    }

    /** A few lines for the phone & computer page. */
    /** The Stats tab of the phone & computer page: the same sections as the Stats screen on the TV. */
    static String pageHtml() {
        flush();
        sampleData();
        StringBuilder b = new StringBuilder();
        b.append("<div class=grp>Watch time</div><div class=card><div class=st-tiles>");
        int[] st = streaks();
        tileHtml(b, "Today", time(today()));
        tileHtml(b, "Last 7 days", time(lastDays(7)));
        tileHtml(b, "Last 30 days", time(lastDays(30)));
        tileHtml(b, "All time", time(get("total")));
        int sessions = prefs().getInt("sessions", 0);
        if (sessions > 0) {
            b.append("<div><small>Sessions</small><b>").append(sessions).append("</b><small>")
                    .append(esc(time(get("total") / sessions))).append(" on average</small></div>");
        }
        b.append("</div><div class=st-tiles style='margin-top:10px'>");
        tileHtml(b, "Streak", I18n.days(st[0]));
        tileHtml(b, "Best streak", I18n.days(st[1]));
        b.append("</div></div>");

        long now = System.currentTimeMillis();
        String[] dates = new String[14], labels = new String[14];
        SimpleDateFormat dow = new SimpleDateFormat("EEE", I18n.locale());
        for (int i = 0; i < 14; i++) {
            long t = now - (13 - i) * 86_400_000L;
            dates[i] = day(t);
            labels[i] = i == 13 ? "Today" : dow.format(t);
        }
        b.append("<div class=grp>The last two weeks</div><div class=card>");
        columnsHtml(b, stacks("day:", "dsvc:", dates), labels, false, "st-days");
        b.append("</div>");

        b.append("<div class=grp>Data used</div><div class=card><div class=st-tiles>");
        tileHtml(b, "Today", bytes(dataToday()));
        tileHtml(b, "Last 7 days", bytes(dataLastDays(7)));
        tileHtml(b, "Last 30 days", bytes(dataLastDays(30)));
        tileHtml(b, "All time", bytes(get("net:total")));
        b.append("</div>");
        columnsHtml(b, stacks("net:day:", "net:dsvc:", dates), labels, true, "st-days");
        List<Map.Entry<String, Long>> svcNet = top("net:svc:", 8);
        long browse = get("net:browse");
        long netMax = Math.max(browse, svcNet.isEmpty() ? 0 : svcNet.get(0).getValue());
        for (Map.Entry<String, Long> e : svcNet) {
            Service sv = Service.tryOf(e.getKey());
            if (sv != null) barHtml(b, sv.label, e.getValue(), netMax, sv.color, bytes(e.getValue()) + pct(e.getValue(), get("net:total")));
        }
        long chatNet = get("net:chat");
        if (chatNet > 0) barHtml(b, "Chat", chatNet, Math.max(netMax, chatNet), CHAT_COLOR, bytes(chatNet) + pct(chatNet, get("net:total")));
        if (browse > 0) barHtml(b, "Browsing", browse, Math.max(netMax, chatNet), 0xFF8B949E, bytes(browse) + pct(browse, get("net:total")));
        if (get("net:total") == 0) b.append("<p class=muted>Counted from now on, while Rewind is open.</p>");
        b.append("</div>");

        b.append("<div class=grp>").append(esc(I18n.t("Watch duration by service"))).append("</div><div class=card>");
        List<Map.Entry<String, Long>> svc = top("svc:", 8);
        if (svc.isEmpty()) b.append("<p class=muted style='margin:0'>Watch something and it shows up here.</p>");
        long svcMax = svc.isEmpty() ? 1 : svc.get(0).getValue();
        for (Map.Entry<String, Long> e : svc) {
            Service sv = Service.tryOf(e.getKey());
            if (sv != null) barHtml(b, sv.label, e.getValue(), svcMax, sv.color, time(e.getValue()) + pct(e.getValue(), get("total")));
        }
        b.append("</div>");

        long live = get("kind:live"), past = get("kind:past"), multi = get("kind:multi");
        if (live + past + multi > 0) {
            long max = Math.max(live, Math.max(past, multi));
            b.append("<div class=grp>How you watch</div><div class=card>");
            long all = live + past + multi;
            barHtml(b, "Live", live, max, 0xFFE5484D, time(live) + pct(live, all));
            barHtml(b, "Past streams", past, max, 0xFF5EA8E3, time(past) + pct(past, all));
            barHtml(b, "Multi-view", multi, max, 0xFFB57EDC, time(multi) + pct(multi, all));
            b.append("</div>");
        }

        List<Map.Entry<String, Long>> ch = top("ch:", 10);
        if (!ch.isEmpty()) {
            b.append("<div class=grp>Most watched channels</div><div class=card>");
            long max = ch.get(0).getValue();
            for (Map.Entry<String, Long> e : ch) {
                int colon = e.getKey().indexOf(':');
                if (colon < 0) continue;
                Service sv = Service.tryOf(e.getKey().substring(0, colon));
                barHtml(b, channelLabel(e.getKey()), e.getValue(), max, sv == null ? 0xFF5EE37A : sv.color, time(e.getValue()) + pct(e.getValue(), get("total")));
            }
            b.append("</div>");
        }

        List<Category> cats = topCategories(8);
        if (!cats.isEmpty()) {
            b.append("<div class=grp>Top categories</div><div class=card>");
            long max = cats.get(0).ms;
            for (Category c : cats) barHtml(b, c.label(), c.ms, max, c.color(), time(c.ms) + pct(c.ms, get("total")));
            b.append("</div>");
        }

        String[] hk = new String[24], hl = new String[24];
        long any = 0;
        for (int h = 0; h < 24; h++) {
            hk[h] = String.valueOf(h);
            hl[h] = h % 3 == 0 ? hk[h] : "";
            any += get("hour:" + h);
        }
        if (any > 0) {
            b.append("<div class=grp>When you watch (hour of the day)</div><div class=card>");
            columnsHtml(b, stacks("hour:", "hsvc:", hk), hl, false, "");
            b.append("</div>");
        }
        return b.toString();
    }

    private static String esc(String s) {
        return android.text.Html.escapeHtml(s);
    }

    private static void tileHtml(StringBuilder b, String label, String value) {
        b.append("<div><small>").append(esc(label)).append("</small><b>").append(esc(value)).append("</b><small>&nbsp;</small></div>");
    }

    private static void barHtml(StringBuilder b, String label, long value, long max, int color, String shown) {
        double pct = max > 0 && value > 0 ? Math.max(1, 100.0 * value / max) : 0;
        b.append("<div class=st-bar><span class=n>").append(esc(label)).append("</span><span class=t><i style='width:")
                .append(String.format(Locale.ROOT, "%.1f", pct)).append("%;background:#").append(String.format("%06x", color & 0xFFFFFF))
                .append("'></i></span><span class=v>").append(esc(shown)).append("</span></div>");
    }

    /** Columns, each split by service in its colour, with a legend; hovering a part says what it is. */
    private static void columnsHtml(StringBuilder b, Stacks st, String[] labels, boolean data, String cls) {
        b.append("<div class='st-cols ").append(cls).append("'>");
        for (int c = 0; c < st.parts.length; c++) {
            long sum = 0;
            for (long v : st.parts[c]) sum += v;
            b.append("<div title='").append(esc((cls.isEmpty() ? c + ":00" : labels[c]) + " · " + (data ? bytes(sum) : time(sum))))
                    .append("'><b style='height:").append(String.format(Locale.ROOT, "%.1f", 100.0 * sum / st.max)).append("%'>");
            for (int k = 0; k < st.keys.size(); k++) {
                long v = st.parts[c][k];
                if (v <= 0) continue;
                b.append("<i title='").append(esc(st.names.get(k) + " · " + (data ? bytes(v) : time(v)))).append("' style='flex:")
                        .append(v).append(";background:#").append(String.format("%06x", st.colors.get(k) & 0xFFFFFF)).append("'></i>");
            }
            b.append("</b><small>").append(esc(labels[c])).append("</small></div>");
        }
        b.append("</div><div class=st-legend>");
        for (int k = 0; k < st.keys.size(); k++) {
            b.append("<span><i style='background:#").append(String.format("%06x", st.colors.get(k) & 0xFFFFFF)).append("'></i>")
                    .append(esc(st.names.get(k))).append("</span>");
        }
        b.append("</div>");
    }
}
