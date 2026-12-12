package app.rewind;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Map;

/** How much you've watched: totals, streaks, the last two weeks, services, channels, categories, hours. */
public class StatsActivity extends Activity {
    private LinearLayout col;
    private ScrollView scroll;
    /** Holds focus while reading (the charts have nothing to focus). */
    private View reading;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 48), Ui.dp(this, 24), Ui.dp(this, 48), Ui.dp(this, 40));
        scroll.addView(col);
        setContentView(scroll);
        build();
    }

    private void build() {
        Stats.flush();
        col.removeAllViews();
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(this, "Your stats", 26, Ui.ACCENT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        col.addView(head); // resetting is in Settings → History & storage
        reading = new View(this);
        reading.setFocusable(true);
        col.addView(reading, new LinearLayout.LayoutParams(1, 1));

        // Totals
        LinearLayout tiles = new LinearLayout(this);
        tiles.setPadding(0, Ui.dp(this, 14), 0, 0);
        tile(tiles, "Today", Stats.time(Stats.today()));
        tile(tiles, "Last 7 days", Stats.time(Stats.lastDays(7)));
        tile(tiles, "Last 30 days", Stats.time(Stats.lastDays(30)));
        tile(tiles, "All time", Stats.time(Stats.get("total")));
        int sessions = Stats.prefs().getInt("sessions", 0);
        if (sessions > 0) tile(tiles, "Sessions", String.valueOf(sessions), Stats.time(Stats.get("total") / sessions) + " " + I18n.t("on average"));
        addTiles(tiles);
        int[] st = Stats.streaks();
        LinearLayout streaks = new LinearLayout(this);
        tile(streaks, "Streak", I18n.days(st[0]));
        tile(streaks, "Best streak", I18n.days(st[1]));
        addTiles(streaks);

        // Last 14 days
        heading("The last two weeks");
        String[] dates = new String[14], labels = new String[14];
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat dow = new java.text.SimpleDateFormat("EEE", I18n.locale());
        for (int i = 0; i < 14; i++) {
            long t = now - (13 - i) * 86_400_000L;
            dates[i] = Stats.day(t);
            labels[i] = i == 13 ? "Today" : dow.format(t);
        }
        columns(Stats.stacks("day:", "dsvc:", dates), labels);

        // Data used
        Stats.sampleData();
        heading("Data used");
        LinearLayout data = new LinearLayout(this);
        tile(data, "Today", Stats.bytes(Stats.dataToday()));
        tile(data, "Last 7 days", Stats.bytes(Stats.dataLastDays(7)));
        tile(data, "Last 30 days", Stats.bytes(Stats.dataLastDays(30)));
        tile(data, "All time", Stats.bytes(Stats.get("net:total")));
        addTiles(data);
        columns(Stats.stacks("net:day:", "net:dsvc:", dates), labels);
        List<Map.Entry<String, Long>> net = Stats.top("net:svc:", 8);
        long browse = Stats.get("net:browse");
        long netMax = Math.max(browse, net.isEmpty() ? 0 : net.get(0).getValue());
        for (Map.Entry<String, Long> e : net) {
            Service s = Service.tryOf(e.getKey());
            if (s != null) bar(s.label, e.getValue(), netMax, s.color, Stats.bytes(e.getValue()) + Stats.pct(e.getValue(), Stats.get("net:total")));
        }
        long chatNet = Stats.get("net:chat");
        if (chatNet > 0) bar("Chat", chatNet, Math.max(netMax, chatNet), Stats.CHAT_COLOR, Stats.bytes(chatNet) + Stats.pct(chatNet, Stats.get("net:total")));
        if (browse > 0) bar("Browsing", browse, Math.max(netMax, chatNet), 0xFF8B949E, Stats.bytes(browse) + Stats.pct(browse, Stats.get("net:total")));
        if (Stats.get("net:total") == 0) col.addView(Ui.text(this, "Counted from now on, while Rewind is open.", 14, Ui.MUTED, false));

        // Services
        heading("Watch duration by service");
        List<Map.Entry<String, Long>> svc = Stats.top("svc:", 8);
        if (svc.isEmpty()) col.addView(Ui.text(this, "Watch something and it shows up here.", 15, Ui.MUTED, false));
        long svcMax = svc.isEmpty() ? 1 : svc.get(0).getValue();
        for (Map.Entry<String, Long> e : svc) {
            Service s = Service.of(e.getKey());
            if (s == null) continue;
            bar(s.label, e.getValue(), svcMax, s.color, Stats.time(e.getValue()) + Stats.pct(e.getValue(), Stats.get("total")));
        }

        // Live, past and multi-view
        long live = Stats.get("kind:live"), past = Stats.get("kind:past"), multi = Stats.get("kind:multi");
        if (live + past + multi > 0) {
            heading("How you watch");
            long max = Math.max(live, Math.max(past, multi));
            long all = live + past + multi;
            bar("Live", live, max, 0xFFE5484D, Stats.time(live) + Stats.pct(live, all));
            bar("Past streams", past, max, 0xFF5EA8E3, Stats.time(past) + Stats.pct(past, all));
            bar("Multi-view", multi, max, 0xFFB57EDC, Stats.time(multi) + Stats.pct(multi, all));
        }

        // Channels
        List<Map.Entry<String, Long>> ch = Stats.top("ch:", 10);
        if (!ch.isEmpty()) {
            heading("Most watched channels");
            long max = ch.get(0).getValue();
            for (Map.Entry<String, Long> e : ch) {
                String key = e.getKey();
                int colon = key.indexOf(':');
                if (colon < 0) continue;
                Service s = Service.tryOf(key.substring(0, colon));
                bar(Stats.channelName(key), e.getValue(), max, s == null ? Ui.ACCENT : s.color, Stats.time(e.getValue()) + Stats.pct(e.getValue(), Stats.get("total")));
            }
        }

        // Categories
        List<Map.Entry<String, Long>> cats = Stats.top("cat:", 8);
        if (!cats.isEmpty()) {
            heading("Top categories");
            long max = cats.get(0).getValue();
            for (Map.Entry<String, Long> e : cats) bar(e.getKey(), e.getValue(), max, 0xFFFFC34A, Stats.time(e.getValue()) + Stats.pct(e.getValue(), Stats.get("total")));
        }

        // Hours
        String[] hk = new String[24], hl = new String[24];
        long any = 0;
        for (int h = 0; h < 24; h++) {
            hk[h] = String.valueOf(h);
            hl[h] = h % 3 == 0 ? hk[h] : "";
            any += Stats.get("hour:" + h);
        }
        if (any > 0) {
            heading("When you watch (hour of the day)");
            columns(Stats.stacks("hour:", "hsvc:", hk), hl);
        }
        reading.requestFocus();
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    private void heading(String t) {
        TextView h = Ui.text(this, t, 20, Ui.TEXT, true);
        h.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 8));
        col.addView(h);
    }

    /** Tiles per row everywhere, so every tile is the same width. */
    private static final int TILES_PER_ROW = 5;

    private void tile(LinearLayout row, String label, String value) {
        tile(row, label, value, null);
    }

    /** A tile; every tile keeps room for a second line, so all are the same height. */
    private void tile(LinearLayout row, String label, String value, String sub) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(Ui.rounded(Ui.CARD, Ui.dp(this, 10)));
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        t.addView(Ui.text(this, label, 13, Ui.MUTED, false));
        t.addView(Ui.text(this, value, 19, Ui.TEXT, true));
        TextView s = Ui.rawText(this, sub == null ? " " : sub, 12, Ui.MUTED, false);
        if (sub == null) s.setVisibility(View.INVISIBLE);
        t.addView(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1); // tiles in a row are as tall as the tallest
        lp.setMargins(0, 0, Ui.dp(this, 10), Ui.dp(this, 8));
        row.addView(t, lp);
    }

    /** Adds the row, with empty slots after its tiles so they're as wide as in a full row. */
    private void addTiles(LinearLayout row) {
        // One empty slot per missing tile, spaced exactly like a tile, so the columns line up row to row.
        for (int i = row.getChildCount(); i < TILES_PER_ROW; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(0, 0, Ui.dp(this, 10), Ui.dp(this, 8));
            row.addView(new View(this), lp);
        }
        col.addView(row);
    }

    /** A labelled horizontal bar (not focusable: the page scrolls past it). */
    private void bar(String label, long value, long max, int color, String shown) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        TextView name = Ui.text(this, label, 15, Ui.TEXT, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(name, new LinearLayout.LayoutParams(Ui.dp(this, 220), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout track = new LinearLayout(this);
        View fill = new View(this);
        fill.setBackground(Ui.rounded(color, Ui.dp(this, 4)));
        float frac = max > 0 && value > 0 ? Math.max(0.01f, value / (float) max) : 0;
        track.addView(fill, new LinearLayout.LayoutParams(0, Ui.dp(this, 14), frac));
        track.addView(new View(this), new LinearLayout.LayoutParams(0, Ui.dp(this, 14), 1 - frac));
        row.addView(track, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView v = Ui.rawText(this, shown, 14, Ui.MUTED, false);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(Ui.dp(this, 170), ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(row);
    }

    /** Vertical bars with labels underneath, each split by service in its colour, and a legend. */
    private void columns(Stats.Stacks st, String[] labels) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.BOTTOM);
        int h = Ui.dp(this, 110);
        for (int i = 0; i < st.parts.length; i++) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            long sum = 0;
            for (long v : st.parts[i]) sum += v;
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setBackground(Ui.rounded(0xFF2A3035, Ui.dp(this, 3)));
            b.setClipToOutline(true); // the parts get the bar's rounded corners
            for (int k = st.keys.size() - 1; k >= 0; k--) { // first service at the bottom
                if (st.parts[i][k] <= 0) continue;
                View part = new View(this);
                part.setBackgroundColor(st.colors.get(k));
                b.addView(part, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, st.parts[i][k]));
            }
            c.addView(b, new LinearLayout.LayoutParams(Ui.dp(this, 18), Math.max(Ui.dp(this, 2), (int) (h * sum / st.max))));
            TextView l = Ui.text(this, labels[i], 11, Ui.MUTED, false);
            l.setGravity(Gravity.CENTER);
            c.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(c, new LinearLayout.LayoutParams(0, h + Ui.dp(this, 20), 1));
        }
        col.addView(row);
        if (st.keys.isEmpty()) return;
        LinearLayout legend = new LinearLayout(this);
        legend.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), 0, 0);
        for (int k = 0; k < st.keys.size(); k++) {
            View dot = new View(this);
            dot.setBackground(Ui.rounded(st.colors.get(k), Ui.dp(this, 3)));
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Ui.dp(this, 10), Ui.dp(this, 10));
            dp.gravity = Gravity.CENTER_VERTICAL;
            dp.setMargins(0, 0, Ui.dp(this, 6), 0);
            legend.addView(dot, dp);
            TextView n = Ui.text(this, st.names.get(k), 13, Ui.MUTED, false);
            n.setPadding(0, 0, Ui.dp(this, 18), 0);
            legend.addView(n);
        }
        col.addView(legend);
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (Sheet.key(this, e)) return true;
        int k = e.getKeyCode();
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN || k == android.view.KeyEvent.KEYCODE_DPAD_UP)) {
            // Mostly charts with nothing to focus: scroll the page when focus has nowhere to go.
            View f = getCurrentFocus();
            View next = f == null ? null : f.focusSearch(k == android.view.KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : View.FOCUS_UP);
            if (next == null || !scroll.getGlobalVisibleRect(new android.graphics.Rect()) || !isShown(next)) {
                scroll.smoothScrollBy(0, (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1) * Ui.dp(this, 220));
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    /** Is the view (to receive focus) on screen? Otherwise scroll first. */
    private boolean isShown(View v) {
        android.graphics.Rect r = new android.graphics.Rect();
        return v.getGlobalVisibleRect(r) && r.height() >= v.getHeight() / 2;
    }
}
