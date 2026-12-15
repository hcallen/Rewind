package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The player screen: one to four streams, live or past, from any mix of services. Each stream is a
 * full {@link StreamView} with its own bars, chat and options, so a stream works the same whether it
 * fills the screen or shares it. With several, the highlighted one has the sound, the keys and the
 * chat; arrows move between them, Back keeps the highlighted one full screen.
 */
public class MultiView extends Activity implements StreamView.Host {
    static final String EXTRA_CHANNEL = "channel";
    static final String EXTRA_CHANNELS = "channels";
    static final String EXTRA_VIDEO = "video";
    static final String EXTRA_START_MS = "start";
    static final String EXTRA_AT_LIVE = "atLive";
    static final String EXTRA_FOCUS = "focus";
    /** Opens the "Add a stream" picker straight away. */
    static final String EXTRA_PICK = "pick";
    private static final int MAX = 4;
    private static final long HUD_MS = 5000;
    /** Line-ups: web players start one after another so the TV isn't loading four pages at once. */
    private static final long WEB_STAGGER_MS = 1200;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
    private FrameLayout root;
    private final List<Pane> panes = new ArrayList<>();
    private int active;
    private int mainPane;
    private boolean focusLayout;
    private boolean allMuted;
    private boolean started;
    /** Device status: one panel for the screen, in the stream at its corner. */
    private DevicePanel device;
    private TextView hint;

    /** Followed live streams for multi-view add/change and channel switcher. */
    private static List<Channel> followedLiveCache;
    private static long followedLiveCachedAt;
    private static String followedLiveKey = "";
    /** Recent past streams from followed channels for add/change and channel switcher. */
    private static List<Video> followedPastCache;
    private static long followedPastCachedAt;
    private static String followedPastKey = "";

