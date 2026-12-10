package app.rewind;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Accounts for each service, and settings. */
public class SettingsActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Store store;
    private LinearLayout col;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        store = new Store(this);
        ScrollView scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 48), Ui.dp(this, 24), Ui.dp(this, 48), Ui.dp(this, 32));
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    /** Where focus goes after the next rebuild, when a panel was in front (-1: keep the focused item). */
    private int focusAfter = -1;

    private void build() {
        int focusIndex = -1;
        if (getCurrentFocus() != null && getCurrentFocus().getTag() instanceof Integer) focusIndex = (Integer) getCurrentFocus().getTag();
        if (focusAfter >= 0) {
            focusIndex = focusAfter;
            focusAfter = -1;
        }
        col.removeAllViews();
        col.addView(Ui.text(this, "Services", 22, Ui.TEXT, true));
        col.addView(Ui.text(this, "Choose whose streams appear in Continue watching, Following, Live now, search and multi-view.", 13, Ui.MUTED, false));
        int idx = 0;
        for (Service s : Service.values()) {
            idx = toggle(s, s.label, Provider.shown(s), on -> {
                if (!on) {
                    int shown = 0;
                    for (Service x : Service.values()) if (Provider.shown(x)) shown++;
                    if (shown <= 1) {
                        Toast.makeText(this, "Keep at least one service", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                Provider.setShown(s, on);
            }, idx);
        }

        idx = homeSection(idx);

        idx = namesSection(idx);
        idx = twitchSection(idx);

        TextView h = Ui.text(this, "Chat replay", 22, Ui.TEXT, true);
        h.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 4));
        col.addView(h);
        col.addView(Ui.text(this, "Shown beside past streams where the site keeps chat (Kick, and YouTube streams). Hold OK while watching to change these for the stream you are on.", 13, Ui.MUTED, false));
        idx = toggle("Show chat beside past streams", store.chatVisible(), on -> store.setChatVisible(on), idx);
        idx = toggle("Clear background, over the video", store.chatClear(), on -> store.setChatClear(on), idx);
        idx = toggle("Hide messages that are only emotes or emoji", store.hideEmoteOnly(), on -> store.setHideEmoteOnly(on), idx);

        idx = heading("Watching", null, idx);
        idx = toggle("Live chat beside live streams", store.liveChat(), on -> store.setLiveChat(on), idx);
        idx = toggle("Play the next past stream when one ends", store.autoNext(), on -> store.setAutoNext(on), idx);
        idx = action("🏃  Catch-up speed: " + WebPlayer.speedLabel(store.catchUpSpeed()), "How fast \"Catch up to live\" plays until you reach live", () -> {
            float next = WebPlayer.nextSpeed(store.catchUpSpeed());
            store.setCatchUpSpeed(next == 1f ? 1.25f : next); // 1.25× → 1.5× → 1.75× → 2× → 1.25×
            build();
        }, idx);
        idx = toggle("Pop-up when a channel you follow goes live", Alerts.enabled(), Alerts::setEnabled, idx);
        idx = action("🚀  When Rewind starts: " + startLabel(store.startScreen()), null, () -> {
            List<String> opts = new ArrayList<>(Arrays.asList("home", "last"));
            for (Store.Lineup l : store.lineups()) opts.add("lineup:" + l.name);
            int i = opts.indexOf(store.startScreen());
            store.setStartScreen(opts.get((i + 1) % opts.size()));
            build();
        }, idx);
        idx = action("📶  Highest quality: " + (store.maxQuality() == 0 ? "Best available" : store.maxQuality() + "p"), "For a single stream; lower it on a slow connection", () -> {
            int[] steps = {0, 1080, 720, 480};
            int i = 0;
            for (int k = 0; k < steps.length; k++) if (steps[k] == store.maxQuality()) i = k;
            store.setMaxQuality(steps[(i + 1) % steps.length]);
            build();
        }, idx);
        idx = action("🔢  Live now order: " + liveSortLabel(store.liveSort()), null, () -> {
            String[] o = {"viewers", "newest", "name"};
            int i = Arrays.asList(o).indexOf(store.liveSort());
            store.setLiveSort(o[(i + 1) % o.length]);
            build();
        }, idx);
        idx = action("🔠  Chat text size: " + chatSizeLabel(store.chatSize()), "Chat replay beside past streams", () -> {
            int[] steps = {11, 13, 16, 19};
            int i = 1;
            for (int k = 0; k < steps.length; k++) if (steps[k] == store.chatSize()) i = k;
            store.setChatSize(steps[(i + 1) % steps.length]);
            build();
        }, idx);
        int rh = Stats.reminderHours();
        idx = action("⏰  Watch-time reminder: " + (rh == 0 ? "Off" : "after " + rh + (rh == 1 ? " hour" : " hours") + " a day"), "A pop-up once a day when you've watched that long", () -> {
            Stats.setReminderHours((Stats.reminderHours() + 1) % 5);
            build();
        }, idx);
        idx = action("📊  Your stats", "Watch time, streaks, top channels and more", () -> startActivity(new android.content.Intent(this, StatsActivity.class)), idx);
        List<Store.Followed> hiddenList = store.hiddenChannels();
        idx = action("🙈  Hidden channels (" + hiddenList.size() + ")", hiddenList.isEmpty() ? "Hide a channel from its page to stop it being suggested" : "Choose one to show it again", () -> {
            if (store.hiddenChannels().isEmpty()) return;
            Sheet.show(this, "Hidden channels", rows -> {
                for (Store.Followed f : store.hiddenChannels()) {
                    rows.add(new Sheet.Row("👁  " + f.name, f.service.label + " · show again", () -> {
                        Channel c = new Channel();
                        c.service = f.service;
                        c.id = f.id;
                        store.setHidden(c, false);
                        build();
                    }, false));
                }
            });
        }, idx);

        idx = heading("Phone & computer", "Type, open links, search, enter keys and back up Rewind from any browser on your network.", idx);
        idx = action("📱  Open browser helper", "Shows QR code and address (http://<tv-ip>:13390/rewind)", () -> PhoneActivity.open(this), idx);

        idx = heading("Your API keys", "Twitch needs a client ID (and a sign-in or client secret). A YouTube API key is optional. Open the address in a computer or phone browser to paste them in; they stay on this TV.", idx);
        boolean anyEntered = false;
        for (String k : Keys.ALL) {
            String state = Keys.get(k).isEmpty() ? "Not set" : Keys.entered(k) ? "Entered on this TV" : "Built into the app";
            if (Keys.entered(k)) anyEntered = true;
            TextView t = Ui.text(this, Keys.label(k) + "  ·  " + state, 15, Keys.get(k).isEmpty() ? Ui.MUTED : Ui.TEXT, false);
            t.setPadding(0, Ui.dp(this, 8), 0, 0);
            col.addView(t);
        }
        idx = action("🔑  Enter keys from a computer or phone", null, () -> PhoneActivity.open(this), idx);
        if (anyEntered) idx = action("Remove the keys entered on this TV", null, () -> {
            for (String k : Keys.ALL) Keys.set(k, "");
            build();
        }, idx);

        android.view.View v = col.findViewWithTag(Math.max(0, focusIndex));
        if (v == null) v = col.findViewWithTag(0);
        if (v != null) v.requestFocus();
    }

    /** Follow channels by typing their names, separated by commas, one box per service. */
    private int namesSection(int idx) {
        idx = heading("Add channels by name", "Type names separated by commas (e.g. xqc, adinross), then Add. Easier from a computer or phone: open Phone.", idx);
        for (Service s : Service.values()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 10), 0, 0);
            row.addView(Ui.serviceChip(this, s, 14));
            android.widget.EditText field = new android.widget.EditText(this);
            field.setHint(s == Service.YOUTUBE ? "@handle, @handle" : s == Service.RUMBLE ? "ChannelName, ChannelName" : "username, username");
            field.setHintTextColor(Ui.MUTED);
            field.setTextColor(Ui.TEXT);
            field.setTextSize(16);
            field.setSingleLine(true);
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            field.setBackground(Ui.rounded(Ui.CARD, Ui.dp(this, 8)));
            field.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            field.setTag(idx++);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            flp.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 12), 0);
            row.addView(field, flp);
            TextView go = Ui.button(this, "Add");
            go.setTag(idx++);
            go.setOnClickListener(v -> {
                String names = field.getText().toString().trim();
                if (names.isEmpty()) return;
                Toast.makeText(this, "Adding…", Toast.LENGTH_SHORT).show();
                io.execute(() -> {
                    String msg = Importer.run(names, s.name().toLowerCase(java.util.Locale.ROOT));
                    main.post(() -> {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        if (msg.startsWith("Imported") || msg.startsWith("All")) field.setText("");
                    });
                });
            });
            field.setOnEditorActionListener((v, id, e) -> {
                go.requestFocus();
                return false;
            });
            row.addView(go);
            col.addView(row);
        }
        idx = action("📥  More ways to import", "Lists, links, Google Takeout for YouTube, Kick and Rumble pages, from a browser", () -> PhoneActivity.open(this), idx);
        return idx;
    }

    /** Twitch's API needs a token: a sign-in with a code, or a client ID + secret. */
    private int twitchSection(int idx) {
        idx = heading("Twitch", "Twitch needs a one-time setup before it can search or show streams: your Twitch client ID, then sign in with a code (or enter a client secret instead). See the README.", idx);
        TwitchProvider p = (TwitchProvider) Provider.of(Service.TWITCH);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        row.addView(Ui.serviceChip(this, Service.TWITCH, 14));
        boolean hasId = !Keys.get(Keys.TWITCH_CLIENT_ID).isEmpty();
        String status = !hasId ? "Add your Twitch client ID first"
                : p.hasSecret() ? "Ready · using your client ID and secret"
                : p.signedIn() ? "Signed in · ready" : "Ready to sign in";
        TextView st = Ui.text(this, status, 14, Ui.MUTED, false);
        st.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        row.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView b;
        if (!hasId) {
            b = Ui.button(this, "Set up keys");
            b.setOnClickListener(v -> PhoneActivity.open(this));
        } else if (p.hasSecret()) {
            b = null;
        } else if (p.signedIn()) {
            b = Ui.button(this, "Sign out");
            b.setOnClickListener(v -> {
                p.signOut();
                Toast.makeText(this, "Signed out of Twitch", Toast.LENGTH_SHORT).show();
                build();
            });
        } else {
            b = Ui.button(this, "Sign in");
            b.setOnClickListener(v -> CodeLogin.open(this, Service.TWITCH));
        }
        if (b != null) {
            b.setTag(idx++);
            row.addView(b);
        }
        col.addView(row);
        return idx;
    }

    private interface Setter {
        void set(boolean on);
    }

    private int toggle(String label, boolean value, Setter setter, int idx) {
        return toggle(null, label, value, setter, idx);
    }

    /** The home screen's rows, in order: choose one to move it or hide it. */
    private int homeSection(int idx) {
        idx = heading("Home screen rows", "Choose a row to move it up or down, or to hide it.", idx);
        List<String> order = store.homeRows();
        final int first = idx;
        for (int i = 0; i < order.size(); i++) {
            String id = order.get(i);
            final int pos = i;
            boolean shown = store.homeRowShown(id);
            idx = action((i + 1) + ".  " + Store.homeRowLabel(id), shown ? null : "Hidden", () -> Sheet.show(this, Store.homeRowLabel(id), rows -> {
                if (pos > 0) rows.add(new Sheet.Row("▲  Move up", null, () -> moveRow(order, pos, pos - 1, first), false));
                if (pos < order.size() - 1) rows.add(new Sheet.Row("▼  Move down", null, () -> moveRow(order, pos, pos + 1, first), false));
                if (pos > 0) rows.add(new Sheet.Row("⏫  Move to the top", null, () -> moveRow(order, pos, 0, first), false));
                if (pos < order.size() - 1) rows.add(new Sheet.Row("⏬  Move to the bottom", null, () -> moveRow(order, pos, order.size() - 1, first), false));
                rows.add(new Sheet.Row(shown ? "🙈  Hide this row" : "👁  Show this row", null, () -> {
                    store.setHomeRowShown(id, !shown);
                    focusAfter = first + pos;
                    build();
                }, false));
            }), idx);
        }
        idx = action("Reset to the usual order", null, () -> {
            store.setHomeRows(new ArrayList<>(Arrays.asList(Store.HOME_ROWS)));
            for (String id : Store.HOME_ROWS) store.setHomeRowShown(id, true);
            focusAfter = first;
            build();
        }, idx);
        return idx;
    }

    private static String startLabel(String s) {
        if (s.equals("last")) return "Last live channel";
        if (s.startsWith("lineup:")) return "Line-up \"" + s.substring(7) + "\"";
        return "Home";
    }

    private static String liveSortLabel(String s) {
        return s.equals("newest") ? "Most recently started" : s.equals("name") ? "By name" : "Most viewers";
    }

    private static String chatSizeLabel(int sp) {
        return sp <= 11 ? "Small" : sp <= 13 ? "Medium" : sp <= 16 ? "Large" : "Extra large";
    }

    private void moveRow(List<String> order, int from, int to, int firstIdx) {
        List<String> o = new ArrayList<>(order);
        o.add(to, o.remove(from));
        store.setHomeRows(o);
        focusAfter = firstIdx + to;
        build();
    }

    private int heading(String title, String sub, int idx) {
        TextView h = Ui.text(this, title, 22, Ui.TEXT, true);
        h.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 4));
        col.addView(h);
        if (sub != null) col.addView(Ui.text(this, sub, 13, Ui.MUTED, false));
        return idx;
    }

    private int action(String label, String sub, Runnable r, int idx) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);
        TextView b = Ui.button(this, label);
        b.setTag(idx);
        b.setOnClickListener(v -> r.run());
        row.addView(b);
        if (sub != null) {
            TextView t = Ui.text(this, sub, 14, Ui.MUTED, false);
            t.setPadding(Ui.dp(this, 14), 0, 0, 0);
            row.addView(t);
        }
        col.addView(row);
        return idx + 1;
    }

    private int toggle(Service chip, String label, boolean value, Setter setter, int idx) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 10), 0, 0);
        if (chip != null) {
            row.addView(Ui.serviceChip(this, chip, 14));
            label = value ? "Shown" : "Hidden";
        }
        TextView t = Ui.text(this, label, 16, chip != null && !value ? Ui.MUTED : Ui.TEXT, false);
        if (chip != null) t.setPadding(Ui.dp(this, 14), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView b = Ui.button(this, value ? "On" : "Off");
        b.setTag(idx);
        b.setMinWidth(Ui.dp(this, 90));
        b.setOnClickListener(v -> {
            setter.set(!value);
            build();
        });
        if (chip != null) b.setText(value ? "On" : "Off");
        row.addView(b);
        col.addView(row);
        return idx + 1;
    }
}
