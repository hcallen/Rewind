package app.rewind;

import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Per-pane diagnostics. Only samples while visible, on the player's normal update cycle. */
final class StreamHealth {
    enum State {
        LOADING("Loading…", 0xFFEBC16B), PLAYING("Playing", Ui.ACCENT),
        BUFFERING("Buffering", 0xFFFFB454), PAUSED("Paused", 0xFF9CCEFF),
        ENDED("The stream has ended.", Ui.MUTED), ERROR("Playback error", 0xFFFF7878);

        final String label;
        final int color;

        State(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    private static final Pattern RESOLUTION = Pattern.compile("[1-9][0-9]{0,4}x[1-9][0-9]{0,4}");
    /** Where the panels can sit, and their names. */
    static final String[] CORNERS = {"top-left", "top-right", "bottom-left", "bottom-right"};
    static final String[] CORNER_NAMES = {"Top left", "Top right", "Bottom left", "Bottom right"};
    private final Store store;
    private FrameLayout root; // not final: the listeners below read it once it's set
    private final LinearLayout panel;
    private final InfoPanel view;
    /** Chat stats' panel, if any. */
    private LinearLayout extra;
    /** Device status' panel while this stream's corner holds it (one per screen), else null. */
    private LinearLayout device;
    /** One column per corner, made when first used. When both panels share a corner they stack in its column,
     *  Stream health first, both as wide as the wider one. */
    private final LinearLayout[] columns = new LinearLayout[CORNERS.length];
    private boolean small;
    private int left, top;
    private State previous;
    /** Even volume's gain now ("+4.5 dB", "Off"), set by the player before each render; null: not shown. */
    String evenVolume;
    private long lastSample, bufferedMs;
    private long lastDrops = -1;

    StreamHealth(FrameLayout root, Store store) {
        this.root = root;
        this.store = store;
        Context c = root.getContext();
        panel = box(c);
        view = new InfoPanel(panel, null, this::roomPx);
        place(false, 0, 0);
        sync();
        // Chat shown, hidden or moved, or a panel grew: check the panels still keep clear of it.
        root.addOnLayoutChangeListener(relaid);
        // Shown, hidden or moved elsewhere (Settings, the phone & computer page): the panels follow at once.
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefs);
    }

    private final View.OnLayoutChangeListener relaid = (v, l, t, r, b, ol, ot, or, ob) -> v.post(this::margins);

    /** Held here: preferences keep listeners only weakly. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener prefs = (sp, key) -> {
        if ("healthShown".equals(key) || "healthPosition".equals(key) || "chatStatsPosition".equals(key) || "devicePosition".equals(key)
                || "chatPosition".equals(key) || "chatArea".equals(key))
            this.root.post(this::sync);
    };

    /** Stops following the settings (the view is closing). */
    void release() {
        if (device != null) dropDevice(device);
        root.getContext().getSharedPreferences("settings", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefs);
        root.removeOnLayoutChangeListener(relaid);
    }

    static String corner(String place) {
        for (String c : CORNERS) if (c.equals(place)) return c;
        return CORNERS[0];
    }

    static String cornerName(String place) {
        return CORNER_NAMES[java.util.Arrays.asList(CORNERS).indexOf(corner(place))];
    }

    static LinearLayout box(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(0x800D1117, Ui.dp(c, 8)));
        box.setVisibility(View.GONE);
        return box;
    }

    /** Another panel in the same look (Chat stats fills it with rows). */
    LinearLayout extraPanel() {
        extra = box(root.getContext());
        pad(extra);
        arrange();
        return extra;
    }

    /** Holds Device status' panel in its corner, after this stream's own panels there. */
    void holdDevice(LinearLayout box) {
        device = box;
        pad(box);
        arrange();
    }

    /** Gives it up (another stream's corner holds it now, or this one is closing). */
    void dropDevice(LinearLayout box) {
        if (box.getParent() != null && java.util.Arrays.asList(columns).contains(box.getParent())) ((android.view.ViewGroup) box.getParent()).removeView(box);
        if (device == box) device = null;
    }