    static void clearCache() {
        // The caches are read and written on the main thread; a restore can come from a background thread.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(MultiView::clearCache);
            return;
        }
        followedLiveCache = null;
        followedLiveCachedAt = 0;
        followedLiveKey = "";
        followedPastCache = null;
        followedPastCachedAt = 0;
        followedPastKey = "";
    }

    /** Called by Home once past streams finish loading so the stream switcher has them instantly. */
    static void seedPastCache(Store store, List<Video> videos) {
        if (store == null || videos == null) return;
        followedPastCache = new ArrayList<>(videos);
        followedPastCachedAt = System.currentTimeMillis();
        followedPastKey = followedCacheKey(store);
    }

    static void seedLiveCache(Store store, List<Channel> live) {
        Collections.sort(live, (a, b) -> Long.compare(b.viewers, a.viewers));
        followedLiveCache = live;
        followedLiveCachedAt = System.currentTimeMillis();
        followedLiveKey = followedCacheKey(store);
    }

    // While playing, refresh only channel metadata. No second player, playlist or video download.
    private Future<?> preloadTask;
    private final Runnable preload = new Runnable() {
        @Override public void run() {
            if (!started) return;
            long interval = Math.min(150_000, Store.liveCheckSec() * 1000L);
            main.postDelayed(this, interval);
            if (!store.preload() || (preloadTask != null && !preloadTask.isDone())) return;
            String key = followedCacheKey(store);
            long stamp = followedLiveCachedAt;
            if (key.equals(followedLiveKey) && System.currentTimeMillis() - stamp < interval - 5000) return;
            preloadTask = pickerPool.submit(() -> {
                List<Channel> channels = loadFollowedLive(store);
                if (Thread.currentThread().isInterrupted()) return;
                main.post(() -> {
                    if (started && store.preload() && stamp == followedLiveCachedAt && key.equals(followedCacheKey(store)))
                        seedLiveCache(store, channels);
                });
            });
        }
    };

    private static String followedCacheKey(Store store) {
        StringBuilder b = new StringBuilder();
        for (Service s : Service.values()) if (Provider.usable(s)) b.append(s.name()).append(',');
        b.append('|');
        for (Store.Followed f : store.allFollowed()) b.append(f.key().toLowerCase(java.util.Locale.ROOT)).append(',');
        b.append('|');
        for (Store.Followed h : store.hiddenChannels()) b.append(h.key().toLowerCase(java.util.Locale.ROOT)).append(',');
        return b.toString();
    }

    /** The stream picker's wait on the screen's pill: this text, or none (null). */
    private static void pickerWait(Activity a, String text) {
        ProgressPill pill = ProgressPill.of(a);
        if (text == null) pill.end("picker");
        else pill.begin("picker", text);
    }

    /** Dedicated background pool for live-stream picker fetches so single-thread player executors never block. */
    private static final ExecutorService pickerPool = Executors.newCachedThreadPool();

    /**
     * Unified stream picker (used for Add stream, Change stream, and Switch channel).
     * Shows followed live channels first, followed by recent past streams from followed channels;
     * typing searches any streamer across all services or filtered by the selected service chip.
     */
    private static Sheet openStreamPicker(Activity a, String title, Store store, Set<String> excludeKeys, Handler main,
                                          java.util.function.Consumer<Channel> onPickLive,
                                          java.util.function.Consumer<Video> onPickVideo) {
        final String cacheKey = followedCacheKey(store);
        List<Channel> cached = followedLiveCache != null
                && cacheKey.equals(followedLiveKey)
                && System.currentTimeMillis() - followedLiveCachedAt < 60_000
                ? new ArrayList<>(followedLiveCache) : null;
        List<Video> cachedPast = followedPastCache != null
                && cacheKey.equals(followedPastKey)
                && System.currentTimeMillis() - followedPastCachedAt < 5 * 60_000
                ? new ArrayList<>(followedPastCache) : null;
        final boolean[] loading = {cached == null};
        // Past streams load only when the picker offers them: otherwise there's nothing to wait for (or "nothing found" never shows)
        final boolean[] loadingPast = {cachedPast == null && onPickVideo != null};
        final List<Channel>[] followedRef = new List[]{cached != null ? cached : new ArrayList<>()};
        final List<Video>[] pastRef = new List[]{cachedPast != null ? cachedPast : new ArrayList<>()};
        final String[] qRef = {""};
        final Service[] filterRef = {null};
        final List<Channel>[] foundRef = new List[]{new ArrayList<>()};
        final boolean[] searching = {false};
        final int[] genRef = {0};
        final Sheet[] sheetRef = {null};

        final List<Service> services = new ArrayList<>();
        final List<String> chipLabels = new ArrayList<>();
        chipLabels.add("All");
        for (Provider p : Provider.readyOnes()) {
            services.add(p.service());
            chipLabels.add(p.service().label);
        }
        final int[] chipColors = new int[chipLabels.size()];
        chipColors[0] = Ui.ACCENT;
        for (int i = 0; i < services.size(); i++) chipColors[i + 1] = services.get(i).color;

        final Runnable runSearch = () -> {
            final String q = qRef[0];
            if (q.isEmpty()) {
                searching[0] = false;
                foundRef[0] = new ArrayList<>();
                if (sheetRef[0] != null) sheetRef[0].refresh();
                return;
            }
            final Service f = filterRef[0];
            final int gen = ++genRef[0];
            searching[0] = true;
            if (sheetRef[0] != null) sheetRef[0].refresh();
            List<Provider> ps = new ArrayList<>();
            for (Provider p : Provider.readyOnes()) if (f == null || p.service() == f) ps.add(p);
            pickerPool.execute(() -> {
                List<java.util.concurrent.Callable<List<Channel>>> asks = new ArrayList<>();
                for (Provider p : ps) asks.add(() -> p.search(q));
                // Each service's channels are listed as soon as it answers: a slow one doesn't hold back the rest.
                Workers.asTheyFinish(asks, (lists, failures, last) -> {
                    if (gen != genRef[0]) return false;
                    List<Channel> live = new ArrayList<>(), off = new ArrayList<>();
                    for (int i = 0; ; i++) {
                        boolean any = false;
                        for (List<Channel> l : lists) if (l != null && i < l.size()) {
                            any = true;
                            Channel c = l.get(i);
                            c.bio = "";
                            (c.live ? live : off).add(c);
                        }
                        if (!any) break;
                    }
                    live.addAll(off);
                    main.post(() -> {
                        if (gen != genRef[0] || sheetRef[0] == null || a.isFinishing()) return;
                        searching[0] = !last;
                        foundRef[0] = live;
                        sheetRef[0].refresh();
                    });
                    return true;
                });
            });
        };

        sheetRef[0] = Sheet.show(a, title, rows -> {
            String q = qRef[0].toLowerCase(java.util.Locale.ROOT);
            Service f = filterRef[0];
            // What's still on its way: the screen's pill says so, while the rows already here stay put.
            pickerWait(a, searching[0] ? (f == null ? I18n.t("Searching channels…") : I18n.f("Searching %s…", f.label))
                    : q.isEmpty() && loading[0] ? I18n.t("Checking who you follow is live…")
                    : q.isEmpty() && loadingPast[0] && onPickVideo != null ? I18n.t("Loading followed past streams…") : null);
            if (q.isEmpty()) {
                Set<String> added = new HashSet<>(excludeKeys);
                int shown = 0;
                // 1. Live followed channels FIRST
                for (Channel c : followedRef[0]) {
                    if (f != null && c.service != f) continue;
                    if (!added.add(c.key().toLowerCase(java.util.Locale.ROOT))) continue;
                    shown++;
                    String rowTitle = "★  " + c.name + "  ·  " + c.service.label;
                    String value = c.live ? Ui.join(c.viewers > 0 ? I18n.f("%s watching", Ui.count(c.viewers)) : "Live", c.liveTitle) : "Following";
                    rows.add(new Sheet.Row(rowTitle, value, () -> onPickLive.accept(c), false));
                }
                // 2. Recent past streams from followed channels NEXT
                if (onPickVideo != null) {
                    Set<String> addedVid = new HashSet<>(excludeKeys);
                    for (Video v : pastRef[0]) {
                        if (v.live || !Provider.shown(v.service)) continue;
                        if (f != null && v.service != f) continue;
                        if (!addedVid.add(v.key().toLowerCase(java.util.Locale.ROOT))) continue;
                        shown++;
                        Store.Progress pr = store.getFor(v);
                        String rowTitle = "🎞  " + J.first(v.channelName, v.channelLogin) + "  ·  " + v.service.label;
                        String when = pr != null && pr.resumable() ? I18n.f("%s left", Ui.clock(pr.durationMs - pr.positionMs))
                                : Ui.join(v.durationMs > 0 ? Ui.clock(v.durationMs) : null, Ui.when(a, v.startedAt));
                        String value = Ui.join("Past", when, v.title);
                        rows.add(new Sheet.Row(rowTitle, value, () -> onPickVideo.accept(v), false));
                    }
                }
                if (!loading[0] && !loadingPast[0] && shown == 0) {
                    String msg = f == null ? "No followed streams available" : "No followed " + f.label + " streams available";
                    rows.add(new Sheet.Row(msg, "Press OK or ▲ to search any streamer", () -> {
                        if (sheetRef[0] != null) sheetRef[0].focusSearch();
                    }, true));
                }
                return;
            }
            Set<String> added = new HashSet<>(excludeKeys);
            int shown = 0;
            // 1. Matching followed live channels first
            for (Channel c : followedRef[0]) {
                if (f != null && c.service != f) continue;
                if (!c.name.toLowerCase(java.util.Locale.ROOT).contains(q) && !c.login.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                if (!added.add(c.key().toLowerCase(java.util.Locale.ROOT))) continue;
                shown++;
                String rowTitle = "★  " + c.name + "  ·  " + c.service.label;
                String value = c.live ? Ui.join(c.viewers > 0 ? I18n.f("%s watching", Ui.count(c.viewers)) : "Live", c.liveTitle) : "Following";
                rows.add(new Sheet.Row(rowTitle, value, () -> onPickLive.accept(c), false));
            }
            // 2. Matching followed past streams next
            if (onPickVideo != null) {
                Set<String> addedVid = new HashSet<>(excludeKeys);
                for (Video v : pastRef[0]) {
                    if (v.live || !Provider.shown(v.service)) continue;
                    if (f != null && v.service != f) continue;
                    if (!v.channelName.toLowerCase(java.util.Locale.ROOT).contains(q) && !v.channelLogin.toLowerCase(java.util.Locale.ROOT).contains(q)
                            && !v.title.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                    if (!addedVid.add(v.key().toLowerCase(java.util.Locale.ROOT))) continue;
                    shown++;
                    String rowTitle = "🎞  " + J.first(v.channelName, v.channelLogin) + "  ·  " + v.service.label;
                    String value = Ui.join("Past", v.durationMs > 0 ? Ui.clock(v.durationMs) : null, v.title);
                    rows.add(new Sheet.Row(rowTitle, value, () -> onPickVideo.accept(v), false));
                }
            }
            // 3. Search results from any streamer (including unfollowed)
            for (Channel c : foundRef[0]) {
                if (f != null && c.service != f) continue;
                if (!added.add(c.key().toLowerCase(java.util.Locale.ROOT))) continue;
                shown++;
                String rowTitle = c.name + "  ·  " + c.service.label;
                // YouTube's search doesn't say who is live: plays the live stream if there is one.
                boolean liveKnown = c.service != Service.YOUTUBE;
                String value = c.live ? Ui.join(c.viewers > 0 ? I18n.f("%s watching", Ui.count(c.viewers)) : "Live", c.liveTitle)
                        : liveKnown ? "Offline" : "Plays its live stream if it has one";
                rows.add(new Sheet.Row(rowTitle, value, () -> {
                    if (!c.live && liveKnown) {
                        Ui.notice(a, I18n.t(c.name + " doesn't seem to be live; trying anyway…"));
                    }
                    onPickLive.accept(c);
                }, false));
            }
            if (!searching[0] && shown == 0) {
                rows.add(new Sheet.Row("No channels found", "Press OK to try another name or service", () -> {
                    if (sheetRef[0] != null) sheetRef[0].focusSearch();
                }, true));
            }
        }).search("Search any streamer…", text -> {
            qRef[0] = text;
            main.removeCallbacks(runSearch);
            if (text.isEmpty()) {
                genRef[0]++;
                searching[0] = false;
                foundRef[0] = new ArrayList<>();
                if (sheetRef[0] != null) sheetRef[0].refresh();
            } else {
                searching[0] = true;
                if (sheetRef[0] != null) sheetRef[0].refresh();
                main.postDelayed(runSearch, 350);
            }
        }).chips(chipLabels, chipColors, 0, idx -> {
            filterRef[0] = idx <= 0 || idx > services.size() ? null : services.get(idx - 1);
            main.removeCallbacks(runSearch);
            if (!qRef[0].isEmpty()) {
                foundRef[0] = new ArrayList<>();
                main.post(runSearch);
            }
        }).onClose(() -> {
            genRef[0]++;
            main.removeCallbacks(runSearch);
            pickerWait(a, null);
        });

        if (cached == null) {
            pickerPool.execute(() -> {
                List<Channel> fresh = loadFollowedLive(store);
                main.post(() -> {
                    followedLiveCache = fresh;
                    followedLiveCachedAt = System.currentTimeMillis();
                    followedLiveKey = cacheKey;
                    loading[0] = false;
                    if (a.isFinishing() || sheetRef[0] == null || sheetRef[0].getParent() == null) return;
                    followedRef[0] = fresh;
                    sheetRef[0].refresh();
                });
            });
        }
        if (onPickVideo != null && cachedPast == null) {
            pickerPool.execute(() -> {
                List<Video> past = loadFollowedPast(store);
                main.post(() -> {
                    followedPastCache = past;
                    followedPastCachedAt = System.currentTimeMillis();
                    followedPastKey = cacheKey;
                    loadingPast[0] = false;
                    if (a.isFinishing() || sheetRef[0] == null || sheetRef[0].getParent() == null) return;
                    pastRef[0] = past;
                    sheetRef[0].refresh();
                });
            });
        }
        return sheetRef[0];
    }

    /** Recent past streams from followed channels, interleaved across services and sorted newest first. */
    static List<Video> loadFollowedPast(Store store) {
        List<Store.Followed> all = store.allFollowed();
        all.removeIf(f -> !Provider.usable(f.service));
        Map<Service, List<Store.Followed>> bySvc = new LinkedHashMap<>();
        for (Store.Followed f : all) {
            List<Store.Followed> l = bySvc.get(f.service);
            if (l == null) bySvc.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        List<Channel> targets = new ArrayList<>();
        for (int i = 0; targets.size() < 16; i++) {
            boolean any = false;
            for (List<Store.Followed> l : bySvc.values()) {
                if (i < l.size()) {
                    any = true;
                    Store.Followed f = l.get(i);
                    Channel c = new Channel();
                    c.service = f.service;
                    c.id = f.id;
                    c.login = f.id;
                    c.name = f.name;
                    c.avatar = f.avatar;
                    targets.add(c);
                    if (targets.size() >= 16) break;
                }
            }
            if (!any) break;
        }
        if (targets.isEmpty()) return new ArrayList<>();
        int perChannel = targets.size() <= 4 ? 6 : 3;
        Workers.Batch pool = Workers.batch();
        List<Video> found = new ArrayList<>();
        try {
            List<Future<List<Video>>> fs = new ArrayList<>();
            for (Channel c : targets) fs.add(pool.submit(() -> Provider.of(c.service).videos(c)));
            for (Future<List<Video>> f : fs) {
                try {
                    int n = 0;
                    for (Video v : f.get(6, java.util.concurrent.TimeUnit.SECONDS)) {
                        if (v.live) continue;
                        found.add(v);
                        if (++n >= perChannel) break;
                    }
                } catch (Exception ignored) {
                }
            }
        } finally {
            pool.shutdownNow();
        }
        Collections.sort(found, (a, b) -> Long.compare(b.startedAt, a.startedAt));
        return found.size() > 24 ? new ArrayList<>(found.subList(0, 24)) : found;
    }

    /** Followed channels that are currently live, sorted by viewers across all usable services. */
    static List<Channel> loadFollowedLive(Store store) {
        Workers.Batch pool = Workers.batch();
        Map<Service, List<Store.Followed>> byService = new LinkedHashMap<>();
        for (Store.Followed f : store.allFollowed()) {
            if (!Provider.usable(f.service)) continue;
            List<Store.Followed> l = byService.get(f.service);
            if (l == null) byService.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        List<Future<List<Channel>>> followed = new ArrayList<>();
        for (Map.Entry<Service, List<Store.Followed>> e : byService.entrySet()) {
            followed.add(pool.submit(() -> Provider.of(e.getKey()).refresh(e.getValue())));
        }
        List<Channel> fl = new ArrayList<>();
        for (Future<List<Channel>> f : followed) {
            try {
                for (Channel c : f.get(6, java.util.concurrent.TimeUnit.SECONDS)) if (c.live) fl.add(c);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception ignored) {
            }
        }
        pool.shutdownNow();
        Collections.sort(fl, (a, b) -> Long.compare(b.viewers, a.viewers));
        fl = Store.dropHidden(fl);
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Channel c : fl) if (seen.add(c.key().toLowerCase(java.util.Locale.ROOT))) {
            c.bio = "following";
            out.add(c);
        }
        return out;
    }

    // ---------------- opening ----------------

    /** Opens the player screen with one stream: a live channel, or a past stream (or recording) from a spot. */
    static void play(Activity a, Channel c, Video v, long startMs, boolean atLive) {
        Intent i = new Intent(a, MultiView.class);
        if (v != null) {
            i.putExtra(EXTRA_VIDEO, v);
            i.putExtra(EXTRA_START_MS, startMs);
            i.putExtra(EXTRA_AT_LIVE, atLive);
        } else i.putExtra(EXTRA_CHANNEL, c);
        a.startActivity(i);
    }

    /** A live channel with the "Add a stream" picker open, to watch it with others. */
    static void open(Activity a, Channel c) {
        a.startActivity(new Intent(a, MultiView.class).putExtra(EXTRA_CHANNEL, c).putExtra(EXTRA_PICK, true));
    }

    static void openLineup(Activity a, Store.Lineup l) {
        if (l == null || l.channels.isEmpty()) return;
        applyChatColumn(new Store(a), l);
        openChannels(a, l.channels, l.focus);
    }

    static void openChannels(Context c, List<Channel> channels, boolean focus) {
        if (channels == null || channels.isEmpty()) return;
        Intent i = new Intent(c, MultiView.class);
        i.putExtra(EXTRA_CHANNELS, new ArrayList<>(channels.subList(0, Math.min(MAX, channels.size()))));
        i.putExtra(EXTRA_FOCUS, focus);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** Zaps the highlighted stream to the next (+1) or previous (-1) followed live channel (or opens the picker). */
    static void zap(Activity a, Channel current, int dir, Store store, Handler main) {
        if (current == null) return;
        List<Channel> live = new ArrayList<>();
        if (followedLiveCache != null && followedCacheKey(store).equals(followedLiveKey)
                && System.currentTimeMillis() - followedLiveCachedAt < 180_000) {
            for (Channel c : followedLiveCache) {
                if (c.live && Provider.shown(c.service) && !store.isHidden(c)) live.add(c);
            }
        }
        if (live.size() < 2) {
            if (a instanceof MultiView) ((MultiView) a).pick(false);
            return;
        }
        int idx = -1;
        for (int i = 0; i < live.size(); i++) if (live.get(i).key().equalsIgnoreCase(current.key())) { idx = i; break; }
        int next = idx < 0 ? 0 : (idx + dir + live.size()) % live.size();
        Channel target = live.get(next);
        Ui.notice(a, I18n.t(target.name + " · " + target.service.label));
        Ui.openLive(a, target);
    }

    /** A stream that should be playing but hasn't moved for this long gets reloaded where it was. */
    private static final long STALL_MS = 20_000;
    private static final long WATCH_EVERY_MS = 5_000;

    /** Checks every stream keeps moving (a stalled player or page is reloaded in place). */
    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            main.postDelayed(this, WATCH_EVERY_MS);
            if (!started) return;
            boolean recover = store.autoRecover();
            long now = android.os.SystemClock.uptimeMillis();
            for (Pane p : new ArrayList<>(panes)) {
                StreamView s = p.s;
                if (s.released) continue;
                if (!recover || !s.expectPlaying()) {
                    s.resetProgress();
                    continue;
                }
                // Three tries in a row: it's likely really gone (it starts again once it moves).
                if (s.recoveries < 3 && now - s.progressAt > STALL_MS && (s.recoveries == 0 || now - s.recoveredAt > STALL_MS + WATCH_EVERY_MS * 2)) {
                    s.recoveredAt = now;
                    s.recoveries++;
                    s.resetProgress();
                    s.recover();
                    break; // one at a time: a TV that's struggling isn't helped by reloading everything at once
                }
            }
        }
    };

    private final Runnable hideHud = () -> {
        hint.setVisibility(View.GONE);
        for (Pane p : panes) p.badge.setVisibility(View.GONE);
    };

    // ---------------- chat in a column of its own ----------------

    /** With the chat column on, the highlighted stream's chat sits here, beside the streams and never over them. */
    private FrameLayout chatColumn;
    private TextView columnNote;
    private static final String COLUMN_NOTE = "The picked stream's chat shows here";
    private static final String COLUMN_NOTE_IN_PAGE = "Twitch shows this past stream's chat in its own player: watch it full screen to see the chat";
    /** The column's side or width changed in a stream's chat options. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener columnPrefs = (sp, key) -> {
        if (chatFilterKey(key)) main.post(() -> {
            for (Pane pane : panes) if (pane.s != null && !pane.s.released) pane.s.refreshChatFilters();
        });
        if (("mvChatSide".equals(key) || "chatArea".equals(key)) && columnShown()) main.post(this::settle);
    };

    /** Settings that change what chat lines already shown look like (changed on the phone page, say): hidden chatters,
     *  badges, profile pictures and the filters. */
    static boolean chatFilterKey(String key) {
        if (key == null) return false;
        switch (key) {
            case "chatBadges": case "chatAvatars": case "hideEmoteOnly": case "hideBots": case "showSupport": case "showRemoved":
                return true;
            default:
                return key.startsWith("hiddenChatters");
        }
    }

    private boolean columnShown() {
        return store.multiChatColumn() && panes.size() > 1;
    }

    private int columnWidth() {
        if (!columnShown()) return 0;
        int i = Math.max(0, Math.min(ChatLayout.WIDTH.length - 1, store.chatArea()));
        return Math.round(Math.max(2, root.getWidth()) * ChatLayout.WIDTH[i]);
    }

    private static final String[] LAYOUTS = {"Grid · equal tiles", "Focus · one large, rest on side",
            "Grid · chat in its own column", "Focus · chat in its own column"};

    private int layoutIndex() {
        return (focusLayout ? 1 : 0) + (store.multiChatColumn() ? 2 : 0);
    }

    // ---------------- the outline around the chosen stream ----------------

    /** Shown only while moving between streams, then it fades; the streams otherwise touch with no lines between. */
    private static final long OUTLINE_MS = 2500, FADE_MS = 700;
    private GradientDrawable outline;
    private Pane outlined;
    private final Runnable fadeOutline = () -> {
        if (outline != null) android.animation.ObjectAnimator.ofInt(outline, "alpha", outline.getAlpha(), 0).setDuration(FADE_MS).start();
    };

    /** Outlines the highlighted stream for a moment. */
    private void flashOutline() {
        Pane a = activePane();
        if (a == null || panes.size() <= 1) return;
        if (outline == null) {
            outline = new GradientDrawable();
            outline.setColor(0);
            outline.setStroke(Ui.dp(this, 3), Ui.ACCENT);
        }
        if (outlined != null && outlined != a) outlined.box.setForeground(null);
        outlined = a;
        a.box.setForeground(outline);
        outline.setAlpha(255);
        main.removeCallbacks(fadeOutline);
        main.postDelayed(fadeOutline, OUTLINE_MS);
    }

    private boolean outlineShowing() {
        return outlined != null && outlined == activePane() && outline != null && outline.getAlpha() > 0;
    }

    private void dropOutline() {
        main.removeCallbacks(fadeOutline);
        if (outlined != null) outlined.box.setForeground(null);
        outlined = null;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new Store(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        openedTogether = getIntent().hasExtra(EXTRA_CHANNELS);
        hint = Ui.keys(this, openedTogether ? HINT_LEAVE : HINT_KEEP, 13, 0xFFD0D7DE, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16));
        hint.setBackground(Ui.bottomShade());
        hint.setVisibility(View.GONE);
        root.addView(hint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        chatColumn = new FrameLayout(this);
        chatColumn.setBackgroundColor(0xFF0E0E10);
        chatColumn.setVisibility(View.GONE);
        TextView empty = columnNote = Ui.text(this, COLUMN_NOTE, 13, Ui.MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        chatColumn.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(chatColumn, 0, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        getSharedPreferences("settings", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(columnPrefs);
        setContentView(root);
        device = new DevicePanel(this, store, () -> main.post(this::placeDevice));
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol || bt - t != ob - ot) layout();
        });
        focusLayout = getIntent().getBooleanExtra(EXTRA_FOCUS, store.multiFocus());

        @SuppressWarnings("unchecked")
        List<Channel> lineup = (List<Channel>) getIntent().getSerializableExtra(EXTRA_CHANNELS);
        if (lineup != null && !lineup.isEmpty()) {
            openAll(lineup);
            return;
        }
        Channel c = (Channel) getIntent().getSerializableExtra(EXTRA_CHANNEL);
        Video v = (Video) getIntent().getSerializableExtra(EXTRA_VIDEO);
        if (c == null && v == null) {
            finish();
            return;
        }
        Pane p = newPane(c, v, getIntent().getLongExtra(EXTRA_START_MS, 0), getIntent().getBooleanExtra(EXTRA_AT_LIVE, false));
        settle();
        p.s.begin();
        if (getIntent().getBooleanExtra(EXTRA_PICK, false)) main.postDelayed(() -> pick(true), 300);
    }

    /** Opened as a multi-view (Watch together, a line-up): Back leaves it. Streams added to one stream: Back keeps one. */
    private boolean openedTogether;
    private static final String HINT_KEEP = "◀ ▲ ▼ ▶  pick stream      OK  pause      Hold OK  options      BACK  keep this one";
    private static final String HINT_LEAVE = "◀ ▲ ▼ ▶  pick stream      OK  pause      Hold OK  options      BACK  leave";

    // ---------------- panes ----------------

    private final class Pane {
        final FrameLayout box = new FrameLayout(MultiView.this);
        final TextView badge = Ui.text(MultiView.this, "", 14, 0xFFFFFFFF, true);
        StreamView s;

        Pane() {
            box.setBackgroundColor(0xFF000000);
            badge.setSingleLine(true);
            badge.setEllipsize(TextUtils.TruncateAt.END);
            badge.setMaxWidth(Ui.dp(MultiView.this, 340));
            badge.setPadding(Ui.dp(MultiView.this, 12), Ui.dp(MultiView.this, 6), Ui.dp(MultiView.this, 12), Ui.dp(MultiView.this, 6));
            badge.setVisibility(View.GONE);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            blp.setMargins(Ui.dp(MultiView.this, 10), Ui.dp(MultiView.this, 10), Ui.dp(MultiView.this, 10), Ui.dp(MultiView.this, 10));
            box.addView(badge, blp);
            root.addView(box, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.START));
        }
    }

    /** A new pane with its stream (not started yet). */
    private Pane newPane(Channel c, Video v, long startMs, boolean atLive) {
        Pane p = new Pane();
        panes.add(p);
        p.s = StreamView.create(this, this, p.box, store, c, v, startMs, atLive);
        return p;
    }

    private Pane activePane() {
        return panes.isEmpty() ? null : panes.get(Math.max(0, Math.min(active, panes.size() - 1)));
    }

    private Pane paneOf(StreamView s) {
        for (Pane p : panes) if (p.s == s) return p;
        return null;
    }

    /** After streams come or go: sizes, sound, quality, chat and badges. */
    private void settle() {
        if (active >= panes.size()) active = Math.max(0, panes.size() - 1);
        if (mainPane >= panes.size()) mainPane = 0;
        layout();
        applySound();
        for (Pane p : panes) {
            p.s.applyQuality();
            p.s.relayout();
        }
        // Once the panes have their new sizes, chat is placed again to fit.
        root.post(() -> {
            for (Pane p : panes) if (!p.s.released) p.s.relayout();
        });
        Pane a = activePane();
        if (a != null && started) a.s.reportNow();
        if (panes.size() > 1) showHud();
        else hideHud.run();
    }

    /** Opens a line-up (replacing what's on); web players start one after another. */
    private void openAll(List<Channel> channels) {
        for (Pane p : panes) {
            p.s.release();
            root.removeView(p.box);
        }
        panes.clear();
        active = 0;
        mainPane = 0;
        for (int i = 0; i < channels.size() && panes.size() < MAX; i++) newPane(channels.get(i), null, 0, false);
        settle();
        long delay = 0;
        for (Pane p : panes) {
            boolean web = p.s instanceof WebStream;
            if (!web) {
                p.s.begin();
                continue;
            }
            final StreamView s = p.s;
            main.postDelayed(() -> {
                if (s.released || isFinishing()) return;
                s.begin();
                if (!started) s.pause();
            }, delay);
            delay += WEB_STAGGER_MS;
        }
    }

    /** Adds a stream beside the others; it gets the highlight. */
    private void addPane(Channel c, Video v, long startMs) {
        if (panes.size() >= MAX) return;
        Pane old = activePane();
        if (old != null) old.s.hideOverlays();
        Pane p = newPane(c, v, startMs, false);
        active = panes.size() - 1;
        settle();
        p.s.begin();
        if (!started) p.s.pause();
    }

    /** Puts another stream in a pane's place. */
    private void replace(Pane p, Channel c, Video v, long startMs, boolean atLive) {
        StreamView old = p.s;
        Channel oc = old.channel();
        // The live stream's own recording takes over: its live spot isn't saved over where you are in it.
        if (oc != null && v != null && v.service == oc.service
                && (v.channelId.equalsIgnoreCase(oc.id) || v.channelLogin.equalsIgnoreCase(oc.login))) old.handedOff = true;
        old.release();
        p.s = StreamView.create(this, this, p.box, store, c, v, startMs, atLive);
        settle();
        p.s.begin();
        if (!started) p.s.pause();
    }

    /** Ui's openers land here while this screen is open: the highlighted stream changes in place. */
    void playHere(Channel c, Video v, long startMs, boolean atLive) {
        Pane p = activePane();
        if (p == null) {
            Pane n = newPane(c, v, startMs, atLive);
            settle();
            n.s.begin();
            return;
        }
        replace(p, c, v, startMs, atLive);
    }

    /** Keeps one stream, full screen. */
    private void keepOnly(Pane keep) {
        openedTogether = false;
        hint.setText(KeyHints.of(HINT_KEEP));
        for (Pane p : new ArrayList<>(panes)) {
            if (p == keep) continue;
            p.s.release();
            root.removeView(p.box);
            panes.remove(p);
        }
        active = 0;
        mainPane = 0;
        settle();
        keep.s.showOverlay();
    }

    // ---------------- StreamView.Host ----------------

    @Override
    public int count() {
        return panes.size();
    }

    @Override
    public boolean isActive(StreamView s) {
        Pane p = activePane();
        return p != null && p.s == s;
    }

    @Override
    public void closeStream(StreamView s) {
        Pane p = paneOf(s);
        if (p == null) return; // already replaced
        if (panes.size() <= 1) {
            finish();
            return;
        }
        int i = panes.indexOf(p);
        p.s.release();
        root.removeView(p.box);
        panes.remove(i);
        if (i == mainPane) mainPane = 0;
        else if (i < mainPane) mainPane--;
        if (i < active || active >= panes.size()) active = Math.max(0, active - 1);
        settle();
    }

    @Override
    public void back(StreamView s) {
        Pane p = paneOf(s);
        if (p != null && panes.size() > 1 && !openedTogether) keepOnly(p);
        else finish();
    }

    @Override
    public void topRows(StreamView s, List<Sheet.Row> rows) {
        int n = panes.size();
        // With several streams the menu has three parts: the streams on screen, this stream, all streams.
        if (n > 1) rows.add(Sheet.Row.heading(I18n.t("Streams")));
        if (n < MAX) rows.add(new Sheet.Row("➕  Add stream", n <= 1 ? "Watch up to 4 streams at once" : I18n.f("%d of %d streams", n, MAX), () -> pick(true), false));
        rows.add(new Sheet.Row("📺  Change stream", "Followed live & past streams, or search any streamer", () -> pick(false), false));
        if (n > 1) {
            Pane p = paneOf(s);
            if (focusLayout && p != null && panes.indexOf(p) != mainPane) {
                rows.add(new Sheet.Row("⭐  Put in main view", s.name(), () -> {
                    mainPane = panes.indexOf(p);
                    settle();
                }, false));
            }
            rows.add(new Sheet.Row("⛶  Watch this one full screen", s.name(), () -> {
                if (p != null && panes.contains(p)) keepOnly(p);
            }, false));
            rows.add(new Sheet.Row("➖  Remove this stream", null, () -> closeStream(s), false));
            rows.add(Sheet.Row.heading(I18n.t("This stream") + " · " + s.name()));
            Runnable toLive = s.liveJump();
            if (toLive != null) rows.add(new Sheet.Row("🔴  Jump to live", "The stream is still live: go to where it is now", toLive, false));
            if (s.canSeek() && p != null) rows.add(new Sheet.Row("⏩  Rewind & fast-forward", "◀ ▶ move through this stream, OK when done", () -> startSeek(p), false));
        }
    }

    // ---------------- rewind & fast-forward one stream, without the arrows leaving it ----------------

    private static final long SEEK_IDLE_MS = 15_000;
    /** The stream the arrows move through (from the menu), or null: arrows pick streams as usual. */
    private Pane seekPane;
    private TextView seekBanner;
    /** OK ends seeking when it's let go, but only an OK pressed while seeking (not the one that chose it). */
    private boolean seekOkDown;
    private final Runnable endSeek = this::endSeek;

    private void startSeek(Pane p) {
        if (!panes.contains(p)) return;
        if (panes.indexOf(p) != active) setActive(panes.indexOf(p));
        seekPane = p;
        seekOkDown = false;
        if (seekBanner == null) {
            seekBanner = Ui.text(this, "", 15, Ui.TEXT, true);
            seekBanner.setBackground(Ui.rounded(0xE61E3A28, Ui.dp(this, 10)));
            seekBanner.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = Ui.dp(this, 16);
            root.addView(seekBanner, lp);
        }
        seekBanner.setText(android.text.TextUtils.concat(I18n.f("⏪ ⏩  %s", p.s.name()), "      ", KeyHints.of("◀ ▶  move"), "    ", KeyHints.of("OK  done")));
        seekBanner.setVisibility(View.VISIBLE);
        seekBanner.bringToFront();
        hideHud.run();
        flashOutline();
        if (p.s.video() != null) p.s.showOverlay();
        else p.s.hideOverlays(); // live: ◀ starts going back through the stream
        main.removeCallbacks(endSeek);
        main.postDelayed(endSeek, SEEK_IDLE_MS);
    }

    private void endSeek() {
        main.removeCallbacks(endSeek);
        if (seekBanner != null) seekBanner.setVisibility(View.GONE);
        Pane p = seekPane;
        seekPane = null;
        if (p != null && panes.contains(p)) p.s.hideOverlays(); // a seek still on its way stays until it's done
    }

    /** While seeking one stream: ◀ ▶ (and ⏪ ⏩) move through it, ▲ ▼ show where it is, OK or Back finish. */
    private boolean seekKey(KeyEvent e) {
        if (seekPane == null) return false;
        if (!panes.contains(seekPane) || seekPane != activePane()) {
            endSeek();
            return false;
        }
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        main.removeCallbacks(endSeek);
        main.postDelayed(endSeek, SEEK_IDLE_MS);
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekPane.s.key(e);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) seekPane.s.showOverlay();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BACK:
                if (down) seekOkDown = true;
                else if (seekOkDown) endSeek();
                return true;
            default:
                endSeek();
                return false;
        }
    }

    @Override
    public void bottomRows(StreamView s, List<Sheet.Row> rows) {
        int n = panes.size();
        if (n > 1) {
            rows.add(Sheet.Row.heading(I18n.t("All streams")));
            rows.add(new Sheet.Row("📐  Layout", LAYOUTS[layoutIndex()], () -> Ui.choiceSheet(this, "Layout", LAYOUTS, layoutIndex(), i -> {
                boolean focus = i == 1 || i == 3;
                if (focus != focusLayout) mainPane = active;
                focusLayout = focus;
                store.setMultiFocus(focus);
                store.setMultiChatColumn(i >= 2);
                settle();
            }, () -> s.reopenMenu("📐")), false));
            int chosen = store.multiQuality();
            rows.add(new Sheet.Row("🎚  Quality, all streams", chosen < 0 ? I18n.t("Auto") : Options.qualityName(chosen), () -> {
                String[] names = new String[Options.QUALITIES.length + 1];
                names[0] = "Auto";
                for (int k = 0; k < Options.QUALITIES.length; k++) names[k + 1] = Options.qualityName(Options.QUALITIES[k]);
                Ui.choiceSheet(this, "Quality, all streams", names, chosen < 0 ? 0 : indexOf(Options.QUALITIES, chosen) + 1, i -> {
                    store.setMultiQuality(i == 0 ? -1 : Options.QUALITIES[i - 1]);
                    for (Pane p : panes) p.s.applyQuality();
                    styleBadges();
                }, () -> s.reopenMenu("🎚  Quality, all"));
            }, false));
            rows.add(new Sheet.Row(allMuted ? "🔊  Unmute sound" : "🔇  Mute all streams", null, () -> {
                allMuted = !allMuted;
                applySound();
                showHud();
            }, true));
            rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), () -> Ui.choiceSheet(this, "Sleep timer", SleepTimer.choices(),
                    SleepTimer.choiceIndex(), SleepTimer::set, () -> s.reopenMenu("🌙")), false));
            rows.add(new Sheet.Row("💾  Save this line-up", "Reopen these streams together", this::saveLineupSheet, false));
        }
        List<Store.Lineup> saved = store.lineups();
        if (!saved.isEmpty()) rows.add(new Sheet.Row("📋  Saved line-ups", saved.size() + " saved", this::lineupsSheet, false));
        rows.add(DevicePanel.row(this, store, () -> s.reopenMenu("🖥")));
    }

    @Override
    public void addStream(StreamView s) {
        pick(true);
    }

    @Override
    public int autoQuality(StreamView s) {
        Pane p = paneOf(s);
        int n = panes.size();
        boolean focus = focusLayout && n >= 2;
        return autoQuality(s instanceof WebStream, n, focus, focus && p != null && panes.indexOf(p) == Math.min(mainPane, n - 1));
    }

    /**
     * Auto quality for a pane. Grid: two side by side at 720p, three or four at 480p. Focus: the main
     * view (about 3/4 of the screen) at 720p, the side views (under a third of its height) at 360p.
     * Embedded web players (Twitch/YouTube) decode inside one shared renderer, so they stay a step lower.
     */
    static int autoQuality(boolean web, int n, boolean focus, boolean main) {
        if (focus) return !main ? 360 : web ? 480 : 720;
        if (web) return n == 2 ? 480 : 360;
        return n == 2 ? 720 : 480;
    }

    @Override
    public void changed(StreamView s) {
        styleBadges();
    }

    @Override
    public void switchTo(StreamView s, Channel c) {
        if (isFinishing() || isDestroyed() || c == null) return;
        for (Pane p : panes) {
            if (p.s == s) {
                replace(p, c, null, 0, false);
                return;
            }
        }
    }

    // ---------------- layout, sound, badges ----------------

    private void applySound() {
        for (int i = 0; i < panes.size(); i++) panes.get(i).s.setMuted(allMuted || i != active);
        styleBadges();
    }

    /** Columns for n streams: 1-2 side by side, 3-4 in a 2x2 grid (3: the last one centred below). */
    private static int columns(int n) {
        return n <= 2 ? Math.max(1, n) : 2;
    }

    private int[][] rects() {
        int col = columnWidth();
        int[][] r = rectsIn(Math.max(2, root.getWidth() - col), Math.max(2, root.getHeight()));
        if (col > 0 && "left".equals(store.multiChatSide())) for (int[] x : r) x[0] += col;
        return r;
    }

    private int[][] rectsIn(int rw, int rh) {
        int n = panes.size();
        int[][] r = new int[n][];
        if (focusLayout && n >= 2) {
            int mainIdx = Math.max(0, Math.min(mainPane, n - 1));
            int mainW = Math.round(rw * 0.72f);
            int sideW = rw - mainW;
            int sideCount = n - 1;
            int sideH = rh / sideCount;
            r[mainIdx] = new int[]{0, 0, mainW, rh};
            int slot = 0;
            for (int i = 0; i < n; i++) {
                if (i == mainIdx) continue;
                int y = slot * sideH;
                int h = slot == sideCount - 1 ? rh - y : sideH;
                r[i] = new int[]{mainW, y, sideW, h};
                slot++;
            }
            return r;
        }
        int cols = columns(n), rows = (n + cols - 1) / cols;
        int cw = rw / cols, chh = rh / rows;
        for (int i = 0; i < n; i++) {
            int row = i / cols, col = i % cols;
            int inRow = Math.min(cols, n - row * cols);
            int offset = (rw - inRow * cw) / 2; // a part-filled last row is centred
            r[i] = new int[]{offset + col * cw, row * chh, cw, chh};
        }
        return r;
    }

    private void layout() {
        int n = panes.size();
        int[][] r = rects();
        int col = columnWidth();
        FrameLayout.LayoutParams clp = (FrameLayout.LayoutParams) chatColumn.getLayoutParams();
        clp.width = Math.max(1, col);
        clp.gravity = ("left".equals(store.multiChatSide()) ? Gravity.START : Gravity.END) | Gravity.TOP;
        chatColumn.setLayoutParams(clp);
        chatColumn.setVisibility(col > 0 ? View.VISIBLE : View.GONE);
        ChatLayout.setColumn(col > 0 ? chatColumn : null);
        Pane on = activePane();
        columnNote.setText(on != null && on.s.service() != null && !on.s.service().liveChat() && on.s.video() == null
                ? I18n.f("%s streams have no chat", on.s.service().label)
                : I18n.t(on != null && on.s.chatInPage() ? COLUMN_NOTE_IN_PAGE : COLUMN_NOTE));
        for (int i = 0; i < n; i++) {
            Pane p = panes.get(i);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) p.box.getLayoutParams();
            lp.gravity = Gravity.TOP | Gravity.START;
            if (n == 1) {
                lp.leftMargin = lp.topMargin = 0;
                lp.width = lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            } else {
                lp.leftMargin = r[i][0];
                lp.topMargin = r[i][1];
                lp.width = r[i][2];
                lp.height = r[i][3];
            }
            p.box.setLayoutParams(lp);
        }
        if (outlined != null && (n <= 1 || outlined != activePane())) dropOutline();
        placeDevice(r);
    }

    private void placeDevice() {
        placeDevice(rects());
    }

    /** Device status goes to the stream at its corner of the screen ({@code r}: the panes' places), so it shows once. */
    private void placeDevice(int[][] r) {
        if (device == null) return;
        int i = r.length != panes.size() ? -1
                : DevicePanel.cornerPane(r, java.util.Arrays.asList(StreamHealth.CORNERS).indexOf(store.devicePosition()), root.getWidth(), root.getHeight());
        device.hostIn(i < 0 || panes.get(i).s.released ? null : panes.get(i).s.health());
    }

    static int bitrateFor(int h) {
        return h >= 1080 ? 8_000_000 : h >= 720 ? 4_500_000 : h >= 480 ? 2_000_000 : 1_200_000;
    }


    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    private void styleBadges() {
        for (int i = 0; i < panes.size(); i++) {
            Pane p = panes.get(i);
            boolean on = i == active;
            StreamView s = p.s;
            p.badge.setText((on && !allMuted ? "🔊  " : "🔇  ") + s.name() + "  ·  " + s.service().label
                    + (s.video() != null ? "  ·  " + I18n.t("Past") : "")
                    + "  ·  " + Options.qualityName(s.quality()) + (s.qualityOverride >= 0 ? " ✱" : ""));
            p.badge.setTextColor(on ? 0xFFFFFFFF : Ui.MUTED);
            GradientDrawable bg = Ui.rounded(on ? 0xD91E3A28 : 0xCC0D1117, Ui.dp(this, 8));
            bg.setStroke(Ui.dp(this, 1), on ? Ui.ACCENT : 0x33FFFFFF);
            p.badge.setBackground(bg);
            p.badge.bringToFront();
        }
    }

    private void showHud() {
        if (panes.size() <= 1) return;
        styleBadges();
        hint.setVisibility(View.VISIBLE);
        hint.bringToFront();
        for (Pane p : panes) p.badge.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideHud);
        main.postDelayed(hideHud, HUD_MS);
    }

    private void setActive(int i) {
        Pane old = activePane();
        if (old != null) old.s.hideOverlays();
        active = i;
        settle();
        flashOutline();
    }

    /** Moves to the nearest stream in a direction. dir: 0 up, 1 right, 2 down, 3 left. */
    private void move(int dir) {
        int[][] r = rects();
        if (active >= r.length) return;
        float cx = r[active][0] + r[active][2] / 2f, cy = r[active][1] + r[active][3] / 2f;
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < r.length; i++) {
            if (i == active) continue;
            float x = r[i][0] + r[i][2] / 2f, y = r[i][1] + r[i][3] / 2f;
            float along = dir == 0 ? cy - y : dir == 2 ? y - cy : dir == 1 ? x - cx : cx - x;
            float across = dir == 0 || dir == 2 ? Math.abs(x - cx) : Math.abs(y - cy);
            if (along <= 1) continue;
            float score = along + across * 2;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best >= 0) setActive(best);
        else {
            showHud();
            flashOutline();
        }
    }

    // ---------------- choosing streams ----------------

    /** Picks a live stream or followed past stream: for a new pane (add) or in place of the highlighted one. */
    void pick(boolean add) {
        if (add && panes.size() >= MAX) return;
        Set<String> showing = new HashSet<>();
        for (Pane p : panes) showing.add(p.s.key());
        Pane cur = activePane();
        if (cur != null) cur.s.hideOverlays();
        openStreamPicker(this, add ? "Add a stream" : "Change stream", store, showing, main, c -> {
            if (add) addPane(c, null, 0);
            else playHere(c, null, 0, false);
        }, v -> {
            Store.Progress pr = store.get(v);
            long at = pr != null && pr.resumable() ? pr.positionMs : 0;
            if (add) addPane(null, v, at);
            else playHere(null, v, at, false);
        });
    }

    private String saveName = "";
    private Sheet saveSheet;

    private String defaultLineupName() {
        StringBuilder b = new StringBuilder();
        for (Pane p : panes) {
            if (b.length() > 0) b.append(" + ");
            b.append(p.s.name());
        }
        return b.length() == 0 ? "Line-up" : b.toString();
    }

    private void saveLineupSheet() {
        saveName = "";
        final String def = defaultLineupName();
        saveSheet = Sheet.show(this, "Save line-up", rows -> {
            String name = saveName.isEmpty() ? def : saveName;
            rows.add(new Sheet.Row("💾  Save as \"" + name + "\"", I18n.t(focusLayout ? "Focus" : "Grid") + (store.multiChatColumn() ? " · " + I18n.t("chat column") : "") + " · " + I18n.streams(panes.size()), () -> {
                Store.Lineup l = new Store.Lineup();
                l.name = name;
                l.focus = focusLayout;
                l.chatColumn = store.multiChatColumn();
                l.chatSide = store.multiChatSide();
                for (Pane x : panes) {
                    Channel c = x.s.channelForLineup();
                    if (c != null) l.channels.add(c);
                }
                store.saveLineup(l);
                Ui.notice(this, I18n.t("Saved line-up \"" + name + "\""));
            }, false));
        }).search("Name (optional — or type from phone)", text -> {
            saveName = text;
            if (saveSheet != null) saveSheet.refresh();
        });
    }

    private void lineupsSheet() {
        Sheet.show(this, "Saved line-ups", rows -> {
            List<Store.Lineup> all = store.lineups();
            for (Store.Lineup l : all) {
                rows.add(new Sheet.Row("▶  " + l.name, lineupLabel(l, l.channels.size()), () -> loadLineup(l), false));
            }
            if (!all.isEmpty()) {
                rows.add(new Sheet.Row("🗑  Delete a line-up", null, this::deleteLineupSheet, false));
            }
        });
    }

    private void deleteLineupSheet() {
        Sheet.show(this, "Delete line-up", rows -> {
            for (Store.Lineup l : store.lineups()) {
                rows.add(new Sheet.Row("🗑  " + l.name, I18n.streams(l.channels.size()), () -> {
                    store.deleteLineup(l.name);
                    Ui.notice(this, I18n.t("Deleted \"" + l.name + "\""));
                }, true));
            }
        });
    }

    private int lineupIdx = -1;

    private void cycleLineup(int dir) {
        List<Store.Lineup> all = store.lineups();
        if (all.isEmpty()) return;
        lineupIdx = (lineupIdx + dir + all.size()) % all.size();
        Store.Lineup l = all.get(lineupIdx);
        Ui.notice(this, I18n.t("Line-up: " + l.name));
        loadLineup(l);
    }

    /** A line-up brings back its chat column (or none) and its side. */
    private static void applyChatColumn(Store store, Store.Lineup l) {
        if (l.chatColumn == null) return;
        store.setMultiChatColumn(l.chatColumn);
        store.setMultiChatSide(l.chatSide);
    }

    /** "Grid · chat column · 3 streams" */
    static String lineupLabel(Store.Lineup l, int count) {
        return I18n.t(l.focus ? "Focus" : "Grid") + (Boolean.TRUE.equals(l.chatColumn) ? " · " + I18n.t("chat column") : "") + " · " + I18n.streams(count);
    }

    private void loadLineup(Store.Lineup l) {
        focusLayout = l.focus;
        store.setMultiFocus(focusLayout);
        applyChatColumn(store, l);
        openAll(l.channels);
    }

    // ---------------- go-live card ----------------

    private static final long ALERT_MS = 12_000;
    private View alertCard;
    private Channel alertChannel;
    private boolean alertHeld, alertEatUp;
    private final Runnable hideAlert = this::dismissAlert;

    /** A followed channel just went live: a card you can act on (OK watch, hold OK add beside, BACK dismiss). */
    void liveAlert(Channel c) {
        if (isFinishing() || isDestroyed() || c == null) return;
        for (Pane p : panes) if (p.s.key().equals(c.key().toLowerCase(java.util.Locale.ROOT))) return; // already on screen
        dismissAlert();
        LinearLayout box = Alerts.card(this, c);
        TextView how = Ui.keys(this, panes.size() < MAX ? "OK  watch  ·  Hold OK  add beside  ·  BACK  dismiss" : "OK  watch  ·  BACK  dismiss",
                13, Ui.ACCENT, true);
        how.setPadding(0, Ui.dp(this, 8), 0, 0);
        box.addView(how);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 380), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.setMargins(0, Ui.dp(this, 24), Ui.dp(this, 24), 0);
        box.setElevation(Ui.dp(this, 12));
        root.addView(box, lp);
        alertCard = box;
        alertChannel = c;
        alertHeld = false;
        main.removeCallbacks(hideAlert);
        main.postDelayed(hideAlert, ALERT_MS);
    }

    private void dismissAlert() {
        main.removeCallbacks(hideAlert);
        if (alertCard != null) root.removeView(alertCard);
        alertCard = null;
        alertChannel = null;
    }

    /** While the card is up, OK / hold OK / BACK act on it. */
    private boolean alertKey(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (alertEatUp && !down && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_BACK)) {
            alertEatUp = false;
            return true;
        }
        if (alertCard == null || Sheet.current(this) != null) return false;
        if (k == KeyEvent.KEYCODE_BACK) {
            if (down) {
                dismissAlert();
                alertEatUp = true;
            }
            return true;
        }
        if (k != KeyEvent.KEYCODE_DPAD_CENTER && k != KeyEvent.KEYCODE_ENTER) return false;
        Channel c = alertChannel;
        if (down) {
            if (e.getRepeatCount() > 0 && !alertHeld && panes.size() < MAX) {
                alertHeld = true;
                dismissAlert();
                alertEatUp = true;
                addPane(c, null, 0);
            }
            return true;
        }
        dismissAlert();
        playHere(c, null, 0, false);
        return true;
    }

    // ---------------- keys & lifecycle ----------------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (Sheet.key(this, e)) return true;
        if (alertKey(e)) return true;
        if (seekKey(e)) return true;
        Pane p = activePane();
        StreamView s = p == null ? null : p.s;
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (panes.size() > 1) {
            boolean arrow = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT;
            // Arrows move between streams, unless the stream's own bar is using them (seeking, buttons).
            if (arrow && (s == null || !s.usesArrow(k))) {
                if (down) {
                    // With no outline showing you can't see which stream is picked: the first press only shows it.
                    if (!outlineShowing()) {
                        showHud();
                        flashOutline();
                    } else move(k == KeyEvent.KEYCODE_DPAD_UP ? 0 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 2 : 3);
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_VOLUME_MUTE) {
                if (down && e.getRepeatCount() == 0) {
                    allMuted = !allMuted;
                    applySound();
                    showHud();
                }
                return true;
            }
            if ((k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN) && !store.lineups().isEmpty()) {
                if (down && e.getRepeatCount() == 0) cycleLineup(k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1);
                return true;
            }
        }
        if (s != null && s.key(e)) return true;
        if (k == KeyEvent.KEYCODE_BACK) {
            if (down && e.getRepeatCount() == 0) {
                if (s != null) back(s);
                else finish();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        layout(); // the chat column again, if it's on
        device.started(true);
        for (Pane p : panes) {
            p.s.resume();
            p.s.resetProgress();
        }
        main.removeCallbacks(preload);
        main.postDelayed(preload, 8000);
        main.removeCallbacks(watchdog);
        main.postDelayed(watchdog, WATCH_EVERY_MS);
        Pane a = activePane();
        if (a != null) a.s.reportNow();
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        device.started(false);
        main.removeCallbacks(preload);
        if (preloadTask != null) preloadTask.cancel(true);
        ChatLayout.clearColumn(chatColumn); // other screens place their chat as usual
        main.removeCallbacks(watchdog);
        PhoneLink.clearNow(this);
        for (Pane p : panes) p.s.pause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(columnPrefs);
        ChatLayout.clearColumn(chatColumn);
        device.release();
        for (Pane p : panes) p.s.release();
        panes.clear();
        super.onDestroy();
    }
}
