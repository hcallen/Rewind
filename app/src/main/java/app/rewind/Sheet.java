package app.rewind;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Options panel that slides in on the right over whatever is showing: a title, a hint line,
 * and rows of choices (icon, name, current value). Up/Down move, OK chooses, Left or Back closes.
 * Activities call {@link #key} first in dispatchKeyEvent so the panel gets the remote's keys.
 */
final class Sheet extends FrameLayout {
    static final class Row {
        final String title, value;
        final Runnable action;
        final boolean keepOpen;
        /** What holding OK on the row does (null: the same as a press). */
        Runnable hold;
        /** Set: the row can't work right now; it shows greyed and pressing it says this instead. */
        String off;

        Row(String title, String value, Runnable action, boolean keepOpen) {
            this.title = title;
            this.value = value;
            this.action = action;
            this.keepOpen = keepOpen;
        }

        Row hold(Runnable r) {
            hold = r;
            return this;
        }

        Row off(String why) {
            off = why;
            return this;
        }

        /** A section title between rows: not chosen, skipped by the arrows. */
        boolean heading;

        static Row heading(String title) {
            Row r = new Row(title, null, () -> {
            }, true);
            r.heading = true;
            return r;
        }
    }

    /** Builds the rows; called again after a row that keeps the panel open, so values stay current. */
    interface Rows {
        void fill(List<Row> rows);
    }

    private final Activity a;
    private final Rows source;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final LinearLayout panel;
    private android.widget.EditText search;
    private android.widget.HorizontalScrollView chipBar;
    private LinearLayout chipRow;
    private final List<TextView> chipViews = new ArrayList<>();
    private final List<Integer> chipColors = new ArrayList<>();
    private java.util.function.IntConsumer onChipSelect;
    private int chipSelected;
    private int chipFocus;
    /** The Clear chip's place among the chips (-1: none): last, with a search box and filter chips. */
    private int clearChip = -1;
    private final List<Row> rows = new ArrayList<>();
    private Runnable onClose;
    /** Back (and ◀) runs this instead of only closing: a sub-menu goes back to its menu. */
    private Runnable onBack;
    private final TextView hint;
    private boolean customHint;
    /** Text to read under the rows; ▼ from the last row scrolls it. */
    private ScrollView note;
    private int focus;

    private Sheet(Activity a, String title, Rows source) {
        super(a);
        this.a = a;
        this.source = source;
        setBackgroundColor(0x55000000);
        setClickable(true);

        panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = Ui.rounded(0xF2121619, Ui.dp(a, 12));
        bg.setStroke(Ui.dp(a, 1), 0x445EE37A);
        panel.setBackground(bg);
        panel.setPadding(Ui.dp(a, 20), Ui.dp(a, 22), Ui.dp(a, 20), Ui.dp(a, 20));
        TextView t = Ui.text(a, title, 20, Ui.TEXT, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(t);
        TextView sub = Ui.keys(a, "OK  choose  ·  ◀ or BACK  close", 12, Ui.MUTED, false);
        sub.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 14));
        panel.addView(sub);
        hint = sub;
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LayoutParams lp = new LayoutParams(Ui.dp(a, 370), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        lp.setMargins(Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24), Ui.dp(a, 24));
        addView(panel, lp);
    }

    static Sheet show(Activity a, String title, Rows rows) {
        Sheet open = current(a);
        View from = open != null ? open.from : a.getCurrentFocus(); // a menu opened from a menu goes back to the same place
        close(a);
        Sheet s = new Sheet(a, title, rows);
        s.from = from;
        ViewGroup content = a.findViewById(android.R.id.content);
        content.addView(s, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        s.refill(0, false, true);
        // Defer empty auto-dismiss so chained .search() / .chips() attach first.
        s.post(() -> {
            if (s.getParent() != null && s.rows.isEmpty() && s.search == null && s.chipViews.isEmpty()) s.dismiss();
        });
        return s;
    }

    /** A box in the middle with a QR code to scan; OK or Back closes it and runs {@code back} (the menu it came from). */
    static void qr(Activity a, String title, String what, String url, Runnable back) {
        Sheet open = current(a);
        View from = open != null ? open.from : a.getCurrentFocus();
        close(a);
        Sheet s = new Sheet(a, title, rows -> {
        });
        s.from = from;
        s.popup = true;
        s.onBack = back;
        s.panel.removeView(s.scroll);
        s.panel.setGravity(Gravity.CENTER_HORIZONTAL);
        s.hint.setText(I18n.t("Point your phone's camera at the code"));
        TextView name = Ui.rawText(a, what, 15, Ui.ACCENT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        s.panel.addView(name, 1);
        android.widget.ImageView code = new android.widget.ImageView(a);
        code.setImageBitmap(PhoneLink.qr(url, Ui.dp(a, 240)));
        s.panel.addView(code, new LinearLayout.LayoutParams(Ui.dp(a, 240), Ui.dp(a, 240)));
        TextView keys = Ui.keys(a, "OK or BACK  back to options", 12, Ui.MUTED, false);
        keys.setPadding(0, Ui.dp(a, 14), 0, 0);
        s.panel.addView(keys);
        s.panel.setLayoutParams(new LayoutParams(Ui.dp(a, 340), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        s.setOnClickListener(v -> s.back());
        ViewGroup content = a.findViewById(android.R.id.content);
        content.addView(s, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Only something to look at: OK and Back both go back. */
    private boolean popup;

    Sheet onClose(Runnable r) {
        onClose = r;
        return this;
    }

    Sheet onBack(Runnable r) {
        onBack = r;
        if (!customHint) hint.setText(KeyHints.of("OK  choose  ·  ◀ or BACK  back"));
        return this;
    }

    /** Replaces the hint line under the title. */
    Sheet hint(String text) {
        customHint = true;
        hint.setText(KeyHints.of(text));
        return this;
    }

    /** A wider panel with text to read under the rows: ▼ on the last row scrolls it, ▲ scrolls back. */
    Sheet note(String heading, CharSequence body) {
        ViewGroup.LayoutParams pp = panel.getLayoutParams();
        pp.width = Ui.dp(a, 480);
        panel.setLayoutParams(pp);
        GradientDrawable bg = Ui.rounded(0xFF121619, Ui.dp(a, 12)); // solid: nothing shows through the text
        bg.setStroke(Ui.dp(a, 1), 0x445EE37A);
        panel.setBackground(bg);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView h = Ui.text(a, heading, 16, Ui.ACCENT, true);
        h.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), 0, Ui.dp(a, 8));
        panel.addView(h);
        TextView t = Ui.rawText(a, "", 15, Ui.TEXT, false);
        t.setText(body);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 4), Ui.dp(a, 4));
        note = new ScrollView(a);
        note.setFocusable(false);
        note.setVerticalScrollBarEnabled(false);
        note.setVerticalFadingEdgeEnabled(true);
        note.setFadingEdgeLength(Ui.dp(a, 28));
        note.addView(t);
        panel.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        note.post(() -> {
            if (note.canScrollVertically(1)) h.setText(I18n.t(heading + " ▾")); // there's more below
        });
        return this;
    }

    /** ▲ ▼ on the last row move through the note first; false when there's nothing more that way. */
    private boolean scrollNote(int dir) {
        if (note == null || focus < rows.size() - 1 || !note.canScrollVertically(dir)) return false;
        note.smoothScrollBy(0, dir * note.getHeight() / 2);
        return true;
    }

    /** Puts the focus on the first row whose title starts with this. */
    Sheet focusRow(String titleStart) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).title.startsWith(titleStart)) {
                setFocus(i);
                break;
            }
        }
        return this;
    }

    /** Back: to the menu this came from, if any, else closed. */
    private void back() {
        dismiss();
        if (onBack != null) onBack.run();
    }

    /** Adds a search box above the rows; onChange gets the text as it is typed. */
    Sheet search(String hint, java.util.function.Consumer<String> onChange) {
        search = new android.widget.EditText(a);
        search.setHint(I18n.t(hint));
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(Ui.fieldBg(a, 0xFF1B2023, 3));
        search.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int b, int c, int d) {}
            @Override public void onTextChanged(CharSequence x, int b, int c, int d) {}
            @Override public void afterTextChanged(android.text.Editable e) {
                onChange.accept(e.toString().trim());
                clearShown();
            }
        });
        search.setOnEditorActionListener((v, id, e) -> {
            if (!rows.isEmpty()) setFocus(0);
            return false;
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 10);
        panel.addView(search, 2, lp);
        return this;
    }

    /** Adds selectable filter chips (e.g. service filter) under the search box. */
    Sheet chips(List<String> labels, int[] colors, int selected, java.util.function.IntConsumer onSelect) {
        onChipSelect = onSelect;
        chipSelected = Math.max(0, Math.min(selected, labels.size() - 1));
        chipFocus = chipSelected;
        chipViews.clear();
        chipColors.clear();
        chipBar = new android.widget.HorizontalScrollView(a);
        chipBar.setHorizontalScrollBarEnabled(false);
        chipBar.setFocusable(false);
        chipRow = new LinearLayout(a);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.size(); i++) {
            final int idx = i;
            int col = colors != null && i < colors.length ? colors[i] : Ui.ACCENT;
            chipColors.add(col);
            TextView tv = Ui.text(a, labels.get(i), 12, Ui.TEXT, true);
            tv.setSingleLine(true);
            tv.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
            tv.setFocusable(true);
            tv.setOnClickListener(v -> selectChip(idx));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = Ui.dp(a, 6);
            chipRow.addView(tv, clp);
            chipViews.add(tv);
        }
        clearChip = -1;
        if (search != null) { // Clear: the search term and the filter, at once
            TextView tv = Ui.rawText(a, "✕  " + I18n.t("Clear"), 12, Ui.TEXT, true);
            tv.setSingleLine(true);
            tv.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
            tv.setFocusable(true);
            clearChip = chipViews.size();
            tv.setOnClickListener(v -> selectChip(clearChip));
            chipColors.add(0xFF28323B);
            chipRow.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            chipViews.add(tv);
        }
        chipBar.addView(chipRow);
        clearShown();
        styleChips();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 10);
        int pos = search != null ? 3 : 2;
        panel.addView(chipBar, pos, lp);
        return this;
    }

    private void selectChip(int idx) {
        if (idx < 0 || idx >= chipViews.size()) return;
        if (idx == clearChip) {
            clear();
            return;
        }
        chipSelected = idx;
        chipFocus = idx;
        styleChips();
        if (onChipSelect != null) onChipSelect.accept(idx);
        clearShown();
        if (getParent() != null) refresh();
    }

    /** Clear shows only while there's a search term or a filter other than the first. */
    private void clearShown() {
        if (clearChip < 0) return;
        chipViews.get(clearChip).setVisibility(clearable(chipSelected, search == null ? "" : search.getText()) ? VISIBLE : GONE);
    }

    static boolean clearable(int chip, CharSequence text) {
        return chip != 0 || text.toString().trim().length() > 0;
    }

    /** Empties the search box and goes back to the first filter (all), then waits in the box for a new search. */
    private void clear() {
        if (search != null) search.setText("");
        if (chipSelected != 0) {
            chipSelected = 0;
            styleChips();
            if (onChipSelect != null) onChipSelect.accept(0);
        }
        chipFocus = 0;
        clearShown();
        if (getParent() != null) refresh();
        if (search != null) search.requestFocus();
    }

    /** The chip after this one that is shown (-1: none). */
    private int nextChip(int idx) {
        for (int i = idx + 1; i < chipViews.size(); i++) if (chipViews.get(i).getVisibility() == VISIBLE) return i;
        return -1;
    }

    private void focusChip(int idx) {
        if (idx < 0 || idx >= chipViews.size()) return;
        chipFocus = idx;
        View v = chipViews.get(idx);
        v.requestFocus();
        if (chipBar != null) chipBar.post(() -> chipBar.smoothScrollTo(Math.max(0, v.getLeft() - Ui.dp(a, 16)), 0));
    }

    private boolean hasChipFocus() {
        for (View v : chipViews) if (v.hasFocus()) return true;
        return false;
    }

    private void styleChips() {
        for (int i = 0; i < chipViews.size(); i++) {
            TextView tv = chipViews.get(i);
            boolean sel = i == chipSelected && i != clearChip;
            int col = chipColors.get(i);
            StateListDrawable bg = new StateListDrawable();
            GradientDrawable on = Ui.rounded(sel ? col : 0xFF28323B, Ui.dp(a, 14));
            on.setStroke(Ui.dp(a, 2), sel ? 0xFFFFFFFF : Ui.ACCENT);
            bg.addState(new int[]{android.R.attr.state_focused}, on);
            GradientDrawable off = Ui.rounded(sel ? col : 0xFF1B2023, Ui.dp(a, 14));
            if (sel) off.setStroke(Ui.dp(a, 1), 0x55FFFFFF);
            bg.addState(new int[]{}, off);
            tv.setBackground(bg);
            tv.setTextColor(sel && (col == Ui.ACCENT || col == 0xFF53FC18 || col == 0xFF85C742) ? 0xFF0A0D0F : 0xFFFFFFFF);
        }
    }

    android.widget.EditText searchBox() {
        return search;
    }

    void focusSearch() {
        post(() -> {
            if (search != null && getParent() != null) search.requestFocus();
        });
    }

    /** Rebuilds the rows (new data arrived), keeping the place. */
    void refresh() {
        if (getParent() == null) return;
        boolean inSearch = search != null && search.hasFocus();
        boolean inChips = hasChipFocus();
        refill(focus, false, !(inSearch || inChips));
        if (inSearch) search.requestFocus();
        else if (inChips && chipFocus < chipViews.size()) focusChip(chipFocus);
    }

    static Sheet current(Activity a) {
        ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null) return null;
        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            if (content.getChildAt(i) instanceof Sheet) return (Sheet) content.getChildAt(i);
        }
        return null;
    }

    static boolean isOpen(Activity a) {
        return current(a) != null;
    }

    static void close(Activity a) {
        Sheet s = current(a);
        if (s != null) s.dismiss();
    }

    /** What had focus when the menu opened: focus goes back there when it closes (if it's still on screen). */
    private View from;

    void dismiss() {
        if (getParent() == null) return;
        boolean hadFocus = hasFocus();
        ((ViewGroup) getParent()).removeView(this);
        if (hadFocus && from != null && from.isAttachedToWindow() && from.isShown()) from.requestFocus();
        if (onClose != null) onClose.run();
    }

    private void refill(int focusIndex) {
        refill(focusIndex, true, true);
    }

    private void refill(int focusIndex, boolean allowDismiss, boolean moveFocus) {
        rows.clear();
        source.fill(rows);
        list.removeAllViews();
        for (Row r : rows) list.addView(rowView(r), rowParams());
        if (rows.isEmpty()) {
            if (allowDismiss && search == null && chipViews.isEmpty()) dismiss();
            else if (moveFocus && !chipViews.isEmpty()) focusChip(chipSelected);
            else if (moveFocus && search != null) search.requestFocus();
            return;
        }
        int idx = Math.max(0, Math.min(focusIndex, rows.size() - 1));
        if (moveFocus) setFocus(idx);
        else focus = idx;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 6);
        return lp;
    }

    private View rowView(Row r) {
        if (r.heading) {
            TextView h = Ui.text(a, r.title.toUpperCase(java.util.Locale.getDefault()), 12, Ui.MUTED, true);
            h.setLetterSpacing(0.08f);
            h.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), 0, Ui.dp(a, 2));
            h.setFocusable(false);
            return h;
        }
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 11), Ui.dp(a, 14), Ui.dp(a, 11));
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable on = Ui.rounded(0x405EE37A, Ui.dp(a, 10));
        on.setStroke(Ui.dp(a, 3), Ui.ACCENT);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, Ui.rounded(0xFF1B2023, Ui.dp(a, 10)));
        row.setBackground(bg);
        row.setFocusable(true);
        TextView t = Ui.rawText(a, "", 15, Ui.TEXT, true);
        t.setText(iconSlot(colorIcon(I18n.t(r.title))));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t);
        if (r.value != null && !r.value.isEmpty()) {
            TextView v = Ui.text(a, r.value, 12, Ui.ACCENT, true);
            v.setMaxLines(2);
            v.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(v);
        }
        if (r.off != null) for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).setAlpha(0.4f);
        row.setOnClickListener(v -> choose(rows.indexOf(r)));
        if (r.hold != null) row.setOnLongClickListener(v -> {
            hold(rows.indexOf(r));
            return true;
        });
        return row;
    }

    private void setFocus(int i) {
        if (i >= 0 && i < rows.size() && rows.get(i).heading) {
            int j = i;
            while (j < rows.size() && rows.get(j).heading) j++;
            if (j >= rows.size()) {
                j = i;
                while (j >= 0 && rows.get(j).heading) j--;
            }
            if (j < 0) return;
            i = j;
        }
        focus = i;
        View v = list.getChildAt(i);
        if (v != null) v.requestFocus();
        // The section title above the first row of a section scrolls into view with it.
        if (i > 0 && rows.get(i - 1).heading) {
            View h = list.getChildAt(i - 1);
            if (h != null) scroll.post(() -> {
                if (h.getTop() < scroll.getScrollY()) scroll.smoothScrollTo(0, h.getTop());
            });
        }
    }

    /** Up (-1) or down (+1) to the next row that can be chosen. */
    private void step(int dir) {
        int j = focus + dir;
        while (j >= 0 && j < rows.size() && rows.get(j).heading) j += dir;
        if (j >= 0 && j < rows.size()) setFocus(j);
        else if (dir < 0) scroll.smoothScrollTo(0, 0);
    }

    private void choose(int i) {
        if (i < 0 || i >= rows.size() || rows.get(i).heading) return;
        Row r = rows.get(i);
        if (r.off != null) {
            Ui.notice(a, I18n.t(r.off));
            return;
        }
        if (r.keepOpen) {
            r.action.run();
            if (getParent() != null) refill(i);
        } else {
            dismiss();
            r.action.run();
        }
    }

    private void hold(int i) {
        if (i < 0 || i >= rows.size() || rows.get(i).hold == null) return;
        dismiss();
        rows.get(i).hold.run();
    }

    /** Call first from Activity.dispatchKeyEvent; true when the panel used the key. */
    static boolean key(Activity a, KeyEvent e) {
        Sheet s = current(a);
        if (s == null) return false;
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (s.popup) {
            if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (down && e.getRepeatCount() == 0) s.back();
            } else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
                // On release, so the menu it goes back to doesn't get this press too.
                if (!down && s.armed) s.back();
                else if (down && e.getRepeatCount() == 0) s.armed = true;
            } else if (k == KeyEvent.KEYCODE_MENU && down && e.getRepeatCount() == 0) s.dismiss();
            return true;
        }
        if (s.search != null && s.search.hasFocus()) {
            // Typing in the search box: Down goes to chips or results; Back closes; the rest is the box's.
            if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (down) {
                    if (!s.chipViews.isEmpty()) s.focusChip(s.chipSelected);
                    else if (!s.rows.isEmpty()) s.setFocus(0);
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_BACK) {
                if (down && e.getRepeatCount() == 0) s.back();
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            a.getWindow().superDispatchKeyEvent(e); // OK opens the keyboard, typing goes in the box
            return true;
        }
        if (s.hasChipFocus()) {
            switch (k) {
                case KeyEvent.KEYCODE_BACK:
                    if (down && e.getRepeatCount() == 0) s.back();
                    return true;
                case KeyEvent.KEYCODE_MENU:
                    if (down && e.getRepeatCount() == 0) s.dismiss();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (down) {
                        if (s.chipFocus > 0) s.focusChip(s.chipFocus - 1);
                        else if (e.getRepeatCount() == 0) s.back();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (down && s.nextChip(s.chipFocus) >= 0) s.focusChip(s.nextChip(s.chipFocus));
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (down && s.search != null) s.search.requestFocus();
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down && !s.rows.isEmpty()) s.setFocus(0);
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    if (!down && e.getRepeatCount() == 0 && !e.isCanceled() && s.armed) {
                        s.armed = false;
                        s.selectChip(s.chipFocus);
                    }
                    if (down && e.getRepeatCount() == 0) s.armed = true;
                    return true;
                default:
                    return true;
            }
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP && s.focus == 0 && (!s.chipViews.isEmpty() || s.search != null)) {
            if (down) {
                if (!s.chipViews.isEmpty()) s.focusChip(s.chipSelected);
                else s.search.requestFocus();
            }
            return true;
        }
        switch (k) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down && e.getRepeatCount() == 0) s.back();
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && e.getRepeatCount() == 0) s.dismiss();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down && !s.scrollNote(-1)) s.step(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down && !s.scrollNote(1)) s.step(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                // Act on release, so the press that opened the panel (a long press) doesn't also choose.
                // Held down (on a row that has a hold action): that instead, once, without waiting for the release.
                if (down && e.getRepeatCount() > 0 && s.armed && s.focus < s.rows.size() && s.rows.get(s.focus).hold != null) {
                    s.armed = false;
                    s.hold(s.focus);
                    return true;
                }
                if (!down && e.getRepeatCount() == 0 && !e.isCanceled() && s.armed) {
                    s.armed = false;
                    s.choose(s.focus);
                }
                if (down && e.getRepeatCount() == 0) s.armed = true;
                return true;
            default:
                return true; // nothing underneath reacts while the panel is open
        }
    }

    private boolean armed;

    /** Row icons that would draw as flat text glyphs (narrower, so their row's words sat further left): asked as emoji. */
    private static final String FLAT_ICONS = "⚙↔⏮⏭✏⚠";

    /** The row title with its icon drawn as a colour emoji like every other row's, so all the words line up. */
    static String colorIcon(String title) {
        if (title == null || title.length() < 2 || FLAT_ICONS.indexOf(title.charAt(0)) < 0 || title.charAt(1) == '\uFE0F') return title;
        return title.charAt(0) + "\uFE0F" + title.substring(1);
    }

    /** Where a row title's leading icon ends (at its two-space gap), or -1 when the title has none. */
    static int iconEnd(String title) {
        if (title == null) return -1;
        int cut = title.indexOf("  ");
        if (cut <= 0 || cut > 12) return -1;
        for (int i = 0; i < cut; i++) if (Character.isLetterOrDigit(title.charAt(i))) return -1;
        return cut;
    }

    /** How wide the gap after an icon is drawn so the words start one slot (1.3 em) past the row's edge. */
    static float gapWidth(float textSize, float iconWidth, float gapWidth) {
        return Math.max(0f, textSize * 1.3f - iconWidth) + gapWidth;
    }

    /** The title with its icon in a fixed-width slot, so every row's words line up whatever the icon's width. */
    static CharSequence iconSlot(String title) {
        int cut = iconEnd(title);
        if (cut < 0) return title;
        android.text.SpannableString s = new android.text.SpannableString(title);
        s.setSpan(new android.text.style.ReplacementSpan() {
            @Override public int getSize(android.graphics.Paint p, CharSequence text, int start, int end, android.graphics.Paint.FontMetricsInt fm) {
                if (fm != null) p.getFontMetricsInt(fm);
                return Math.round(gapWidth(p.getTextSize(), p.measureText(text, 0, cut), p.measureText(text, start, end)));
            }
            @Override public void draw(android.graphics.Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, android.graphics.Paint p) { }
        }, cut, cut + 2, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }
}
