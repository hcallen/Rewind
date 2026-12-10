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

    private void build() {
        int focusIndex = -1;
        if (getCurrentFocus() != null && getCurrentFocus().getTag() instanceof Integer) focusIndex = (Integer) getCurrentFocus().getTag();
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

        TextView acc = Ui.text(this, "Accounts", 22, Ui.TEXT, true);
        acc.setPadding(0, Ui.dp(this, 28), 0, 0);
        col.addView(acc);
        col.addView(Ui.text(this, "Sign in with a code to bring in your Twitch and YouTube follows. Kick and Rumble work without an account.", 13, Ui.MUTED, false));
        for (Service s : new Service[]{Service.TWITCH, Service.YOUTUBE}) {
            Provider p = Provider.of(s);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            row.addView(Ui.serviceChip(this, s, 14));
            boolean signedIn = p.signedIn();
            int n = store.accountFollowed(s).size();
            String status;
            if (signedIn) status = "Signed in" + (n > 0 ? " · " + n + " followed channels" : "");
            else if (!p.ready()) status = p.notReadyReason();
            else status = "Not signed in · " + s.label + " works without an account";
            TextView st = Ui.text(this, status, 14, Ui.MUTED, false);
            st.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            row.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            boolean configured = s == Service.TWITCH
                    ? ((TwitchProvider) p).auth().configured()
                    : ((YouTubeProvider) p).auth().configured();
            if (signedIn) {
                TextView upd = Ui.button(this, "Update follows");
                upd.setTag(idx++);
                upd.setOnClickListener(v -> sync(s));
                row.addView(upd);
                TextView out = Ui.button(this, "Sign out");
                out.setTag(idx++);
                out.setOnClickListener(v -> {
                    p.signOut();
                    store.clearAccountFollowed(s);
                    Toast.makeText(this, "Signed out of " + s.label, Toast.LENGTH_SHORT).show();
                    build();
                });
                row.addView(out, Ui.gap(this));
            } else if (configured) {
                TextView in = Ui.button(this, "Sign in");
                in.setTag(idx++);
                in.setOnClickListener(v -> CodeLogin.open(this, s));
                row.addView(in);
            }
            col.addView(row);
        }

        idx = importSection(idx);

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
        idx = toggle("Pop-up when a channel you follow goes live", Alerts.enabled(), Alerts::setEnabled, idx);

        idx = heading("Phone & computer", "Type, open links, search, enter keys and back up Rewind from any browser on your network.", idx);
        idx = action("📱  Open browser helper", "Shows QR code and address (http://<tv-ip>:13390/rewind)", () -> PhoneActivity.open(this), idx);

        idx = heading("Your API keys", "For signing in to Twitch and YouTube. Open the address in a computer or phone browser to paste them in; they stay on this TV.", idx);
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

    /** Import the channels an account follows, from just its username (YouTube's public subscriptions). */
    private int importSection(int idx) {
        TextView h = Ui.text(this, "Import by username", 22, Ui.TEXT, true);
        h.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 4));
        col.addView(h);
        col.addView(Ui.text(this, "Enter a YouTube @handle to add the channels it subscribes to, with no sign-in. Its subscriptions need to be public.", 13, Ui.MUTED, false));
        Service s = Service.YOUTUBE;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 12), 0, 0);
        row.addView(Ui.serviceChip(this, s, 14));
        String from = store.importedFrom(s);
        if (!from.isEmpty()) {
            TextView st = Ui.text(this, "Imported from " + from + " · " + store.importedFollowed(s).size() + " channels", 14, Ui.MUTED, false);
            st.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            row.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView upd = Ui.button(this, "Update");
            upd.setTag(idx++);
            upd.setOnClickListener(v -> runImport(s, from));
            row.addView(upd);
            TextView rm = Ui.button(this, "Remove");
            rm.setTag(idx++);
            rm.setOnClickListener(v -> {
                store.clearImported(s);
                build();
            });
            row.addView(rm, Ui.gap(this));
        } else if (!YouTubeProvider.hasKey() && !Provider.of(s).signedIn()) {
            TextView st = Ui.text(this, "Needs a Google API key (see README), or sign in to YouTube above", 14, Ui.MUTED, false);
            st.setPadding(Ui.dp(this, 14), 0, 0, 0);
            row.addView(st);
        } else {
            android.widget.EditText field = new android.widget.EditText(this);
            field.setHint("@handle");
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
            TextView go = Ui.button(this, "Import");
            go.setTag(idx++);
            go.setOnClickListener(v -> {
                String handle = field.getText().toString().trim();
                if (!handle.isEmpty()) runImport(s, handle);
            });
            field.setOnEditorActionListener((v, id, e) -> {
                go.requestFocus();
                return false;
            });
            row.addView(go);
        }
        col.addView(row);
        return idx;
    }

    private void runImport(Service s, String handle) {
        Toast.makeText(this, "Reading " + handle + "'s subscriptions…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            String msg;
            try {
                java.util.List<Store.Followed> list = ((YouTubeProvider) Provider.of(s)).publicFollows(handle);
                String h = handle.startsWith("@") || handle.contains("/") ? handle : "@" + handle;
                store.setImported(s, h, list);
                msg = list.size() + " channels imported from " + h;
            } catch (Exception e) {
                msg = "Couldn't import: " + e.getMessage();
            }
            final String m = msg;
            main.post(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                build();
            });
        });
    }

    private interface Setter {
        void set(boolean on);
    }

    private int toggle(String label, boolean value, Setter setter, int idx) {
        return toggle(null, label, value, setter, idx);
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

    private void sync(Service s) {
        Toast.makeText(this, "Updating " + s.label + " follows…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            String msg;
            try {
                java.util.List<Store.Followed> list = Provider.of(s).accountFollows();
                store.setAccountFollowed(s, list);
                msg = list.size() + " followed " + s.label + " channels";
            } catch (Exception e) {
                msg = "Couldn't update " + s.label + " follows: " + e.getMessage();
            }
            final String m = msg;
            main.post(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                build();
            });
        });
    }
}
