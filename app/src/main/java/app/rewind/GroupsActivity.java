package app.rewind;

import android.app.Activity;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Group browser and manager: shows only the streams in the chosen group, with OK starting the stream. */
public final class GroupsActivity extends Activity {
    private Store store;
    private SideBar side;
    private LinearLayout bar;
    private GridView grid;
    private TextView count, empty;
    private Store.Group group;
    private Service serviceFilter;
    private String barSig = "";
    private final ImageLoader images = new ImageLoader();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Channel> channels = new ArrayList<>();
    private final Map<String, Channel> followed = new LinkedHashMap<>();
    private final List<Service> groupServices = new ArrayList<>();
    private final List<Channel> barLive = new ArrayList<>();
    private final List<GroupCard> barChoices = new ArrayList<>();
    private final Set<Channel> requestedStarts = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean loadingVideos;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Provider.init(this);
        Ui.fullScreenBg(this);
        store = new Store(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 22);
        page.setPadding(pad, pad, pad, 0);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.title(this, "Groups"), new LinearLayout.LayoutParams(0, -2, 1));
        count = Ui.text(this, "", 14, Ui.MUTED, true);
        head.addView(count);
        page.addView(head);
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setFocusable(false);
        strip.setClipToPadding(false);
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 16));
        strip.addView(bar);
        page.addView(strip);
        empty = Ui.text(this, "No streams in this group yet", 15, Ui.MUTED, false);
        empty.setPadding(0, Ui.dp(this, 16), 0, 0);
        empty.setVisibility(View.GONE);
        page.addView(empty);
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Ui.dp(this, 242));
        grid.setHorizontalSpacing(Ui.dp(this, 10));
        grid.setVerticalSpacing(Ui.dp(this, 10));
        grid.setSelector(Ui.rowBg(this));
        grid.setAdapter(new Tiles());
        grid.setOnItemClickListener((parent, tile, position, id) -> openStream(channels.get(position)));
        grid.setOnItemLongClickListener((parent, tile, position, id) -> {
            Ui.channelSheet(this, store, channels.get(position), this::reload);
            return true;
        });
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        side = SideBar.secondary(this, this::reload);
        setContentView(side.wrap(page));
        reload();
    }

    private void openStream(Channel c) {
        if (c.live) Ui.openLive(this, c, store);
        else ChannelActivity.open(this, c);
    }

    private void reload() {
        followed.clear();
        Map<String, Channel> live = LiveState.read().live;
        for (Store.Followed f : Ui.shownFollowed(store)) {
            String key = LiveState.key(f);
            Channel c = live.containsKey(key) ? live.get(key) : f.channel();
            GroupSort.fillStartedAt(c);
            followed.put(key, c);
        }
        select(group == null ? "" : group.name, true);
    }

    static List<Channel> members(Store.Group group, Map<String, Channel> followed) {
        List<Channel> out = new ArrayList<>();
        for (String key : group.keys) {
            Channel c = followed.get(key);
            if (c != null) out.add(c);
        }
        return out;
    }

    static List<Channel> filterService(List<Channel> list, Service service) {
        if (service == null) return list;
        List<Channel> out = new ArrayList<>();
        for (Channel c : list) if (c.service == service) out.add(c);
        return out;
    }

    /** Signature of the top action strip; unchanged updates skip rebuilding the pill views. */
    static String barSignature(Store.Group g, Service serviceFilter, boolean hasServices, boolean canAdd,
                               int memberCount, int liveCount, int choiceCount) {
        if (g == null) return "none";
        return g.name + "|" + (serviceFilter == null ? "" : serviceFilter.name()) + "|" + hasServices + "|" + canAdd
                + "|" + g.sort + "|" + (memberCount > 1) + "|" + GroupCard.multi(liveCount) + "|" + (choiceCount > 1);
    }

    static boolean updateChannels(List<Channel> shown, List<Channel> next) {
        if (shown.equals(next)) return false;
        shown.clear();
        shown.addAll(next);
        return true;
    }

    private void select(String name) {
        select(name, true);
    }

    private void select(String name, boolean focusBar) {
        String prevName = group == null ? null : group.name;
        List<Store.Group> all = store.groups();
        group = all.isEmpty() ? null : all.get(0);
        for (Store.Group g : all) if (g.name.equalsIgnoreCase(name)) group = g;
        boolean sameGroup = prevName != null && group != null && prevName.equalsIgnoreCase(group.name);
        if (!sameGroup) serviceFilter = null;

        groupServices.clear();
        List<Channel> full = Collections.emptyList();
        if (group != null) {
            full = ordered();
            for (Channel c : full) if (!groupServices.contains(c.service)) groupServices.add(c.service);
            groupServices.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
            if (serviceFilter != null && !groupServices.contains(serviceFilter)) serviceFilter = null;
        }
        boolean inGrid = sameGroup && grid.hasFocus();
        int pos = grid.getSelectedItemPosition();
        Channel highlighted = inGrid && pos >= 0 && pos < channels.size() ? channels.get(pos) : null;
        if (updateChannels(channels, filterService(full, serviceFilter))) {
            ((Tiles) grid.getAdapter()).notifyDataSetChanged();
            // Recordings arriving can re-sort the tiles: keep the highlight on the same channel, not the same slot.
            int moved = movedTo(highlighted, channels);
            if (!inGrid) grid.setSelection(0);
            else if (moved >= 0 && moved != pos) grid.setSelection(moved);
        }
        boolean showEmpty = group != null && channels.isEmpty();
        if (showEmpty) {
            String msg = I18n.t(followed.isEmpty() ? "Follow channels to see them here" : "No streams in this group yet");
            if (!msg.contentEquals(empty.getText())) empty.setText(msg);
        }
        empty.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
        grid.setVisibility(showEmpty ? View.GONE : View.VISIBLE);
        actions(focusBar, full, channels);
        fetchMissingData(full);
    }

    private void fetchMissingData(List<Channel> list) {
        if (group == null || list.isEmpty()) return;
        if (list.size() > 1) {
            List<Channel> missingStarts = new ArrayList<>();
            for (Channel c : list) {
                GroupSort.fillStartedAt(c);
                if (GroupSort.needsStart(c, group.sort) && requestedStarts.add(c)) missingStarts.add(c);
            }
            if (!missingStarts.isEmpty()) {
                String name = group.name;
                GroupSort.fetchStarts(io, missingStarts, () -> {
                    if (!isFinishing() && !isDestroyed() && group != null && group.name.equalsIgnoreCase(name)) {
                        select(name, false);
                    }
                });
            }
        }
        if (!loadingVideos) {
            String name = group.name;
            if (MainActivity.fetchGroupVideos(io, list, all -> {
                loadingVideos = false;
                if (isFinishing() || isDestroyed() || group == null) return;
                store.updateFrom(all);
                if (!group.name.equalsIgnoreCase(name)) {
                    fetchMissingData(ordered());
                    return;
                }
                if (GroupSort.DEFAULT.equals(group.sort) || GroupSort.RECENT.equals(group.sort)) select(name, false);
                else {
                    List<Channel> full = ordered();
                    actions(false, full, channels);
                    fetchMissingData(full);
                }
            })) loadingVideos = true;
        }
    }

    private List<Channel> ordered() {
        List<Channel> list = members(group, followed);
        GroupSort.order(store, list, group.sort, MainActivity.groupVideos);
        return list;
    }

    private void serviceSheet(View anchor) {
        Ui.serviceSheet(this, anchor, groupServices, serviceFilter, service -> {
            serviceFilter = service;
            select(group.name, true);
        });
    }

    /** Where a highlighted channel is after the list changed, or -1 when it left. */
    static int movedTo(Channel was, List<Channel> now) {
        if (was == null) return -1;
        String key = LiveState.key(was);
        for (int i = 0; i < now.size(); i++) if (LiveState.key(now.get(i)).equals(key)) return i;
        return -1;
    }

    /** A pill's name: its label for icon pills, else its text. */
    private static String pillName(View v) {
        CharSequence name = v.getContentDescription();
        if (name == null && v instanceof TextView) name = ((TextView) v).getText();
        return name == null ? null : name.toString();
    }

    static int barFocusAfterRebuild(boolean focus, int index, String name, List<String> names) {
        // A background refresh can replace the focused pill while videos are loading; pills can appear before it.
        if (!focus && index < 0) return -1;
        int same = name == null ? -1 : names.indexOf(name);
        return same >= 0 ? same : Math.min(Math.max(0, index), names.size() - 1);
    }

    private void actions(boolean focus, List<Channel> full, List<Channel> shown) {
        barLive.clear();
        barChoices.clear();
        if (group != null) {
            String nextCount = I18n.channels(shown.size());
            if (!nextCount.contentEquals(count.getText())) count.setText(nextCount);
            List<Channel> playable = Store.dropHidden(shown);
            for (Channel c : playable) if (c.live) barLive.add(c);
            barChoices.addAll(GroupCard.choices(playable, MainActivity.groupVideos));
        } else {
            String none = I18n.t("No groups yet");
            if (!none.contentEquals(count.getText())) count.setText(none);
        }
        boolean hasServices = groupServices.size() > 1;
        boolean canAdd = !followed.isEmpty();
        String sig = barSignature(group, serviceFilter, hasServices, canAdd, full.size(), barLive.size(), barChoices.size());
        if (!sig.equals(barSig)) {
            barSig = sig;
            int index = bar.indexOfChild(getCurrentFocus());
            String focusedName = index >= 0 ? pillName(bar.getChildAt(index)) : null;
            bar.removeAllViews();
            String label = group == null ? "＋  " + I18n.t("New group") : "📁  " + group.name + "  ▾";
            TextView picker = GroupBar.pill(this, label, true, v -> Ui.pickGroup(this, v, store, group, this::select));
            picker.setMaxWidth(Ui.dp(this, 270));
            picker.setEllipsize(TextUtils.TruncateAt.END);
            bar.addView(picker);
            if (group != null) {
                final Store.Group g = group;
                if (hasServices) {
                    TextView svc = GroupBar.iconPill(this, Icons.TV);
                    CompactChip.action(svc, (serviceFilter == null ? I18n.t("All services") : serviceFilter.label) + " ▾", serviceFilter != null);
                    ServiceIcons.applyFilterIcon(svc, serviceFilter, 16);
                    svc.setOnClickListener(this::serviceSheet);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    slp.rightMargin = Ui.dp(this, 8);
                    bar.addView(svc, slp);
                }
                if (canAdd) {
                    TextView add = GroupBar.pill(this, "", false, v -> Ui.groupMembers(this, store, g.name, () -> select(g.name, false)));
                    CompactChip.symbol(add, I18n.t("Add stream"), "＋");
                    bar.addView(add);
                }
                GroupBar.add(this, bar, store, g, full.size() > 1, barLive, barChoices, () -> select(g.name, true));
            }
            List<String> names = new ArrayList<>();
            for (int i = 0; i < bar.getChildCount(); i++) names.add(pillName(bar.getChildAt(i)));
            int target = barFocusAfterRebuild(focus, index, focusedName, names);
            if (target >= 0) bar.getChildAt(target).requestFocus();
        } else if (focus && bar.getChildCount() > 0 && getCurrentFocus() == null) {
            bar.getChildAt(0).requestFocus();
        }
    }

    private final class Tiles extends BaseAdapter {
        public int getCount() { return channels.size(); }
        public Channel getItem(int i) { return channels.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View recycled, ViewGroup parent) {
            Channel c = getItem(i);
            Tile tile = recycled == null ? new Tile() : (Tile) recycled;
            tile.bind(c);
            return tile;
        }
    }

    private final class Tile extends LinearLayout {
        private final TextView name;
        private final LinearLayout icons;
        private Channel bound;
        Tile() {
            super(GroupsActivity.this);
            setGravity(Gravity.CENTER_VERTICAL);
            int pad = Ui.dp(getContext(), 12);
            setPadding(pad, pad, pad, pad);
            LinearLayout labels = new LinearLayout(getContext());
            labels.setOrientation(VERTICAL);
            labels.setPadding(pad, 0, 0, 0);
            name = Ui.rawText(getContext(), "", 15, Ui.TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(name);
            icons = new LinearLayout(getContext());
            icons.setGravity(Gravity.CENTER_VERTICAL);
            icons.setPadding(0, Ui.dp(getContext(), 4), 0, 0);
            labels.addView(icons);
            addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        }
        void bind(Channel c) {
            if (bound == c) return;
            if (bound != null) removeViewAt(0);
            addView(Ui.avatarView(getContext(), images, c.name, c.avatar, 42, c.live), 0);
            bound = c;
            name.setText(c.name);
            icons.removeAllViews();
            icons.addView(Ui.serviceIcon(getContext(), c.service),
                    new LinearLayout.LayoutParams(Ui.dp(getContext(), 18), Ui.dp(getContext(), 18)));
            if (c.live) {
                ImageView liveDot = Ui.liveIcon(getContext());
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(getContext(), 14), Ui.dp(getContext(), 14));
                dlp.leftMargin = Ui.dp(getContext(), 6);
                icons.addView(liveDot, dlp);
            }
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (Sheet.key(this, event)) return true;
        if (side.secondaryKey(event)) return true;
        // Keep vertical navigation inside the page, even while a pill changes width.
        if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && bar.hasFocus()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && !channels.isEmpty()) grid.requestFocus(View.FOCUS_DOWN);
            return true;
        }
        if (event.getKeyCode() == KeyEvent.KEYCODE_MENU && grid.hasFocus() && !channels.isEmpty()) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                int pos = grid.getSelectedItemPosition();
                if (pos >= 0 && pos < channels.size()) {
                    Ui.channelSheet(this, store, channels.get(pos), this::reload);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        images.shutdown();
        super.onDestroy();
    }
}
