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
        TextView reset = Ui.button(this, "Reset stats");
        reset.setOnClickListener(v -> Sheet.show(this, "Reset all stats?", rows -> {
            rows.add(new Sheet.Row("🗑  Yes, start again from zero", null, () -> {
                Stats.reset();
                build();
            }, false));
            rows.add(new Sheet.Row("✕  Keep them", null, () -> {
            }, false));
        }));
        head.addView(reset);
        col.addView(head);

        // Totals
        LinearLayout tiles = new LinearLayout(this);
        tiles.setPadding(0, Ui.dp(this, 14), 0, 0);
        tile(tiles, "Today", Stats.time(Stats.today()));
        tile(tiles, "Last 7 days", Stats.time(Stats.lastDays(7)));
        tile(tiles, "Last 30 days", Stats.time(Stats.lastDays(30)));
        tile(tiles, "All time", Stats.time(Stats.get("total")));
        int[] st = Stats.streaks();
        tile(tiles, "Streak", st[0] + (st[0] == 1 ? " day" : " days") + " · best " + st[1]);
        col.addView(tiles);
        int sessions = Stats.prefs().getInt("sessions", 0);
        if (sessions > 0) {
            col.addView(Ui.text(this, sessions + " sessions · " + Stats.time(Stats.get("total") / sessions) + " on average", 14, Ui.MUTED, false));
        }

        // Last 14 days
        heading("The last two weeks");
        long[] days = new long[14];
        String[] labels = new String[14];
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat dow = new java.text.SimpleDateFormat("EEE", I18n.locale());
        for (int i = 0; i < 14; i++) {
            long t = now - (13 - i) * 86_400_000L;
            days[i] = Stats.get("day:" + Stats.day(t));
            labels[i] = i == 13 ? "Today" : dow.format(t);
        }
        columns(days, labels, Ui.ACCENT);

        // Services
        heading("By service");
        List<Map.Entry<String, Long>> svc = Stats.top("svc:", 8);
        if (svc.isEmpty()) col.addView(Ui.text(this, "Watch something and it shows up here.", 15, Ui.MUTED, false));
        long svcMax = svc.isEmpty() ? 1 : svc.get(0).getValue();
        for (Map.Entry<String, Long> e : svc) {
            Service s = Service.of(e.getKey());
            if (s == null) continue;
            bar(s.label, e.getValue(), svcMax, s.color, null);
        }

        // Live, past and multi-view
        long live = Stats.get("kind:live"), past = Stats.get("kind:past"), multi = Stats.get("kind:multi");
        if (live + past + multi > 0) {
            heading("How you watch");
            long max = Math.max(live, Math.max(past, multi));
            bar("Live", live, max, 0xFFE5484D, null);
            bar("Past streams", past, max, 0xFF5EA8E3, null);
            bar("Multi-view", multi, max, 0xFFB57EDC, null);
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
                Runnable open = s == null ? null : () -> {
                    Channel c = new Channel();
                    c.service = s;
                    c.id = key.substring(colon + 1);
                    c.login = c.id;
                    c.name = Stats.channelName(key);
                    ChannelActivity.open(this, c);
                };
                bar(Stats.channelName(key), e.getValue(), max, s == null ? Ui.ACCENT : s.color, open);
            }
        }

        // Categories
        List<Map.Entry<String, Long>> cats = Stats.top("cat:", 8);
        if (!cats.isEmpty()) {
            heading("Top categories");
            long max = cats.get(0).getValue();
            for (Map.Entry<String, Long> e : cats) bar(e.getKey(), e.getValue(), max, 0xFFFFC34A, null);
        }

        // Hours
        long[] hours = new long[24];
        String[] hl = new String[24];
        long any = 0;
        for (int h = 0; h < 24; h++) {
            hours[h] = Stats.get("hour:" + h);
            hl[h] = h % 3 == 0 ? String.valueOf(h) : "";
            any += hours[h];
        }
        if (any > 0) {
            heading("When you watch (hour of the day)");
            columns(hours, hl, 0xFF5EA8E3);
        }
        View first = col.findFocus();
        if (first == null) reset.requestFocus();
    }

    private void heading(String t) {
        TextView h = Ui.text(this, t, 20, Ui.TEXT, true);
        h.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 8));
        col.addView(h);
    }

    private void tile(LinearLayout row, String label, String value) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(Ui.rounded(Ui.CARD, Ui.dp(this, 10)));
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        t.addView(Ui.text(this, label, 13, Ui.MUTED, false));
        t.addView(Ui.text(this, value, 19, Ui.TEXT, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, 0, Ui.dp(this, 10), Ui.dp(this, 8));
        row.addView(t, lp);
    }

    /** A labelled horizontal bar; focusable (and opens something) when `open` is given. */
    private void bar(String label, long value, long max, int color, Runnable open) {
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
        TextView v = Ui.text(this, Stats.time(value), 14, Ui.MUTED, false);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(Ui.dp(this, 110), ViewGroup.LayoutParams.WRAP_CONTENT));
        if (open != null) {
            row.setFocusable(true);
            row.setBackground(Ui.rounded(0x00000000, Ui.dp(this, 8)));
            row.setOnFocusChangeListener((x, f) -> row.setBackground(Ui.rounded(f ? Ui.CARD_FOCUS : 0x00000000, Ui.dp(this, 8))));
            row.setOnClickListener(x -> open.run());
        }
        col.addView(row);
    }

    /** Vertical bars with labels underneath. */
    private void columns(long[] values, String[] labels, int color) {
        long max = 1;
        for (long v : values) max = Math.max(max, v);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.BOTTOM);
        int h = Ui.dp(this, 110);
        for (int i = 0; i < values.length; i++) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            View b = new View(this);
            b.setBackground(Ui.rounded(values[i] > 0 ? color : 0xFF2A3035, Ui.dp(this, 3)));
            c.addView(b, new LinearLayout.LayoutParams(Ui.dp(this, 18), Math.max(Ui.dp(this, 2), (int) (h * values[i] / max))));
            TextView l = Ui.text(this, labels[i], 11, Ui.MUTED, false);
            l.setGravity(Gravity.CENTER);
            c.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(c, new LinearLayout.LayoutParams(0, h + Ui.dp(this, 20), 1));
        }
        col.addView(row);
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
