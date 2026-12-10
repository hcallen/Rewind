package app.rewind;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Home: Continue watching, Following, Live now; every service mixed together. */
public class MainActivity extends Activity {
    private static final long ACCOUNT_SYNC_MS = 15 * 60 * 1000;

    private final ExecutorService io = Executors.newFixedThreadPool(6);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ImageLoader images;
    private Store store;

    private LinearLayout continueRow, followRow, liveRow;
    private TextView liveStatus;
    private boolean liveLoading;
    private boolean firstFocusDone;
    private long lastFollowLoad;
    private boolean syncing;
    /** Latest live status of followed channels, by Channel.key(). */
    private Map<String, Channel> fresh;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        images = new ImageLoader();
        store = new Store(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 40));
        col.setClipChildren(false);
        scroll.addView(col);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 48), 0, Ui.dp(this, 48), Ui.dp(this, 4));
        TextView name = Ui.text(this, "Rewind", 24, Ui.ACCENT, true);
        header.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView search = Ui.button(this, "Search");
        search.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class)));
        header.addView(search);
        TextView settings = Ui.button(this, "Settings");
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        header.addView(settings, Ui.gap(this));
        TextView refresh = Ui.button(this, "Refresh");
        refresh.setOnClickListener(v -> {
            syncAccounts(true);
            loadLive();
        });
        header.addView(refresh, Ui.gap(this));
        col.addView(header);

        continueRow = Ui.row(this, col, "Continue watching");
        followRow = Ui.row(this, col, "Following");
        liveRow = Ui.row(this, col, "Live now");
        liveStatus = Ui.message(this, "Loading…");
        col.addView(liveStatus);

        setContentView(scroll);
        loadLive();
    }

    @Override
    protected void onResume() {
        super.onResume();
        String shown = shownServices();
        if (lastShown != null && !lastShown.equals(shown)) {
            lastShown = shown;
            fillContinue();
            loadFollowing();
            loadLive();
            return;
        }
        lastShown = shown;
        fillContinue();
        if (!syncAccounts(false)) {
            if (System.currentTimeMillis() - lastFollowLoad > 60_000) loadFollowing();
            else fillFollowing();
        }
    }

    private String lastShown;

    private static String shownServices() {
        StringBuilder b = new StringBuilder();
        for (Service s : Service.values()) if (Provider.shown(s)) b.append(s.name()).append(',');
        return b.toString();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        images.shutdown();
        super.onDestroy();
    }

    // ---------------- accounts ----------------

    /** Re-reads followed channels from signed-in accounts (when due, or always), then the Following row. */
    private boolean syncAccounts(boolean force) {
        if (syncing) return true;
        List<Service> due = new ArrayList<>();
        for (Service s : Service.values()) {
            Provider p = Provider.of(s);
            if (p.signedIn() && p.ready() && (force || System.currentTimeMillis() - store.accountSyncedAt(s) > ACCOUNT_SYNC_MS)) due.add(s);
        }
        // Follow lists imported by username are re-read now and then too.
        List<Service> imports = new ArrayList<>();
        for (Service s : Service.values()) {
            if (!store.importedFrom(s).isEmpty() && (force || System.currentTimeMillis() - store.importedAt(s) > ACCOUNT_SYNC_MS)) imports.add(s);
        }
        if (due.isEmpty() && imports.isEmpty()) {
            if (force) loadFollowing();
            return false;
        }
        syncing = true;
        io.execute(() -> {
            List<String> errors = new ArrayList<>();
            for (Service s : due) {
                try {
                    store.setAccountFollowed(s, Provider.of(s).accountFollows());
                } catch (Http.HttpError e) {
                    if (e.code == 401 || e.code == 403) {
                        Provider.of(s).signOut();
                        errors.add(s.label + ": your sign-in has ended; sign in again in Settings");
                    } else errors.add(s.label + ": " + e.getMessage());
                } catch (Exception e) {
                    errors.add(s.label + ": " + e.getMessage());
                }
            }
            for (Service s : imports) {
                try {
                    if (s == Service.YOUTUBE) store.setImported(s, store.importedFrom(s), ((YouTubeProvider) Provider.of(s)).publicFollows(store.importedFrom(s)));
                } catch (Exception e) {
                    errors.add(s.label + " (" + store.importedFrom(s) + "): " + e.getMessage());
                }
            }
            main.post(() -> {
                syncing = false;
                if (isFinishing()) return;
                if (!errors.isEmpty()) Toast.makeText(this, "Couldn't update followed channels. " + Ui.join(errors.toArray(new String[0])), Toast.LENGTH_LONG).show();
                loadFollowing();
            });
        });
        return true;
    }

    // ---------------- Continue watching ----------------

    private void fillContinue() {
        View focused = getCurrentFocus();
        boolean hadFocus = focused != null && isInside(focused, continueRow);
        continueRow.removeAllViews();
        List<Store.Progress> list = store.continueWatching();
        list.removeIf(pr -> !Provider.shown(pr.video.service));
        Ui.setRowVisible(continueRow, !list.isEmpty());
        for (Store.Progress p : list) {
            Video v = p.video;
            String sub = p.live ? Ui.join(v.channelName, "watching from the start · at " + Ui.clock(p.positionMs))
                    : Ui.join(v.channelName, Ui.clock(p.durationMs - p.positionMs) + " left");
            LinearLayout card = Ui.tag(Ui.wideCard(this, images, v.thumb, p.live ? "LIVE" : Ui.clock(p.durationMs),
                    p.live ? Ui.LIVE : 0xCC000000, p.fraction(), v.title, sub), v.service);
            card.setOnClickListener(x -> Ui.startVideo(this, v, p.positionMs));
            card.setOnLongClickListener(x -> {
                Ui.videoOptions(this, v, store, this::fillContinue);
                return true;
            });
            continueRow.addView(card, Ui.cardParams(this, Ui.WIDE_W));
        }
        if (hadFocus || (!firstFocusDone && !list.isEmpty())) {
            if (continueRow.getChildCount() > 0) {
                continueRow.getChildAt(0).requestFocus();
                firstFocusDone = true;
            }
        }
    }

    // ---------------- Following ----------------

    private void fillFollowing() {
        List<Store.Followed> list = store.allFollowed();
        list.removeIf(f -> !Provider.shown(f.service));
        View focused = getCurrentFocus();
        boolean hadFocus = focused != null && isInside(focused, followRow);
        followRow.removeAllViews();
        Ui.setRowVisible(followRow, true);
        if (list.isEmpty()) {
            LinearLayout hint = Ui.wideCard(this, images, null, null, 0, 0, "Follow channels to see them here",
                    "Search for a channel and choose Follow");
            hint.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class)));
            followRow.addView(hint, Ui.cardParams(this, Ui.WIDE_W));
        } else {
            List<Channel> live = new ArrayList<>(), off = new ArrayList<>();
            for (Store.Followed f : list) {
                Channel c = fresh == null ? null : fresh.get(f.key().toLowerCase());
                if (c == null) {
                    c = new Channel();
                    c.service = f.service;
                    c.id = f.id;
                    c.login = f.id;
                    c.name = f.name;
                    c.avatar = f.avatar;
                }
                (c.live ? live : off).add(c);
            }
            // Live channels first, busiest first; the rest keep the order they were followed in.
            Collections.sort(live, (a, b) -> Long.compare(b.viewers, a.viewers));
            for (Channel c : live) addLiveCard(followRow, c, true);
            for (Channel c : off) {
                boolean known = fresh != null && Provider.of(c.service).ready();
                LinearLayout card = Ui.channelCard(this, images, c.service, c.name, c.avatar, false, known ? "Offline" : "");
                card.setOnClickListener(v -> ChannelActivity.open(this, c));
                followRow.addView(card, Ui.cardParams(this, Ui.CHANNEL_W));
            }
        }
        if (hadFocus && followRow.getChildCount() > 0) followRow.getChildAt(0).requestFocus();
        else if (!firstFocusDone && followRow.getChildCount() > 0 && !list.isEmpty()) {
            followRow.getChildAt(0).requestFocus();
            firstFocusDone = true;
        }
    }

    private void loadFollowing() {
        lastFollowLoad = System.currentTimeMillis();
        fillFollowing();
        List<Store.Followed> list = store.allFollowed();
        list.removeIf(f -> !Provider.shown(f.service));
        if (list.isEmpty()) return;
        Map<Service, List<Store.Followed>> byService = new EnumMap<>(Service.class);
        for (Store.Followed f : list) {
            if (!Provider.usable(f.service)) continue;
            List<Store.Followed> l = byService.get(f.service);
            if (l == null) byService.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        io.execute(() -> {
            List<Future<List<Channel>>> fs = new ArrayList<>();
            ExecutorService pool = Executors.newFixedThreadPool(4);
            for (Map.Entry<Service, List<Store.Followed>> e : byService.entrySet()) {
                fs.add(pool.submit(() -> Provider.of(e.getKey()).refresh(e.getValue())));
            }
            Map<String, Channel> out = new HashMap<>();
            for (Future<List<Channel>> f : fs) {
                try {
                    for (Channel c : f.get()) out.put(c.key().toLowerCase(), c);
                } catch (Exception ignored) {
                }
            }
            pool.shutdown();
            main.post(() -> {
                if (isFinishing()) return;
                for (Channel c : out.values()) store.refreshFollowed(c);
                fresh = out;
                fillFollowing();
            });
        });
    }

    // ---------------- Live now ----------------

    private void loadLive() {
        if (liveLoading) return;
        liveLoading = true;
        liveStatus.setVisibility(liveRow.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        liveStatus.setText("Loading…");
        List<Provider> providers = Provider.readyOnes();
        io.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(4);
            List<Future<List<Channel>>> fs = new ArrayList<>();
            for (Provider p : providers) fs.add(pool.submit(p::liveNow));
            List<List<Channel>> lists = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            for (int i = 0; i < fs.size(); i++) {
                try {
                    lists.add(fs.get(i).get());
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    errors.add(providers.get(i).service().label + " (" + c.getMessage() + ")");
                }
            }
            pool.shutdown();
            // Mix the services: take the busiest remaining stream of each in turn.
            List<Channel> mixed = new ArrayList<>();
            for (int i = 0; ; i++) {
                boolean any = false;
                for (List<Channel> l : lists) {
                    if (i < l.size()) {
                        mixed.add(l.get(i));
                        any = true;
                    }
                }
                if (!any) break;
            }
            main.post(() -> {
                liveLoading = false;
                if (isFinishing()) return;
                View focused = getCurrentFocus();
                boolean hadFocus = focused != null && isInside(focused, liveRow);
                liveRow.removeAllViews();
                for (Channel c : mixed) addLiveCard(liveRow, c, false);
                if (mixed.isEmpty()) {
                    liveStatus.setVisibility(View.VISIBLE);
                    liveStatus.setText(errors.isEmpty() ? "No live streams found." : "Couldn't load live streams: " + Ui.join(errors.toArray(new String[0])) + ". Choose Refresh to try again.");
                } else {
                    liveStatus.setVisibility(View.GONE);
                    if (!errors.isEmpty()) Toast.makeText(this, "Couldn't load live streams from " + Ui.join(errors.toArray(new String[0])), Toast.LENGTH_LONG).show();
                }
                if ((hadFocus || !firstFocusDone) && liveRow.getChildCount() > 0) {
                    liveRow.getChildAt(0).requestFocus();
                    firstFocusDone = true;
                }
            });
        });
    }

    private void addLiveCard(LinearLayout row, Channel c, boolean showName) {
        String sub = Ui.join(showName ? null : c.name, c.liveCategory, c.viewers > 0 ? Ui.count(c.viewers) + " watching" : null);
        String title = showName ? c.name + ": " + c.liveTitle : c.liveTitle;
        LinearLayout card = Ui.tag(Ui.wideCard(this, images, c.thumbUrl(), "LIVE", Ui.LIVE, 0, title, sub), c.service);
        card.setOnClickListener(v -> Ui.openLive(this, c));
        card.setOnLongClickListener(v -> {
            ChannelActivity.open(this, c);
            return true;
        });
        row.addView(card, Ui.cardParams(this, Ui.WIDE_W));
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        return Sheet.key(this, e) || super.dispatchKeyEvent(e);
    }

    private static boolean isInside(View v, View parent) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            if (x == parent) return true;
        }
        return false;
    }
}
