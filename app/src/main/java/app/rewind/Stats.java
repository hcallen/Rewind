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
    }

    /** Counts watch time for one player while it is on screen. */
    static final class Ticker {
        private static final long EVERY_MS = 5_000;
        private final Source source;
        private final Handler main = new Handler(Looper.getMainLooper());
        private long last;
        private boolean counted;
        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                long now = SystemClock.elapsedRealtime();
                long d = now - last;
                last = now;
                try {
                    Item it = source.item();
                    if (it != null && it.service != null && source.playing() && d > 0 && d < 3 * EVERY_MS) {
                        if (!counted) {
                            counted = true;
                            addSession();
                        }
                        add(it, d);
                    }
                } catch (Exception ignored) {
                }
                main.postDelayed(this, EVERY_MS);
            }
        };

        Ticker(Source source) {
            this.source = source;
        }

        void start() {
            main.removeCallbacks(tick);
            last = SystemClock.elapsedRealtime();
            main.postDelayed(tick, EVERY_MS);
        }

        void stop() {
            main.removeCallbacks(tick);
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
        bump("hour:" + Calendar.getInstance().get(Calendar.HOUR_OF_DAY), ms);
        bump("total", ms);
        if (!it.channelKey.isEmpty()) {
            bump("ch:" + it.channelKey, ms);
            bump("wch:" + week(now) + "|" + it.channelKey, ms);
            if (!it.channelName.isEmpty()) names.put("chn:" + it.channelKey, it.channelName);
        }
        if (it.category != null && !it.category.isEmpty()) bump("cat:" + it.category, ms);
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
        // Weekly channel totals are only needed for the recap: keep the last few weeks.
        String keep1 = week(System.currentTimeMillis()), keep2 = week(System.currentTimeMillis() - 7 * 86_400_000L);
        for (String k : p.getAll().keySet()) {
            if (k.startsWith("wch:") && !k.startsWith("wch:" + keep1 + "|") && !k.startsWith("wch:" + keep2 + "|")) e.remove(k);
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
        prefs().edit().clear().apply();
    }

    /** "3 h 20 m", "45 m" or "under a minute". */
    static String time(long ms) {
        long m = ms / 60_000;
        if (m < 1) return ms > 0 ? I18n.t("under a minute") : I18n.f("%d m", 0);
        return m >= 60 ? I18n.f("%d h %d m", m / 60, m % 60) : I18n.f("%d m", m);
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
    static String summaryHtml() {
        StringBuilder b = new StringBuilder();
        b.append("Today ").append(time(today())).append(" · last 7 days ").append(time(lastDays(7)))
                .append(" · all time ").append(time(get("total")));
        List<Map.Entry<String, Long>> top = top("ch:", 5);
        if (!top.isEmpty()) {
            b.append("<br>Most watched: ");
            for (int i = 0; i < top.size(); i++) {
                if (i > 0) b.append(", ");
                b.append(android.text.Html.escapeHtml(channelName(top.get(i).getKey()))).append(" (").append(time(top.get(i).getValue())).append(')');
            }
        }
        return b.toString();
    }
}
