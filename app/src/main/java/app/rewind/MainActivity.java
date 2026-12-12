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

/** Home: Continue watching, Live now & Past streams (followed channels), Following, groups and saved multi-views. */
public class MainActivity extends Activity {

    private final ExecutorService io = Executors.newFixedThreadPool(6);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ImageLoader images;
    private Store store;

    private LinearLayout continueRow, watchLaterRow, liveRow, pastRow, followRow, groupsCol, recentRow, lineupsRow;
    private LinearLayout continueFilterBar, liveFilterBar, pastFilterBar, followFilterBar, watchLaterFilterBar, recentFilterBar;
    private Service continueFilter, liveFilter, pastFilter, followFilter, watchLaterFilter, recentFilter;
    /** One block per home row, so rows can be put in the order chosen in Settings. */
    private final Map<String, LinearLayout> sections = new HashMap<>();
    private LinearLayout col;
    private String lastLayout = "";
    private final PastState pastAll = new PastState();

    /** A row of past streams and what it was last loaded from. */
    private static final class PastState {
        LinearLayout row;
        List<Video> videos = new ArrayList<>();
        String lastKeys = "";
        long lastLoad;
        int gen;
    }
    private TextView liveStatus;
    private boolean followLoading;
    private int followGen;
    private boolean firstFocusDone;
    private long lastFollowLoad;
    private String lastFollowKeys = "";
    /** Latest live status of followed channels, by Channel.key(). */
    private Map<String, Channel> fresh;
    private SideBar side;
    private ScrollView scroll;
    private View lastContent;
    private long lastRowStepAt;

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
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 40));
        col.setClipChildren(false);
        scroll.addView(col);

        // Left menu (WorldTV-style): a slim rail of icons that opens with labels when focused.
        side = new SideBar(this);
        side.item(R.drawable.ic_home, "Home", this::toTop);
        side.item(R.drawable.ic_search, "Search & browse", () -> startActivity(new Intent(this, SearchActivity.class)));
        side.item(R.drawable.ic_stats, "Stats", () -> startActivity(new Intent(this, StatsActivity.class)));
        side.item(R.drawable.ic_phone, "Phone & computer", () -> PhoneActivity.open(this));
        side.item(R.drawable.ic_settings, "Settings", () -> startActivity(new Intent(this, SettingsActivity.class)));
        side.item(R.drawable.ic_refresh, "Refresh", () -> {
            pastAll.lastLoad = 0;
            loadFollowing();
            Toast.makeText(this, I18n.t("Refreshing…"), Toast.LENGTH_SHORT).show();
        });
        this.scroll = scroll;
        side.onOpen = this::fillJump;

        continueRow = Ui.row(this, section("continue"), "Continue watching");
        continueFilterBar = addFilterBar(section("continue"));
        watchLaterRow = Ui.row(this, section("watchlater"), "Watch later");
        watchLaterFilterBar = addFilterBar(section("watchlater"));
        Ui.setRowVisible(watchLaterRow, false);
        liveRow = Ui.row(this, section("live"), "Live now");
        liveFilterBar = addFilterBar(section("live"));
        liveStatus = Ui.message(this, "");
        liveStatus.setPadding(Ui.dp(this, 22), Ui.dp(this, 8), Ui.dp(this, 22), Ui.dp(this, 8));
        liveStatus.setVisibility(View.GONE);
        section("live").addView(liveStatus);
        pastRow = Ui.row(this, section("past"), "Past streams");
        pastFilterBar = addFilterBar(section("past"));
        Ui.setRowVisible(pastRow, false);
        pastAll.row = pastRow;
        followRow = Ui.row(this, section("following"), "Following");
        followFilterBar = addFilterBar(section("following"));
        groupsCol = section("groups");
        recentRow = Ui.row(this, section("recent"), "Recently watched");
        recentFilterBar = addFilterBar(section("recent"));
        Ui.setRowVisible(recentRow, false);
        // Each row keeps the service it was filtered to.
        continueFilter = store.homeFilter("continue");
        watchLaterFilter = store.homeFilter("watchlater");
        liveFilter = store.homeFilter("live");
        pastFilter = store.homeFilter("past");
        followFilter = store.homeFilter("following");
        recentFilter = store.homeFilter("recent");
        lineupsRow = Ui.row(this, section("lineups"), "Multi-view line-ups");
        applyLayout();
        Importer.fillMissingPictures(store);
        if (b == null && Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            openStartScreen();
            main.postDelayed(() -> {
                if (!gone() && hasWindowFocus()) Stats.weeklyRecap(this);
            }, 2500);
            main.postDelayed(() -> {
                if (!gone()) Updater.checkDaily(this, io);
                Importer.repairNames();
            }, 6000);
        }

        setContentView(side.wrap(scroll));
        scroll.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            side.focusChanged(now);
            if (now != null && !side.contains(now)) lastContent = now;
        });
    }

    /** Home in the menu: back to the top of the screen. */
    private void toTop() {
        scroll.smoothScrollTo(0, 0);
        View first = firstIn(col);
        if (first != null) first.requestFocus();
    }

    private static View firstIn(ViewGroup g) {
        java.util.ArrayList<View> f = new java.util.ArrayList<>();
        g.addFocusables(f, View.FOCUS_FORWARD);
        for (View v : f) if (v.isShown()) return v;
        return null;
    }

    /** "Jump to" in the menu: the rows showing, in their order. */
    private void fillJump() {
        List<String> names = new ArrayList<>();
        List<Runnable> runs = new ArrayList<>();
        for (String id : store.homeRows()) {
            LinearLayout l = sections.get(id);
            if (l == null || !store.homeRowShown(id) || l.getVisibility() != View.VISIBLE || firstIn(l) == null) continue;
            if (id.equals("groups")) {
                for (int i = 0; i + 1 < l.getChildCount(); i += 2) {
                    View title = l.getChildAt(i);
                    View row = l.getChildAt(i + 1);
                    if (!(title instanceof TextView) || !(row instanceof ViewGroup)) continue;
                    View first = firstIn((ViewGroup) row);
                    if (first == null) continue;
                    names.add(((TextView) title).getText().toString());
                    runs.add(() -> {
                        View f = firstIn((ViewGroup) row);
                        if (f != null) f.requestFocus();
                        else scroll.smoothScrollTo(0, l.getTop() + title.getTop());
                    });
                }
                continue;
            }
            names.add(Store.homeRowLabel(id));
            runs.add(() -> {
                View first = firstIn(l);
                if (first != null) first.requestFocus();
                else scroll.smoothScrollTo(0, l.getTop());
            });
        }
        side.jumpTo(names, runs);
    }

    private void sortLive(List<Channel> live) {
        switch (store.liveSort()) {
            case "newest":
                Collections.sort(live, (a, b) -> Long.compare(b.liveStartedAt, a.liveStartedAt));
                break;
            case "name":
                Collections.sort(live, (a, b) -> a.name.compareToIgnoreCase(b.name));
                break;
            default:
                Collections.sort(live, (a, b) -> Long.compare(b.viewers, a.viewers));
        }
    }

    /** Followed channels' pictures were looked up: redraw the channel cards. */
    void picturesUpdated() {
        if (gone()) return;
        if (fresh != null) for (Store.Followed f : store.allFollowed()) {
            Channel c = fresh.get(f.key().toLowerCase(java.util.Locale.ROOT));
            if (c == null) continue;
            if (!f.avatar.isEmpty()) c.avatar = f.avatar;
            if (!f.name.isEmpty()) c.name = f.name;
        }
        fillFollowing();
    }

    /** Settings → When Rewind starts: straight into the last live channel or a saved line-up. */
    private void openStartScreen() {
        String start = store.startScreen();
        if (start.startsWith("lineup:")) {
            for (Store.Lineup l : store.lineups()) {
                if (l.name.equals(start.substring(7))) {
                    MultiView.openLineup(this, l);
                    return;
                }
            }
        } else if (start.equals("last")) {
            List<Channel> recent = store.recentChannels();
            io.execute(() -> {
                // The most recent of the last few channels you watched that is live now.
                for (int i = 0; i < Math.min(3, recent.size()); i++) {
                    Channel r = recent.get(i);
                    if (!Provider.usable(r.service)) continue;
                    try {
                        Channel c = Provider.of(r.service).channel(r.id);
                        if (c != null && c.live) {
                            main.post(() -> {
                                if (gone()) return;
                                Toast.makeText(this, I18n.t("Back to " + c.name), Toast.LENGTH_SHORT).show();
                                Ui.openLive(this, c);
                            });
                            return;
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
        }
    }

    private LinearLayout section(String id) {
        LinearLayout l = sections.get(id);
        if (l == null) {
            l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setClipChildren(false);
            sections.put(id, l);
        }
        return l;
    }

    /** Puts the rows in the order chosen in Settings and leaves out hidden ones. */
    private void applyLayout() {
        String key = store.homeLayoutKey();
        if (key.equals(lastLayout)) return;
        lastLayout = key;
        for (LinearLayout l : sections.values()) col.removeView(l);
        for (String id : store.homeRows()) {
            LinearLayout l = sections.get(id);
            if (l == null) continue;
            l.setVisibility(store.homeRowShown(id) ? View.VISIBLE : View.GONE);
            col.addView(l);
        }
        if (side != null) fillJump();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyLayout();
        String shown = shownServices();
        if (lastShown != null && !lastShown.equals(shown)) {
            lastShown = shown;
            pastAll.lastLoad = 0;
            fillContinue();
            fillWatchLater();
            fillPast();
            fillRecent();
            fillLineups();
            loadFollowing();
            return;
        }
        lastShown = shown;
        fillContinue();
        fillWatchLater();
        fillPast();
        fillRecent();
        fillLineups();
        Importer.repairNames();
        if (!followKeys().equals(lastFollowKeys) || System.currentTimeMillis() - lastFollowLoad > 60_000) loadFollowing();
        else {
            fillFollowing();
            loadPast(false);
        }
    }

    private String followKeys() {
        StringBuilder b = new StringBuilder();
        for (Store.Followed f : store.allFollowed()) if (Provider.shown(f.service)) b.append(f.key().toLowerCase(java.util.Locale.ROOT)).append(',');
        return b.toString();
    }

    private String lastShown;

    private static String shownServices() {
        StringBuilder b = new StringBuilder();
        for (Service s : Service.values()) if (Provider.shown(s)) b.append(s.name()).append(',');
        return b.toString();
    }

    /** Finished, or destroyed by recreate() (which doesn't count as finishing). */
    private boolean gone() {
        return isFinishing() || isDestroyed();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        images.shutdown();
        super.onDestroy();
    }

    // ---------------- accounts ----------------

    /** Adds a compact horizontal service-filter pill bar right below a section's title. */
    private LinearLayout addFilterBar(LinearLayout sec) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setPadding(Ui.dp(this, 22), Ui.dp(this, 4), Ui.dp(this, 22), Ui.dp(this, 2));
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(bar);
        hs.setVisibility(View.GONE);
        // Insert right after the section title (index 1, before the card row's HorizontalScrollView).
        sec.addView(hs, Math.min(1, sec.getChildCount()));
        return bar;
    }

    /** Populates service filter pills (All + each service present) when 2+ services exist in the row. */
    private Service fillFilterBar(LinearLayout bar, Map<Service, Integer> counts, Service selected, java.util.function.Consumer<Service> onSelect) {
        return fillFilterBar(bar, counts, Collections.emptySet(), selected, onSelect);
    }

    /** As above; services in {@code always} get a pill even with nothing in the row right now. */
    private Service fillFilterBar(LinearLayout bar, Map<Service, Integer> counts, java.util.Set<Service> always, Service selected,
                                  java.util.function.Consumer<Service> onSelect) {
        return fillFilterBar(bar, counts, always, selected, -1, onSelect);
    }

    /** {@code allTotal}: the number on the All pill when it isn't the sum of the services (-1: the sum). */
    private Service fillFilterBar(LinearLayout bar, Map<Service, Integer> counts, java.util.Set<Service> always, Service selected,
                                  int allTotal, java.util.function.Consumer<Service> onSelect) {
        View barHost = (View) bar.getParent();
        List<Service> present = new ArrayList<>();
        int total = 0;
        for (Service s : Service.values()) {
            Integer c = counts.get(s);
            if ((c != null && c > 0) || always.contains(s)) {
                present.add(s);
                if (c != null) total += c;
            }
        }
        if (present.size() < 2) {
            bar.removeAllViews();
            barHost.setVisibility(View.GONE);
            return null;
        }
        if (selected != null && !present.contains(selected)) selected = null;
        View focused = getCurrentFocus();
        Service focusedTag = null;
        boolean hadAllFocus = false;
        if (focused != null && isInside(focused, bar)) {
            Object tag = focused.getTag();
            if (tag instanceof Service) focusedTag = (Service) tag;
            else hadAllFocus = true;
        }
        bar.removeAllViews();
        barHost.setVisibility(View.VISIBLE);
        View restoreFocus = null;

        View allPill = serviceFilterPill("All (" + (allTotal >= 0 ? allTotal : total) + ")", Ui.ACCENT, selected == null, () -> onSelect.accept(null));
        bar.addView(allPill);
        if (hadAllFocus) restoreFocus = allPill;

        for (Service s : present) {
            Integer cnt = counts.get(s);
            if (cnt == null) cnt = 0;
            View pill = serviceFilterPill(s.label + " (" + cnt + ")", s.color, selected == s, () -> onSelect.accept(s));
            pill.setTag(s);
            bar.addView(pill);
            if (focusedTag == s) restoreFocus = pill;
        }
        if (restoreFocus != null) restoreFocus.requestFocus();
        return selected;
    }

    private TextView serviceFilterPill(String label, int color, boolean active, Runnable onClick) {
        TextView tv = Ui.text(this, label, 12, Ui.TEXT, true);
        tv.setSingleLine(true);
        tv.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        tv.setFocusable(true);
        tv.setClickable(true);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable on = Ui.rounded(active ? color : 0xFF28323B, Ui.dp(this, 14));
        on.setStroke(Ui.dp(this, 2), active ? 0xFFFFFFFF : Ui.ACCENT);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        android.graphics.drawable.GradientDrawable off = Ui.rounded(active ? color : 0xFF1B1F22, Ui.dp(this, 14));
        if (active) off.setStroke(Ui.dp(this, 1), 0x55FFFFFF);
        bg.addState(new int[]{}, off);
        tv.setBackground(bg);
        boolean lightBg = active && (color == Ui.ACCENT || color == 0xFF53FC18 || color == 0xFF85C742);
        tv.setTextColor(lightBg ? 0xFF0A0D0F : 0xFFFFFFFF);
        tv.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    // ---------------- Continue watching ----------------

    /** "5 min ago", "3 h ago", "2 days ago". */
    private static String since(long at) {
        long m = Math.max(0, (System.currentTimeMillis() - at) / 60_000);
        if (m < 1) return I18n.t("just now");
        if (m < 60) return I18n.f("%d min ago", m);
        if (m < 48 * 60) return I18n.f("%d h ago", m / 60);
        return I18n.f("%d days ago", m / 1440);
    }

    /** Saved-while-live entries whose stream has ended but whose recording's length isn't known. */
    private static final java.util.Set<String> endedLive = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** When each channel was last asked whether it's still live (for Continue watching's LIVE marks). */
    private static final Map<String, Long> liveCheckedAt = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Entries saved while their stream was live keep a LIVE mark until the stream ends. Channels the home screen
     * doesn't follow never come up in Past streams, so ask each one directly (every few minutes at most).
     */
    /** What each service looks a channel up by: Kick its name in the address, the others the channel id. */
    private static String channelKey(Video v) {
        return v.service == Service.KICK ? J.first(v.channelLogin, v.channelId) : v.channelId;
    }

    private void checkStillLive(List<Store.Progress> list) {
        long now = System.currentTimeMillis();
        List<Store.Progress> ask = new ArrayList<>();
        for (Store.Progress p : list) {
            if (!p.live && !p.endedLive) continue; // an ended one is checked too: it may have been marked too early
            Video v = p.video;
            String who = channelKey(v);
            if (who == null || who.isEmpty()) continue;
            String key = v.service + ":" + who.toLowerCase(java.util.Locale.ROOT);
            Long at = liveCheckedAt.get(key);
            if (at != null && now - at < 5 * 60_000L) continue;
            liveCheckedAt.put(key, now);
            ask.add(p);
        }
        if (ask.isEmpty()) return;
        io.execute(() -> {
            Map<Store.Progress, Long> ended = new HashMap<>(); // → the finished recording's length, 0 when not found
            List<Channel> stillLive = new ArrayList<>();
            for (Store.Progress p : ask) {
                try {
                    Provider pr = Provider.of(p.video.service);
                    Channel c = pr.channel(channelKey(p.video));
                    if (c != null && c.live && !p.live) stillLive.add(c);
                    if (c == null || c.live || !p.live) continue;
                    long length = 0;
                    try {
                        Channel ch = Ui.channelOf(p.video);
                        ch.id = channelKey(p.video);
                        for (Video v : pr.videos(ch)) if (v.id.equals(p.video.id)) length = v.durationMs;
                    } catch (Exception ignored) {
                    }
                    ended.put(p, length);
                } catch (Exception ignored) { // unknown: keep the mark, ask again later
                }
            }
            if (ended.isEmpty() && stillLive.isEmpty()) return;
            main.post(() -> {
                if (gone()) return;
                for (Channel c : stillLive) store.liveProgressFor(c); // the same stream, still on: live again
                for (Map.Entry<Store.Progress, Long> e : ended.entrySet()) {
                    Store.Progress p = e.getValue() > e.getKey().positionMs ? e.getKey() : null;
                    if (p != null) store.markEnded(p.video, e.getValue()); // now a past stream, with its full length
                    else endedLive.add(e.getKey().video.key()); // length unknown: only the LIVE mark goes
                }
                fillContinue();
            });
        });
    }

    private void fillContinue() {
        View focused = getCurrentFocus();
        boolean hadFocus = holdFocus(focused, continueRow);
        continueRow.removeAllViews();
        List<Store.Progress> list = store.continueWatching();
        list.removeIf(pr -> !Provider.shown(pr.video.service));
        Map<Service, Integer> counts = new EnumMap<>(Service.class);
        for (Store.Progress p : list) counts.put(p.video.service, (counts.get(p.video.service) == null ? 0 : counts.get(p.video.service)) + 1);
        Service effContinue = fillFilterBar(continueFilterBar, counts, continueFilter, s -> {
            continueFilter = s;
            store.setHomeFilter("continue", s);
            ((android.widget.HorizontalScrollView) continueRow.getParent()).scrollTo(0, 0);
            fillContinue();
        });
        Ui.setRowVisible(continueRow, !list.isEmpty());
        for (Store.Progress p : list) {
            if (effContinue != null && p.video.service != effContinue) continue;
            Video v = p.video;
            // Round-the-clock streams have run for days: an hour count like 892:34:55 means nothing there.
            String sub = p.live || p.endedLive ? Ui.join(v.channelName, p.positionMs < 24 * 3_600_000L ? I18n.f("left off at %s", Ui.clock(p.positionMs)) : I18n.f("watched %s", since(p.updatedAt)))
                    : Ui.join(v.channelName, I18n.f("%s left", Ui.clock(p.durationMs - p.positionMs)));
            boolean liveNow = p.live && !endedLive.contains(v.key());
            LinearLayout card = Ui.tag(Ui.wideCard(this, images, v.thumb, liveNow ? "LIVE" : p.live ? null : Ui.clock(p.durationMs),
                    liveNow ? Ui.LIVE : 0xCC000000, p.fraction(), v.title, sub), v.service);
            // Still live: Watch live, Resume or Watch from the start. Otherwise straight back to your place.
            card.setOnClickListener(x -> {
                if (liveNow) Ui.openVideo(this, v, store);
                else Ui.startVideo(this, v, p.positionMs);
            });
            card.setOnLongClickListener(x -> {
                Ui.videoOptions(this, v, store, () -> {
                    fillContinue();
                    fillWatchLater();
                });
                return true;
            });
            card.setTag("v:" + v.key());
            continueRow.addView(card, Ui.cardParams(this, Ui.WIDE_W));
        }
        if (hadFocus) restoreFocus(continueRow, continueFilterBar);
        else if (!firstFocusDone && continueRow.getChildCount() > 0) {
            continueRow.getChildAt(0).requestFocus();
            firstFocusDone = true;
        }
        checkStillLive(list);
    }

    /** When a focused row is rebuilt and may have become empty, move focus to its filter bar or the first visible card. */
    /** The tile with the highlight in a row about to be rebuilt: what it shows, and where it sits. */
    private static final class Spot {
        String tag;
        final List<Integer> path = new ArrayList<>();
    }

    private final Map<View, Spot> spots = new HashMap<>();
    /** The "Watch together" tile: opens several streams, so the highlight never lands on it by itself. */
    private static final String TOGETHER = "together";

    /** True when the highlight is in this row; remembers on which tile, for {@link #restoreFocus}. */
    private boolean holdFocus(View focused, ViewGroup row) {
        if (focused == null || !isInside(focused, row)) return false;
        Spot sp = new Spot();
        for (View v = focused; v != row; v = (View) v.getParent()) {
            sp.path.add(0, ((ViewGroup) v.getParent()).indexOfChild(v));
            if (sp.tag == null && v.getTag() instanceof String) sp.tag = (String) v.getTag();
        }
        spots.put(row, sp);
        return true;
    }

    /** After a rebuild: the same tile again wherever it is now, else the one in its place. */
    private void restoreFocus(ViewGroup row, LinearLayout filterBar) {
        Spot sp = spots.remove(row);
        View v = null;
        if (sp != null) {
            if (sp.tag != null) {
                // In the groups the same stream can be in several rows: its own row first.
                if (sp.path.size() > 1 && sp.path.get(0) < row.getChildCount()) v = row.getChildAt(sp.path.get(0)).findViewWithTag(sp.tag);
                if (v == null) v = row.findViewWithTag(sp.tag);
            }
            if (v == null) {
                v = row;
                for (int i : sp.path) {
                    if (!(v instanceof ViewGroup) || ((ViewGroup) v).getChildCount() == 0) break;
                    v = ((ViewGroup) v).getChildAt(Math.min(i, ((ViewGroup) v).getChildCount() - 1));
                }
                if (TOGETHER.equals(v.getTag())) v = firstTile(row);
            }
        }
        if (v == null || v == row || !v.isFocusable() || !v.isShown()) v = firstTile(row);
        if (v == null && filterBar != null && filterBar.getChildCount() > 0) v = filterBar.getChildAt(0);
        if (v == null) v = firstIn(col);
        if (v != null) v.requestFocus();
    }

    /** The first tile of a row that is a stream or channel. */
    private static View firstTile(ViewGroup row) {
        View v = firstIn(row);
        if (v != null && TOGETHER.equals(v.getTag()) && row.getChildCount() > 1) return row.getChildAt(1);
        return v;
    }

    // ---------------- Watch later ----------------

    private void fillWatchLater() {
        View focused = getCurrentFocus();
        boolean hadFocus = holdFocus(focused, watchLaterRow);
        watchLaterRow.removeAllViews();
        List<Video> list = store.watchLater();
        list.removeIf(v -> !Provider.shown(v.service));
        Map<Service, Integer> wlCounts = new EnumMap<>(Service.class);
        for (Video v : list) wlCounts.merge(v.service, 1, Integer::sum);
        Service effWatchLater = fillFilterBar(watchLaterFilterBar, wlCounts, watchLaterFilter, s -> {
            watchLaterFilter = s;
            store.setHomeFilter("watchlater", s);
            ((android.widget.HorizontalScrollView) watchLaterRow.getParent()).scrollTo(0, 0);
            fillWatchLater();
        });
        Ui.setRowVisible(watchLaterRow, !list.isEmpty());
        for (Video v : list) {
            if (effWatchLater != null && v.service != effWatchLater) continue;
            Store.Progress p = store.getFor(v);
            float frac = p == null ? 0 : p.fraction();
            String sub = Ui.join(v.channelName, Ui.videoSubtitle(this, v, p));
            LinearLayout card = Ui.inProgress(Ui.tag(Ui.wideCard(this, images, v.thumb, Ui.clock(v.durationMs), 0xCC000000, frac, v.title, sub), v.service),
                    Ui.started(p));
            card.setOnClickListener(x -> Ui.openVideo(this, v, store));
            card.setOnLongClickListener(x -> {
                Ui.videoOptions(this, v, store, () -> {
                    fillContinue();
                    fillWatchLater();
                    fillPast();
                });
                return true;
            });
            card.setTag("v:" + v.key());
            watchLaterRow.addView(card, Ui.cardParams(this, Ui.WIDE_W));
        }
        if (hadFocus) restoreFocus(watchLaterRow, watchLaterFilterBar);
    }

    // ---------------- Live now & Following ----------------

    private void fillFollowing() {
        List<Store.Followed> list = store.allFollowed();
        list.removeIf(f -> !Provider.shown(f.service));
        View focused = getCurrentFocus();
        boolean hadLiveFocus = holdFocus(focused, liveRow);
        boolean hadFollowFocus = holdFocus(focused, followRow);
        liveRow.removeAllViews();
        followRow.removeAllViews();
        Ui.setRowVisible(followRow, true);
        if (list.isEmpty()) {
            Ui.setRowVisible(liveRow, false);
            fillFilterBar(liveFilterBar, Collections.emptyMap(), liveFilter, s -> {});
            fillFilterBar(followFilterBar, Collections.emptyMap(), followFilter, s -> {});
            liveStatus.setVisibility(View.GONE);
            LinearLayout hint = Ui.wideCard(this, images, null, null, 0, 0, "Follow channels to see them here",
                    "Search for a channel and choose Follow");
            hint.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class)));
            followRow.addView(hint, Ui.cardParams(this, Ui.WIDE_W));
        } else {
            List<Channel> live = new ArrayList<>(), off = new ArrayList<>();
            Map<Service, Integer> liveCounts = new EnumMap<>(Service.class);
            Map<Service, Integer> followCounts = new EnumMap<>(Service.class);
            for (Store.Followed f : list) {
                Channel c = fresh == null ? null : fresh.get(f.key().toLowerCase(java.util.Locale.ROOT));
                if (c == null) {
                    c = new Channel();
                    c.service = f.service;
                    c.id = f.id;
                    c.login = f.id;
                    c.name = f.name;
                    c.avatar = f.avatar;
                }
                followCounts.put(c.service, (followCounts.get(c.service) == null ? 0 : followCounts.get(c.service)) + 1);
                if (c.live) {
                    live.add(c);
                    liveCounts.put(c.service, (liveCounts.get(c.service) == null ? 0 : liveCounts.get(c.service)) + 1);
                } else {
                    off.add(c);
                }
            }
            // Live now: only followed channels that are live right now, in the order chosen in Settings.
            sortLive(live);
            // Pills for every service you follow, so you can see at a glance which have someone live.
            Service effLive = fillFilterBar(liveFilterBar, liveCounts, live.isEmpty() ? Collections.emptySet() : followCounts.keySet(), liveFilter, s -> {
                liveFilter = s;
                store.setHomeFilter("live", s);
                ((android.widget.HorizontalScrollView) liveRow.getParent()).scrollTo(0, 0);
                fillFollowing();
            });
            List<Channel> filteredLive = new ArrayList<>();
            for (Channel c : live) if (effLive == null || c.service == effLive) filteredLive.add(c);
            if (!filteredLive.isEmpty()) {
                Ui.setRowVisible(liveRow, true);
                liveStatus.setVisibility(View.GONE);
                if (store.watchTogetherCard() && filteredLive.size() >= 2) addWatchTogetherCard(liveRow, filteredLive);
                for (Channel c : filteredLive) addFollowedLiveCard(liveRow, c);
            } else if (!live.isEmpty()) {
                Ui.setRowVisible(liveRow, false);
                if (liveRow.getTag() instanceof View) ((View) liveRow.getTag()).setVisibility(View.VISIBLE); // keep the title and pills
                liveStatus.setVisibility(View.VISIBLE);
                liveStatus.setText(I18n.f("None of the %s channels you follow are live right now.", effLive.label));
            } else {
                Ui.setRowVisible(liveRow, false);
                if (liveRow.getTag() instanceof View) ((View) liveRow.getTag()).setVisibility(View.VISIBLE);
                liveStatus.setVisibility(View.VISIBLE);
                liveStatus.setText(I18n.t(followLoading && fresh == null ? "Checking who's live…" : "None of your followed channels are live right now."));
            }
            // Following: all followed channels (live ones first with live ring), filterable by service.
            Service effFollow = fillFilterBar(followFilterBar, followCounts, followFilter, s -> {
                followFilter = s;
                store.setHomeFilter("following", s);
                ((android.widget.HorizontalScrollView) followRow.getParent()).scrollTo(0, 0);
                fillFollowing();
            });
            for (Channel c : live) if (effFollow == null || c.service == effFollow) addChannelCard(followRow, c);
            for (Channel c : off) if (effFollow == null || c.service == effFollow) addChannelCard(followRow, c);
        }
        fillGroups(list);
        fillRecent();
        if (hadLiveFocus) restoreFocus(liveRow, liveFilterBar);
        else if (hadFollowFocus) restoreFocus(followRow, followFilterBar);
        else if (!firstFocusDone) {
            if (liveRow.getChildCount() > 0) {
                firstTile(liveRow).requestFocus();
                firstFocusDone = true;
            } else if (followRow.getChildCount() > 0) {
                followRow.getChildAt(0).requestFocus();
                firstFocusDone = true;
            }
        }
    }

    private void addWatchTogetherCard(LinearLayout row, List<Channel> live) {
        int n = Math.min(4, live.size());
        List<Channel> pick = new ArrayList<>(live.subList(0, n));
        StringBuilder names = new StringBuilder();
        for (Channel c : pick) {
            if (names.length() > 0) names.append(", ");
            names.append(c.name);
        }
        String badge = "MULTI-VIEW · " + n;
        LinearLayout card = Ui.wideCard(this, images, pick.get(0).thumbUrl(), badge, Ui.ACCENT, 0,
                "Watch " + n + " live together", names.toString());
        card.setOnClickListener(v -> MultiView.openChannels(this, pick, store.multiFocus()));
        card.setTag(TOGETHER);
        row.addView(card, Ui.cardParams(this, Ui.WIDE_W));
    }

    private void addFollowedLiveCard(LinearLayout row, Channel c) {
        String sub = Ui.join(c.liveCategory, c.viewers > 0 ? I18n.f("%s watching", Ui.count(c.viewers)) : null, Ui.liveFor(c));
        String title = c.name + ": " + c.liveTitle;
        LinearLayout card = Ui.inProgress(Ui.tag(Ui.wideCard(this, images, c.thumbUrl(), "LIVE", Ui.LIVE, 0, title, sub), c.service),
                store.liveProgressFor(c) != null);
        card.setOnClickListener(v -> Ui.openLive(this, c, store));
        card.setOnLongClickListener(v -> {
            followedOptions(c);
            return true;
        });
        card.setTag("c:" + c.key());
        row.addView(card, Ui.cardParams(this, Ui.WIDE_W));
    }

    private void addChannelCard(LinearLayout row, Channel c) {
        boolean known = fresh != null && Provider.of(c.service).ready();
        String st = c.live ? Ui.join("LIVE", c.viewers > 0 ? Ui.count(c.viewers) : null) : (known ? "Offline" : "");
        LinearLayout card = Ui.channelCard(this, images, c.service, c.name, c.avatar, c.live, st);
        card.setOnClickListener(v -> ChannelActivity.open(this, c));
        card.setOnLongClickListener(v -> {
            followedOptions(c);
            return true;
        });
        card.setTag("c:" + c.key());
        row.addView(card, Ui.cardParams(this, Ui.CHANNEL_W));
    }

    private void addFollowedCard(LinearLayout row, Channel c) {
        if (c.live) addFollowedLiveCard(row, c);
        else addChannelCard(row, c);
    }

    private void followedOptions(Channel c) {
        Sheet.show(this, c.name, rows -> {
            if (c.live) rows.add(new Sheet.Row("▶  Watch live", null, () -> Ui.openLive(this, c), false));
            if (c.live) rows.add(new Sheet.Row("➕  Multi-view", "Watch with other live streams", () -> MultiView.open(this, c), false));
            rows.add(new Sheet.Row("👤  Open channel", "Past streams and info", () -> ChannelActivity.open(this, c), false));
            List<String> gs = store.groupsOf(c);
            rows.add(new Sheet.Row("📁  Groups", gs.isEmpty() ? "Add to a home row" : Ui.join(gs.toArray(new String[0])),
                    () -> Ui.groupSheet(this, store, c, this::fillFollowing), false));
            if (store.isFollowed(c)) {
                rows.add(new Sheet.Row("★  Unfollow", null, () -> {
                    store.unfollow(c);
                    fillFollowing();
                }, false));
            }
        });
    }

    /** The group pill just picked ("group_name|SERVICE"), to keep focus on it after the rows are rebuilt. */
    private String groupPillFocus;
    private View pillToFocus;

    private void fillGroups(List<Store.Followed> allFollowed) {
        View focused = getCurrentFocus();
        boolean hadFocus = holdFocus(focused, groupsCol);
        groupsCol.removeAllViews();
        Map<String, Store.Followed> byKey = new HashMap<>();
        for (Store.Followed f : allFollowed) byKey.put(f.key().toLowerCase(java.util.Locale.ROOT), f);
        for (Store.Group g : store.groups()) {
            List<Channel> live = new ArrayList<>(), off = new ArrayList<>();
            for (String k : g.keys) {
                Store.Followed f = byKey.get(k);
                if (f == null) continue;
                Channel c = fresh == null ? null : fresh.get(k);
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
            if (live.isEmpty() && off.isEmpty()) continue;
            // Each group row has its own service pills, like the other rows.
            Map<Service, Integer> counts = new HashMap<>();
            for (Channel c : live) counts.merge(c.service, 1, Integer::sum);
            for (Channel c : off) counts.merge(c.service, 1, Integer::sum);
            LinearLayout sec = new LinearLayout(this);
            sec.setOrientation(LinearLayout.VERTICAL);
            groupsCol.addView(sec);
            LinearLayout row = Ui.row(this, sec, g.name);
            LinearLayout bar = addFilterBar(sec);
            String fk = "group_" + g.name.toLowerCase(java.util.Locale.ROOT);
            Service sel = fillFilterBar(bar, counts, store.homeFilter(fk), x -> {
                store.setHomeFilter(fk, x);
                groupPillFocus = fk + "|" + (x == null ? "" : x.name());
                fillGroups(allFollowed);
            });
            if (sel != null) {
                live.removeIf(c -> c.service != sel);
                off.removeIf(c -> c.service != sel);
            }
            if (groupPillFocus != null && groupPillFocus.startsWith(fk + "|")) {
                String want = groupPillFocus.substring(fk.length() + 1);
                for (int i = 0; i < bar.getChildCount(); i++) {
                    Object t = bar.getChildAt(i).getTag();
                    if (want.isEmpty() ? t == null : t instanceof Service && ((Service) t).name().equals(want)) {
                        pillToFocus = bar.getChildAt(i);
                        break;
                    }
                }
            }
            sortLive(live);
            // Each group's newest streams: who's live first, then past streams newest first.
            int total = store.groupTotal() <= 0 ? Integer.MAX_VALUE : store.groupTotal(), per = store.groupPerStreamer(), shownN = 0;
            for (Channel c : live) {
                if (shownN >= total) break;
                addFollowedLiveCard(row, c);
                shownN++;
            }
            List<Video> vids = new ArrayList<>();
            List<Channel> noStreams = new ArrayList<>();
            boolean waiting = false;
            for (Channel c : off) {
                String k = c.key().toLowerCase(java.util.Locale.ROOT);
                List<Video> vs = groupVideos.get(k);
                if (vs == null) {
                    waiting = true;
                    continue;
                }
                if (vs.isEmpty()) noStreams.add(c);
                for (int i = 0; i < vs.size() && i < per; i++) vids.add(vs.get(i));
            }
            for (Channel c : live) { // the live stream counts as one of theirs
                List<Video> vs = groupVideos.get(c.key().toLowerCase(java.util.Locale.ROOT));
                for (int i = 0; vs != null && i < vs.size() && i < per - 1; i++) vids.add(vs.get(i));
            }
            Collections.sort(vids, (x, y) -> Long.compare(y.startedAt, x.startedAt));
            for (Video v : vids) {
                if (shownN >= total) break;
                if (!Provider.shown(v.service)) continue;
                addVideoCard(row, v);
                shownN++;
            }
            // Not loaded yet: the channels for now. Members with no past streams to show keep their channel card.
            if (shownN == 0 && waiting) for (Channel c : off) addFollowedCard(row, c);
            else for (Channel c : noStreams) {
                if (shownN >= total) break;
                addFollowedCard(row, c);
                shownN++;
            }
        }
        if (!groupsLoading) loadGroupVideos(allFollowed);
        if (pillToFocus != null) {
            pillToFocus.requestFocus();
            pillToFocus = null;
            groupPillFocus = null;
        } else if (hadFocus) {
            restoreFocus(groupsCol, null);
        }
    }


    /** Each group member's newest past streams, by channel key (refreshed at most every 5 minutes). */
    private static final Map<String, List<Video>> groupVideos = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Long> groupVideosAt = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean groupsLoading;

    private void loadGroupVideos(List<Store.Followed> allFollowed) {
        Map<String, Store.Followed> byKey = new HashMap<>();
        for (Store.Followed f : allFollowed) byKey.put(f.key().toLowerCase(java.util.Locale.ROOT), f);
        List<Channel> targets = new ArrayList<>();
        List<String> tkeys = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        long now = System.currentTimeMillis();
        for (Store.Group g : store.groups()) {
            for (String k : g.keys) {
                Store.Followed f = byKey.get(k);
                if (f == null || !Provider.usable(f.service) || !seen.add(k)) continue;
                Long at = groupVideosAt.get(k);
                if (at != null && now - at < 5 * 60_000) continue;
                Channel c = fresh == null ? null : fresh.get(k);
                if (c == null) {
                    c = new Channel();
                    c.service = f.service;
                    c.id = f.id;
                    c.login = f.id;
                    c.name = f.name;
                    c.avatar = f.avatar;
                }
                targets.add(c);
                tkeys.add(k);
            }
        }
        // Wait for who's live: a live member's stream would otherwise look like a finished one.
        if (targets.isEmpty() || !store.homeRowShown("groups") || fresh == null) return;
        groupsLoading = true;
        io.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(3);
            List<Video> all = new ArrayList<>();
            try {
                List<Future<List<Video>>> fs = new ArrayList<>();
                for (Channel c : targets) fs.add(pool.submit(() -> Provider.of(c.service).videos(c)));
                for (int i = 0; i < targets.size(); i++) {
                    String k = tkeys.get(i);
                    List<Video> mine = new ArrayList<>();
                    try {
                        for (Video v : fs.get(i).get()) if (!v.live && mine.size() < 5) mine.add(v);
                    } catch (Exception ignored) {
                    }
                    Collections.sort(mine, (x, y) -> Long.compare(y.startedAt, x.startedAt));
                    groupVideos.put(k, mine);
                    groupVideosAt.put(k, System.currentTimeMillis());
                    all.addAll(mine);
                }
            } finally {
                pool.shutdownNow();
            }
            main.post(() -> {
                if (gone()) return;
                if (store.updateFrom(all)) fillContinue();
                fillGroups(store.allFollowed());
                groupsLoading = false;
            });
        });
    }

    private void fillRecent() {
        View focused = getCurrentFocus();
        boolean hadFocus = holdFocus(focused, recentRow);
        recentRow.removeAllViews();
        List<Channel> list = store.recentChannels();
        list.removeIf(c -> !Provider.shown(c.service));
        int limit = store.recentLimit();
        if (list.size() > limit) list = new ArrayList<>(list.subList(0, limit));
        Map<Service, Integer> recCounts = new EnumMap<>(Service.class);
        for (Channel rc : list) recCounts.merge(rc.service, 1, Integer::sum);
        Service effRecent = fillFilterBar(recentFilterBar, recCounts, recentFilter, s -> {
            recentFilter = s;
            store.setHomeFilter("recent", s);
            ((android.widget.HorizontalScrollView) recentRow.getParent()).scrollTo(0, 0);
            fillRecent();
        });
        Ui.setRowVisible(recentRow, !list.isEmpty());
        for (Channel rc : list) {
            if (effRecent != null && rc.service != effRecent) continue;
            Channel liveMatch = fresh == null ? null : fresh.get(rc.key().toLowerCase(java.util.Locale.ROOT));
            Channel c = liveMatch != null ? liveMatch : rc;
            String st = c.live ? Ui.join("LIVE", c.viewers > 0 ? Ui.count(c.viewers) : null) : "";
            LinearLayout card = Ui.channelCard(this, images, c.service, c.name, c.avatar, c.live, st);
            card.setOnClickListener(v -> ChannelActivity.open(this, c));
            card.setOnLongClickListener(v -> {
                Sheet.show(this, c.name, rows -> {
                    if (c.live) rows.add(new Sheet.Row("▶  Watch live", null, () -> Ui.openLive(this, c), false));
                    rows.add(new Sheet.Row("👤  Open channel", "Past streams and info", () -> ChannelActivity.open(this, c), false));
                    boolean fol = store.isFollowed(c);
                    rows.add(new Sheet.Row(fol ? "★  Unfollow" : "☆  Follow", null, () -> {
                        if (fol) store.unfollow(c);
                        else store.follow(c);
                        loadFollowing();
                    }, false));
                    rows.add(new Sheet.Row("✕  Remove from recently watched", null, () -> {
                        store.removeRecentChannel(c);
                        fillRecent();
                    }, false));
                    rows.add(new Sheet.Row("🗑  Clear recently watched", null, () -> {
                        store.clearRecentChannels();
                        fillRecent();
                    }, false));
                });
                return true;
            });
            card.setTag("c:" + c.key());
            recentRow.addView(card, Ui.cardParams(this, Ui.CHANNEL_W));
        }
        if (hadFocus) restoreFocus(recentRow, recentFilterBar);
    }

    private void fillLineups() {
        View focused = getCurrentFocus();
        boolean hadFocus = holdFocus(focused, lineupsRow);
        lineupsRow.removeAllViews();
        List<Store.Lineup> list = store.lineups();
        Ui.setRowVisible(lineupsRow, !list.isEmpty());
        for (Store.Lineup l : list) {
            StringBuilder names = new StringBuilder();
            for (Channel c : l.channels) {
                if (names.length() > 0) names.append(", ");
                names.append(c.name);
            }
            String sub = (l.focus ? "Focus" : "Grid") + " · " + l.channels.size() + " streams · " + names;
            LinearLayout card = Ui.wideCard(this, images, null, null, 0, 0, l.name, sub);
            card.setOnClickListener(v -> MultiView.openLineup(this, l));
            card.setOnLongClickListener(v -> {
                Sheet.show(this, l.name, rows -> {
                    rows.add(new Sheet.Row("▶  Open line-up", sub, () -> MultiView.openLineup(this, l), false));
                    rows.add(new Sheet.Row("🗑  Delete line-up", null, () -> {
                        store.deleteLineup(l.name);
                        fillLineups();
                    }, false));
                });
                return true;
            });
            card.setTag("l:" + l.name);
            lineupsRow.addView(card, Ui.cardParams(this, Ui.WIDE_W));
        }
        if (hadFocus) restoreFocus(lineupsRow, null);
    }

    private void loadFollowing() {
        final int gen = ++followGen;
        lastFollowLoad = System.currentTimeMillis();
        lastFollowKeys = followKeys();
        List<Store.Followed> list = store.allFollowed();
        list.removeIf(f -> !Provider.shown(f.service));
        // Recently watched channels you don't follow are checked too, so their cards can say LIVE.
        List<Store.Followed> extra = new ArrayList<>();
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Store.Followed f : list) have.add(f.key().toLowerCase(java.util.Locale.ROOT));
        if (store.homeRowShown("recent")) {
            List<Channel> recent = store.recentChannels();
            for (int i = 0; i < Math.min(store.recentLimit(), recent.size()); i++) {
                Channel rc = recent.get(i);
                if (Provider.shown(rc.service) && have.add(rc.key().toLowerCase(java.util.Locale.ROOT))) extra.add(Store.Followed.of(rc));
            }
        }
        if (list.isEmpty() && extra.isEmpty()) {
            followLoading = false;
            pastAll.videos.clear();
            pastAll.lastKeys = "";
            fillFollowing();
            fillPast();
            return;
        }
        followLoading = true;
        fillFollowing();
        Map<Service, List<Store.Followed>> byService = new EnumMap<>(Service.class);
        List<Store.Followed> all = new ArrayList<>(list);
        all.addAll(extra);
        for (Store.Followed f : all) {
            if (!Provider.usable(f.service)) continue;
            List<Store.Followed> l = byService.get(f.service);
            if (l == null) byService.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        io.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(4);
            Map<String, Channel> out = new HashMap<>();
            try {
                List<Future<List<Channel>>> fs = new ArrayList<>();
                for (Map.Entry<Service, List<Store.Followed>> e : byService.entrySet()) {
                    fs.add(pool.submit(() -> Provider.of(e.getKey()).refresh(e.getValue())));
                }
                for (Future<List<Channel>> f : fs) {
                    try {
                        for (Channel c : f.get()) out.put(c.key().toLowerCase(java.util.Locale.ROOT), c);
                    } catch (Exception ignored) {
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            main.post(() -> {
                if (gen != followGen || gone()) return;
                followLoading = false;
                for (Channel c : out.values()) store.refreshFollowed(c);
                fresh = out;
                fillFollowing();
                loadPast(false);
            });
        });
    }

    // ---------------- Past streams from followed channels ----------------

    private void fillPast() {
        fillPast(pastAll);
    }

    private void fillPast(PastState st) {
        LinearLayout row = st.row;
        View focused = getCurrentFocus();
        boolean hadFocus = holdFocus(focused, row);
        row.removeAllViews();
        List<Video> shown = new ArrayList<>();
        for (Video v : st.videos) if (Provider.shown(v.service)) shown.add(v);
        Map<Service, Integer> counts = new EnumMap<>(Service.class);
        for (Service s : Service.values()) {
            int c = pastToShow(shown, s).size();
            if (c > 0) counts.put(s, c);
        }
        Service effPast = fillFilterBar(pastFilterBar, counts, pastFilter, s -> {
            pastFilter = s;
            store.setHomeFilter("past", s);
            ((android.widget.HorizontalScrollView) row.getParent()).scrollTo(0, 0);
            fillPast(st);
        });
        Ui.setRowVisible(row, !shown.isEmpty());
        for (Video v : pastToShow(shown, effPast)) addVideoCard(row, v);
        if (hadFocus) restoreFocus(row, pastFilterBar);
    }

    /** A past stream's card: thumbnail, length, how far you got. */
    private void addVideoCard(LinearLayout row, Video v) {
        Store.Progress p = store.getFor(v);
        float frac = p == null ? 0 : p.fraction();
        String sub = Ui.join(v.channelName, Ui.videoSubtitle(this, v, p));
        LinearLayout card = Ui.inProgress(Ui.tag(Ui.wideCard(this, images, v.thumb, Ui.clock(v.durationMs), 0xCC000000, frac, v.title, sub), v.service),
                Ui.started(p));
        card.setOnClickListener(x -> Ui.openVideo(this, v, store));
        card.setOnLongClickListener(x -> {
            Ui.videoOptions(this, v, store, () -> {
                fillContinue();
                fillWatchLater();
                fillPast();
                fillGroups(store.allFollowed());
            });
            return true;
        });
        card.setTag("v:" + v.key());
        row.addView(card, Ui.cardParams(this, Ui.WIDE_W));
    }

    private void loadPast(boolean force) {
        List<Store.Followed> all = store.allFollowed();
        all.removeIf(f -> !Provider.usable(f.service));
        // A hidden row isn't loaded at all.
        loadPast(pastAll, store.homeRowShown("past") ? all : new ArrayList<>(), force);
    }

    private void loadPast(PastState st, List<Store.Followed> list, boolean force) {
        StringBuilder keys = new StringBuilder();
        for (Store.Followed f : list) keys.append(f.key().toLowerCase(java.util.Locale.ROOT)).append(',');
        keys.append(store.pastSettingsKey());
        String keyStr = keys.toString();
        if (list.isEmpty()) {
            st.videos.clear();
            st.lastKeys = "";
            fillPast(st);
            return;
        }
        if (!force && keyStr.equals(st.lastKeys) && System.currentTimeMillis() - st.lastLoad < 5 * 60_000) {
            fillPast(st);
            return;
        }
        st.lastKeys = keyStr;
        st.lastLoad = System.currentTimeMillis();
        final int gen = ++st.gen;
        final List<Channel> targets = new ArrayList<>();
        // Round-robin across services so followed channels on smaller-count services (e.g. Kick/YouTube) are always included.
        Map<Service, List<Store.Followed>> bySvc = new EnumMap<>(Service.class);
        for (Store.Followed f : list) {
            List<Store.Followed> l = bySvc.get(f.service);
            if (l == null) bySvc.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        for (int i = 0; targets.size() < 16; i++) {
            boolean any = false;
            for (List<Store.Followed> l : bySvc.values()) {
                if (i < l.size()) {
                    any = true;
                    Store.Followed f = l.get(i);
                    Channel c = fresh == null ? null : fresh.get(f.key().toLowerCase(java.util.Locale.ROOT));
                    if (c == null) {
                        c = new Channel();
                        c.service = f.service;
                        c.id = f.id;
                        c.login = f.id;
                        c.name = f.name;
                        c.avatar = f.avatar;
                    }
                    targets.add(c);
                    if (targets.size() >= 16) break;
                }
            }
            if (!any) break;
        }
        // Each service's channels already come back with their recent streams in one request: keep up to a row's worth.
        final int perChannel = store.pastCount();
        io.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(3);
            List<Video> found = new ArrayList<>();
            try {
                List<Future<List<Video>>> fs = new ArrayList<>();
                for (Channel c : targets) fs.add(pool.submit(() -> Provider.of(c.service).videos(c)));
                for (Future<List<Video>> f : fs) {
                    try {
                        int n = 0;
                        for (Video v : f.get()) {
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
            found = withinAge(found); // all of them: "All" is trimmed when shown, a service pill shows that service's own
            
            final List<Video> out = found;
            main.post(() -> {
                if (gen != st.gen || gone()) return;
                // Saved entries of streams that have ended since lose their LIVE mark (and learn their full length).
                if (store.updateFrom(out)) fillContinue();
                st.videos = out;
                MultiView.seedPastCache(store, out);
                fillPast(st);
            });
        });
    }

    /** Settings → Home screen → Past streams → How far back. */
    private List<Video> withinAge(List<Video> list) {
        int days = store.pastDays();
        if (days <= 0) return list;
        long since = System.currentTimeMillis() - days * 86_400_000L;
        List<Video> out = new ArrayList<>();
        for (Video v : list) if (v.startedAt <= 0 || v.startedAt >= since) out.add(v);
        return out;
    }

    /**
     * What the row shows, newest first: up to cap streams per service, so the All pill always
     * equals the exact sum of the service pills and every service's streams appear in All.
     */
    private List<Video> pastToShow(List<Video> newestFirst, Service only) {
        int limit = store.pastCount();
        int perSvc = store.pastPerService();
        int cap = perSvc > 0 ? Math.min(limit, perSvc) : limit;
        Map<Service, Integer> n = new EnumMap<>(Service.class);
        List<Video> out = new ArrayList<>();
        for (Video v : newestFirst) {
            if (only != null && v.service != only) continue;
            int had = n.containsKey(v.service) ? n.get(v.service) : 0;
            if (had >= cap) continue;
            n.put(v.service, had + 1);
            out.add(v);
        }
        return out;
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (Sheet.key(this, e)) return true;
        if (Ui.menuKey(this, e)) return true;
        if (side != null && sideKey(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    /** Back just closed the menu: the next Back leaves Rewind (any other key and Back opens the menu again). */
    private boolean backExits, eatBackUp;

    /**
     * ← at the left edge (or Back) opens the menu; → goes back to where you were; Back in the menu closes it,
     * and Back again leaves Rewind.
     */
    private boolean sideKey(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == android.view.KeyEvent.ACTION_DOWN;
        View f = getCurrentFocus();
        boolean inSide = f != null && side.contains(f);
        if (down && k != android.view.KeyEvent.KEYCODE_BACK) backExits = false;
        if (k == android.view.KeyEvent.KEYCODE_BACK && !down && eatBackUp) { // the rest of the press that closed the menu
            eatBackUp = false;
            return true;
        }
        if (k == android.view.KeyEvent.KEYCODE_BACK && backExits && !inSide) return false; // leaves Rewind
        if (k == android.view.KeyEvent.KEYCODE_BACK && inSide) {
            View back = lastContent != null && lastContent.isShown() ? lastContent : firstIn(col);
            if (back == null) return false;
            if (down && e.getRepeatCount() == 0) {
                back.requestFocus();
                backExits = true;
                eatBackUp = true;
            }
            return true;
        }
        if ((k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) && !inSide && f != null) {
            // Inside a horizontal row, step cleanly between adjacent cards and never jump to another row or overshoot into SideBar.
            if (f.getParent() instanceof LinearLayout && f.getParent().getParent() instanceof android.widget.HorizontalScrollView) {
                LinearLayout row = (LinearLayout) f.getParent();
                android.widget.HorizontalScrollView hs = (android.widget.HorizontalScrollView) row.getParent();
                int idx = row.indexOfChild(f);
                if (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (down) {
                        for (int i = idx + 1; i < row.getChildCount(); i++) {
                            View nxt = row.getChildAt(i);
                            if (nxt.isFocusable() && nxt.getVisibility() == View.VISIBLE) {
                                lastRowStepAt = android.os.SystemClock.uptimeMillis();
                                nxt.requestFocus();
                                break;
                            }
                        }
                    }
                    return true;
                }
                if (idx > 0) {
                    if (down) {
                        for (int i = idx - 1; i >= 0; i--) {
                            View prev = row.getChildAt(i);
                            if (prev.isFocusable() && prev.getVisibility() == View.VISIBLE) {
                                lastRowStepAt = android.os.SystemClock.uptimeMillis();
                                prev.requestFocus();
                                if (i == 0) hs.smoothScrollTo(0, 0);
                                break;
                            }
                        }
                    }
                    return true;
                }
                // At card 0: snap scroll to 0; only open SideBar on a deliberate fresh ◀ press (not while rapidly scrolling left).
                if (down) {
                    hs.smoothScrollTo(0, 0);
                    if (e.getRepeatCount() == 0 && android.os.SystemClock.uptimeMillis() - lastRowStepAt > 350) {
                        lastContent = f;
                        side.focus();
                    }
                }
                return true;
            }
            if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                View next = android.view.FocusFinder.getInstance().findNextFocus((ViewGroup) f.getRootView(), f, View.FOCUS_LEFT);
                if (next == null || side.contains(next)) {
                    if (down && e.getRepeatCount() == 0) {
                        lastContent = f;
                        side.focus();
                    }
                    return true;
                }
            }
            return false;
        }
        if (inSide && k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (!down) return true;
            View back = lastContent != null && lastContent.isShown() ? lastContent : firstIn(col);
            if (back != null) back.requestFocus();
            return true;
        }
        if (inSide && (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (down) side.move(k == android.view.KeyEvent.KEYCODE_DPAD_DOWN);
            return true;
        }
        if (inSide && k == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return true;
        if (k == android.view.KeyEvent.KEYCODE_BACK && !inSide && f != null) {
            if (down && e.getRepeatCount() == 0) {
                lastContent = f;
                side.focus();
            }
            return true;
        }
        return false;
    }

    private static boolean isInside(View v, View parent) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) {
            if (x == parent) return true;
        }
        return false;
    }
}