    /** The width a panel may take (px): its view's (one pane in multi-view) beside any chat in it; 0 before it's laid out. */
    int roomPx() {
        if (root == null || root.getWidth() == 0) return 0;
        Context c = root.getContext();
        return room(root.getWidth(), left, pad(c), chatInView() ? ChatLayout.widthIn(root, store) + Ui.dp(c, 18) : 0, Ui.dp(c, 160));
    }

    /**
     * The width a panel may take in a view {@code width} wide whose video starts {@code left} in: less its side gaps
     * ({@code pad}) and any chat drawn in the view ({@code chat}, with its gap), and never under {@code least}.
     */
    static int room(int width, int left, int pad, int chat, int least) {
        return Math.max(least, width - 2 * (left + pad) - chat);
    }

    /** The gap between the panels and the view's side. */
    private int pad(Context c) {
        return Ui.dp(c, small ? 8 : 20);
    }

    /** Chat is drawn in this view (over or beside the video), not in multi-view's own chat column. */
    private boolean chatInView() {
        return chatShown != null && chatShown.getAsBoolean() && !ChatLayout.columnOn();
    }

    /** Small panes (multi-view): smaller text. */
    boolean small() {
        return small;
    }

    private LinearLayout column(int i) {
        if (columns[i] != null) return columns[i];
        Context c = root.getContext();
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        // A gap between two panels in one corner; none beside a hidden one.
        android.graphics.drawable.GradientDrawable gap = new android.graphics.drawable.GradientDrawable();
        gap.setSize(0, Ui.dp(c, 8));
        col.setDividerDrawable(gap);
        col.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        int g = (i < 2 ? Gravity.TOP : Gravity.BOTTOM) | (i % 2 == 0 ? Gravity.START : Gravity.END);
        root.addView(col, new FrameLayout.LayoutParams(-2, -2, g));
        columns[i] = col;
        return col;
    }

    /** Puts each panel in its corner's column: Stream health first. */
    private void arrange() {
        int h = java.util.Arrays.asList(CORNERS).indexOf(store.healthPosition());
        int x = java.util.Arrays.asList(CORNERS).indexOf(store.chatStatsPosition());
        move(panel, h, 0);
        if (extra != null) move(extra, x, x == h ? 1 : 0);
        if (device != null) {
            int d = java.util.Arrays.asList(CORNERS).indexOf(store.devicePosition());
            move(device, d, (d == h ? 1 : 0) + (extra != null && d == x ? 1 : 0));
        }
        margins();
    }

    private void move(LinearLayout box, int corner, int at) {
        LinearLayout col = column(corner);
        if (box.getParent() == col && col.indexOfChild(box) == at) return;
        if (box.getParent() != null) ((android.view.ViewGroup) box.getParent()).removeView(box);
        col.addView(box, Math.min(at, col.getChildCount()), new LinearLayout.LayoutParams(-1, -2));
    }

    /**
     * A bottom corner's gap from the bottom ({@code base}), lifted above the bar along the bottom ({@code bar}) while
     * it shows, but only where that keeps it clear of the panels in the top corner above (ending at {@code aboveEnd},
     * 0 for none) in a view {@code height} tall: else it stays down, over the bar, which soon hides.
     */
    static int bottomGap(int base, int bar, int height, int colHeight, int aboveEnd) {
        int lifted = Math.max(base, bar);
        return aboveEnd > 0 && height - lifted - colHeight < aboveEnd ? base : lifted;
    }

    private void pad(View v) {
        Context c = v.getContext();
        int p = Ui.dp(c, small ? 8 : 12), q = Ui.dp(c, small ? 5 : 8);
        v.setPadding(p, q, p, q);
    }

    /** {@code left, top}: where the video starts in the view (black bars). */
    void place(boolean small, int left, int top) {
        this.small = small;
        this.left = left;
        this.top = top;
        arrange();
        pad(panel);
        if (extra != null) pad(extra);
        if (device != null) pad(device);
        if (shown()) view.end(small); // the text size follows at once
    }

