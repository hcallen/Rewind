package app.rewind;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The home screen's left menu: a slim rail of icons that opens out with labels (and a "Jump to"
 * list of the home rows) when it has focus. It lies over the content, so opening and closing it
 * never re-lays out the rows.
 */
final class SideBar {
    static final int RAIL_DP = 76;
    static final int OPEN_DP = 270;

    private final Activity a;
    final ScrollView view;
    private final LinearLayout col;
    private final List<TextView> labels = new ArrayList<>();
    private final LinearLayout jump;
    private final TextView jumpTitle;
    private boolean open;
    private View current; // the entry focus returns to

    SideBar(Activity a) {
        this.a = a;
        col = column(a);
        view = panel(a, col);

        ImageView logo = new ImageView(a);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout brand = header(a, logo, "Rewind");
        labels.add((TextView) brand.getChildAt(1));
        col.addView(brand);

        jumpTitle = Ui.caps(a, "JUMP TO");
        jumpTitle.setPadding(Ui.dp(a, 14), Ui.dp(a, 18), 0, Ui.dp(a, 4));
        jump = new LinearLayout(a);
        jump.setOrientation(LinearLayout.VERTICAL);
        setOpen(false);
    }

    /** Adds an entry with an icon. The first one added is where focus lands at first. */
    View item(String icon, String label, Runnable run) {
        LinearLayout row = entry(icon, label, run);
        col.addView(row, col.getChildCount());
        if (current == null) current = row;
        return row;
    }

    private final java.util.Map<View, String> jumpNames = new java.util.WeakHashMap<>();

    /** Fills the "Jump to" list (labels only; shown while the menu is open). */
    void jumpTo(List<String> names, List<Runnable> actions) {
        // Keep the highlight on the same entry when the list is rebuilt.
        // Compared by the English name kept on the row (the label shown may be translated).
        String was = current != null && current.getParent() == jump ? jumpNames.get(current) : null;
        for (int i = 0; i < jump.getChildCount(); i++) labels.remove(((LinearLayout) jump.getChildAt(i)).getChildAt(0));
        jump.removeAllViews();
        for (int i = 0; i < names.size(); i++) {
            LinearLayout row = entry(null, names.get(i), actions.get(i));
            jumpNames.put(row, names.get(i));
            row.getChildAt(0).setPadding(Ui.dp(a, 2), 0, 0, 0);
            jump.addView(row);
            if (names.get(i).equals(was)) current = row;
        }
        if (was != null && (current == null || current.getParent() != jump)) current = col.getChildAt(1);
        if (jumpTitle.getParent() == null) {
            col.addView(jumpTitle);
            col.addView(jump);
        }
        setOpen(open);
    }

    private LinearLayout entry(String icon, String label, Runnable run) {
        LinearLayout row = entry(a, icon, label);
        labels.add((TextView) row.getChildAt(row.getChildCount() - 1));
        row.setOnClickListener(v -> {
            current = v;
            run.run();
        });
        row.setOnFocusChangeListener((v, has) -> {
            if (has) current = v;
            // The first entry: back to the very top, so the logo and name show again.
            if (has && col.indexOfChild(v) == 1) view.post(() -> view.smoothScrollTo(0, 0));
        });
        return row;
    }

    // ---------------- shared with Settings' section list, so both menus look and behave alike ----------------

    /** The column a menu's entries go in, padded like Home's menu. */
    static LinearLayout column(Activity a) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 24));
        return col;
    }

    /** The dark panel a menu lies on, scrolling when it's taller than the screen. */
    static ScrollView panel(Activity a, View content) {
        ScrollView v = new ScrollView(a);
        v.setVerticalScrollBarEnabled(false);
        v.setFillViewport(true);
        v.setBackgroundColor(Ui.PANEL);
        v.addView(content);
        return v;
    }

    /** A menu's heading: a picture and a name in the accent (Home: the logo and "Rewind"). */
    static LinearLayout header(Activity a, ImageView icon, String name) {
        LinearLayout h = new LinearLayout(a);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(Ui.dp(a, 7), 0, 0, Ui.dp(a, 18));
        h.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 38), Ui.dp(a, 38)));
        TextView t = Ui.text(a, name, 22, Ui.ACCENT, true);
        t.setPadding(Ui.dp(a, 12), 0, 0, 0);
        h.addView(t);
        return h;
    }

    /**
     * One menu entry: an icon (or none) and a label. Solid accent while focused, a card with an accent label while
     * selected (Settings' open section); the colours follow by themselves, so moving costs no redraw work.
     */
    static LinearLayout entry(Activity a, String icon, String label) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        row.setFocusable(true);
        row.setClickable(true);
        row.setBackground(Ui.menuBg(a));
        ColorStateList colors = Ui.menuColors();
        if (icon != null) {
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(Icons.drawable(a, icon, 24));
            iv.setImageTintList(colors);
            iv.setDuplicateParentStateEnabled(true);
            row.addView(iv, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));
        }
        TextView t = Ui.text(a, label, 17, Ui.TEXT, true);
        t.setMaxLines(2); // long translations ("Sauvegarde et synchronisation") wrap rather than being cut
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(Ui.dp(a, 16), 0, 0, 0);
        t.setTextColor(colors);
        t.setDuplicateParentStateEnabled(true);
        row.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 4);
        row.setLayoutParams(lp);
        return row;
    }

    boolean contains(View v) {
        return Ui.isInside(v, view);
    }

    boolean isOpen() {
        return open;
    }

    /** Runs before the menu opens (to refresh the "Jump to" list). */
    Runnable onOpen;

    static int nextEntry(int i, int count, boolean down) {
        return Math.max(0, Math.min(count - 1, i + (down ? 1 : -1)));
    }

    void move(boolean down) {
        List<View> all = new ArrayList<>();
        view.addFocusables((ArrayList<View>) (List<?>) all, View.FOCUS_FORWARD);
        all.removeIf(v -> !v.isShown());
        int i = all.indexOf(a.getCurrentFocus());
        int to = nextEntry(i, all.size(), down);
        if (!all.isEmpty() && to != i) all.get(to).requestFocus();
    }

    /** Opens the menu and moves focus into it. */
    void focus() {
        if (onOpen != null) onOpen.run();
        setOpen(true);
        View target = current != null && current.isShown() ? current : col.getChildAt(1);
        if (target != null) target.requestFocus();
    }

    /** Called when focus moves: open while it's inside, a slim rail otherwise. */
    void focusChanged(View now) {
        boolean on = now != null && contains(now);
        if (on != open) setOpen(on); // every D-pad step on the page comes through here: nothing to lay out again
    }

    private void setOpen(boolean on) {
        open = on;
        for (TextView t : labels) t.setVisibility(on ? View.VISIBLE : View.GONE);
        jumpTitle.setVisibility(on && jump.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        jump.setVisibility(on ? View.VISIBLE : View.GONE);
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null) {
            lp.width = Ui.dp(a, on ? OPEN_DP : RAIL_DP);
            view.setLayoutParams(lp);
        }
        view.setElevation(on ? Ui.dp(a, 12) : 0);
    }

    /** Lays the menu over `content` at the left edge; content starts cleanly past the slim rail so cards never tuck underneath it. */
    FrameLayout wrap(View content) {
        FrameLayout root = new FrameLayout(a);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        clp.leftMargin = Ui.dp(a, RAIL_DP);
        root.addView(content, clp);
        root.addView(view, new FrameLayout.LayoutParams(Ui.dp(a, RAIL_DP), ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }
}
