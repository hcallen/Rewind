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
    private static final int OPEN_DP = 270;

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
        view = new ScrollView(a);
        view.setVerticalScrollBarEnabled(false);
        view.setFillViewport(true);
        view.setBackgroundColor(0xFF0A0C0D);
        col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 24));
        view.addView(col);

        LinearLayout brand = new LinearLayout(a);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(Ui.dp(a, 7), 0, 0, Ui.dp(a, 18));
        ImageView logo = new ImageView(a);
        logo.setImageResource(R.mipmap.ic_launcher);
        brand.addView(logo, new LinearLayout.LayoutParams(Ui.dp(a, 38), Ui.dp(a, 38)));
        TextView name = Ui.text(a, "Rewind", 22, Ui.ACCENT, true);
        name.setPadding(Ui.dp(a, 12), 0, 0, 0);
        brand.addView(name);
        labels.add(name);
        col.addView(brand);

        jumpTitle = Ui.text(a, "JUMP TO", 12, Ui.MUTED, true);
        jumpTitle.setLetterSpacing(0.12f);
        jumpTitle.setPadding(Ui.dp(a, 14), Ui.dp(a, 18), 0, Ui.dp(a, 4));
        jump = new LinearLayout(a);
        jump.setOrientation(LinearLayout.VERTICAL);
        setOpen(false);
    }

    /** Adds an entry with an icon. The first one added is where focus lands at first. */
    View item(int icon, String label, Runnable run) {
        LinearLayout row = entry(label, run);
        ImageView iv = new ImageView(a);
        iv.setImageResource(icon);
        iv.setImageTintList(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0D0E, Ui.TEXT}));
        iv.setDuplicateParentStateEnabled(true);
        row.addView(iv, 0, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));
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
            LinearLayout row = entry(names.get(i), actions.get(i));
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

    private LinearLayout entry(String label, Runnable run) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        row.setFocusable(true);
        row.setClickable(true);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, Ui.rounded(Ui.ACCENT, Ui.dp(a, 12)));
        s.addState(new int[]{}, Ui.rounded(0x00000000, Ui.dp(a, 12)));
        row.setBackground(s);
        TextView t = Ui.text(a, label, 17, Ui.TEXT, true);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(a, 16), 0, 0, 0);
        t.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0D0E, Ui.TEXT}));
        t.setDuplicateParentStateEnabled(true);
        row.addView(t);
        labels.add(t);
        row.setOnClickListener(v -> {
            current = v;
            run.run();
        });
        row.setOnFocusChangeListener((v, has) -> {
            if (has) current = v;
            // The first entry: back to the very top, so the logo and name show again.
            if (has && col.indexOfChild(v) == 1) view.post(() -> view.smoothScrollTo(0, 0));
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 4);
        row.setLayoutParams(lp);
        return row;
    }

    boolean contains(View v) {
        for (View p = v; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p == view) return true;
        }
        return false;
    }

    boolean isOpen() {
        return open;
    }

    /** Runs before the menu opens (to refresh the "Jump to" list). */
    Runnable onOpen;

    /** ▲▼ inside the menu: the previous or next entry, in order. */
    void move(boolean down) {
        List<View> all = new ArrayList<>();
        view.addFocusables((ArrayList<View>) (List<?>) all, View.FOCUS_FORWARD);
        all.removeIf(v -> !v.isShown());
        int i = all.indexOf(a.getCurrentFocus());
        int to = i < 0 ? 0 : Math.max(0, Math.min(all.size() - 1, i + (down ? 1 : -1)));
        if (!all.isEmpty()) all.get(to).requestFocus();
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
        setOpen(now != null && contains(now));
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