    /** Whether this view's chat is on screen (set by the stream): the panels keep clear of it. */
    java.util.function.BooleanSupplier chatShown;
    /** Bars along the bottom (seek bar, channel bar): panels in the bottom corners sit above them while they show. */
    final List<View> bottomBars = new ArrayList<>();

    /** Each column at its corner, moved sideways off the chat when they'd overlap. */
    private void margins() {
        Context c = root.getContext();
        int pad = pad(c), edge = Ui.dp(c, small ? 6 : 10), h = root.getHeight();
        boolean chat = chatInView() && h > 0;
        String pos = store.chatPosition();
        boolean chatRight = pos.endsWith("right"), chatSide = ChatLayout.isSide(pos);
        int chatW = chat ? ChatLayout.widthIn(root, store) : 0, m = Ui.dp(c, 18);
        int chatH = Math.round(h * ChatLayout.CORNER_HEIGHT);
        int chatTop = pos.startsWith("top") ? m : h - m - chatH;
        int bars = 0;
        for (View bar : bottomBars) if (bar.getVisibility() == View.VISIBLE && bar.getParent() == root) bars = Math.max(bars, bar.getHeight());
        int topT = Math.max(top + edge, small ? Ui.dp(c, 54) : 0);
        for (int i = 0; i < columns.length; i++) {
            LinearLayout col = columns[i];
            if (col == null) continue;
            boolean topCorner = i < 2, right = i % 2 == 1;
            // The same small gap from the top and the bottom edge (or the bar along the bottom, while it shows).
            LinearLayout above = topCorner ? null : columns[i - 2]; // the top corner on the same side
            int aboveEnd = above == null || above.getMeasuredHeight() == 0 ? 0 : topT + above.getMeasuredHeight();
            int t = topCorner ? topT : 0, bm = topCorner ? 0 : bottomGap(top + edge, bars + edge, h, col.getMeasuredHeight(), aboveEnd);
            int away = 0; // how far to move off the chat
            if (chat && chatRight == right) {
                if (chatSide) away = chatW;
                else {
                    int ch = col.getMeasuredHeight(), y = topCorner ? t : h - bm - ch;
                    if (ch == 0 || (y < chatTop + chatH && y + ch > chatTop)) away = chatW + m;
                }
            }
            int l = left + pad + (right ? 0 : away), r = left + pad + (right ? away : 0);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) col.getLayoutParams();
            if (lp.leftMargin == l && lp.topMargin == t && lp.rightMargin == r && lp.bottomMargin == bm) continue;
            lp.setMargins(l, t, r, bm);
            col.setLayoutParams(lp);
        }
    }

    boolean shown() {
        return panel.getVisibility() == View.VISIBLE;
    }

    /** Shows, hides and places the panel to match the settings. */
    void sync() {
        arrange();
        boolean want = store.healthShown();
        if (want == shown()) return;
        if (want) {
            previous = null;
            bufferedMs = 0;
            panel.setVisibility(View.VISIBLE);
            render(State.LOADING, new String[0][], -1, -1, -1);
        } else panel.setVisibility(View.GONE);
    }

    /** The options row: opens the Stream health page; {@code back} returns to the options. */
    Sheet.Row row(android.app.Activity a, Runnable back) {
        return panelRow(a, "📊", "Stream health", "Show stream health", store::healthShown, store::setHealthShown, store::healthPosition, store::setHealthPosition, back);
    }

    /**
     * A panel's options row ({@code icon}, {@code name}: "Stream health", "Device status"), opening its own page: show
     * it ({@code show}: that row's title), and where it sits. The panels follow the settings as they change.
     */
    static Sheet.Row panelRow(android.app.Activity a, String icon, String name, String show, java.util.function.BooleanSupplier shown,
                              java.util.function.Consumer<Boolean> setShown, java.util.function.Supplier<String> place,
                              java.util.function.Consumer<String> setPlace, Runnable back) {
        Runnable[] page = new Runnable[1];
        page[0] = () -> Sheet.show(a, name, rows -> {
            rows.add(new Sheet.Row(icon + "  " + show, shown.getAsBoolean() ? "Shown" : "Hidden",
                    () -> setShown.accept(!shown.getAsBoolean()), true));
            rows.add(cornerRow(a, name + " position", place.get(), setPlace, () -> {
                page[0].run();
                Sheet s = Sheet.current(a);
                if (s != null) s.focusRow("📍");
            }));
        }).onBack(back);
        return new Sheet.Row(icon + "  " + name, shown.getAsBoolean() ? "Shown" : "Hidden", page[0], false);
    }

    /** A position row: four corners, so a page listing them all. */
    static Sheet.Row cornerRow(android.app.Activity a, String title, String now, java.util.function.Consumer<String> set, Runnable back) {
        return new Sheet.Row("📍  " + title, cornerName(now), () -> Ui.choiceSheet(a, title, CORNER_NAMES,
                java.util.Arrays.asList(CORNERS).indexOf(corner(now)), i -> set.accept(CORNERS[i]), back), false);
    }

    void suspend() {
        previous = null;
    }

    static String format(String resolution, double fps, double kbps) {
        StringBuilder b = new StringBuilder(resolution);
        if (fps > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(Math.round(fps)).append(" fps");
        }
        if (kbps > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(String.format(Locale.ROOT, "%.2f Mbps", kbps / 1000));
        }
        return b.toString();
    }

    void web(State state, JSONObject stats, boolean live) {
        if (stats == null) {
            render(state, new String[0][], -1, -1, -1);
            return;
        }
        String resolution = stats.optString("videoResolution", "");
        if (!RESOLUTION.matcher(resolution).matches()) resolution = "";
        String video = format(resolution.replace('x', '×'), stats.optDouble("fps", -1), stats.optDouble("playbackRate", -1));
        double speed = stats.optDouble("speed", -1);
        render(state, new String[][]{{"Video", video}, {"Speed", speed > 0 ? StreamView.speedLabel((float) speed) : ""}},
                stats.optDouble("bufferSize", -1), live ? stats.optDouble("hlsLatencyBroadcaster", -1) : -1, stats.optLong("skippedFrames", -1));
    }

    // Player counters include earlier playback. Only compare consecutive playing samples.
    static String droppedFrames(long total, long prior, long elapsedMs) {
        if (prior < 0 || total < prior || elapsedMs < 250 || elapsedMs > 2500)
            return String.valueOf(total);
        return String.format(Locale.ROOT, "%d (%.1f/s)", total, (total - prior) * 1000.0 / elapsedMs);
    }

    /** {@code info}: {label, value} rows about the video and audio (empty values are left out). */
    void render(State state, String[][] info, double buffer, double delay, long drops) {
        long now = SystemClock.uptimeMillis();
        // Ignore gaps from a suspended player or WebView. Buffering time starts when the panel opens.
        if (previous == State.BUFFERING && now - lastSample <= 2500) bufferedMs += now - lastSample;
        long prior = previous == State.PLAYING && state == State.PLAYING ? lastDrops : -1;
        long elapsedMs = now - lastSample;
        lastDrops = drops;
        previous = state;
        lastSample = now;
        view.begin();
        view.title(I18n.t("Stream health"), "●  " + I18n.t(state.label), state.color);
        for (String[] r : info) view.row(r[0], r[1]);
        if (evenVolume != null) view.row("Even volume", evenVolume);
        if (buffer >= 0) view.row("Buffer", seconds(buffer));
        if (delay >= 0) view.row("Live delay", seconds(delay));
        if (drops >= 0) view.row("Dropped frames", droppedFrames(drops, prior, elapsedMs));
        view.row("Time buffering", seconds(bufferedMs / 1000.0));
        view.end(small);
    }

    private static String seconds(double s) {
        return String.format(Locale.ROOT, "%.1f s", s);
    }
}
