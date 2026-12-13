package app.rewind;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The look Stream health and Chat stats share: a title with a note, then rows with the labels in a muted column
 * as wide as the widest label and the values beside them. Fill it with {@link #begin}, the items, then {@link #end};
 * views are only rebuilt when the rows themselves change, otherwise only their texts are updated.
 */
final class InfoPanel {
    interface Pictures {
        void load(ImageView iv, String url);
    }

    static final int MUTED = 0xFF9AA6B2;
    private static final int TITLE = 0, SECTION = 1, LINE = 2, ROW = 3;

    final LinearLayout box;
    private final Pictures pictures;
    /** {type, text, value, picture url, note colour} */
    private List<String[]> items = new ArrayList<>(), shownItems = new ArrayList<>();
    private float builtSp;

    InfoPanel(LinearLayout box, Pictures pictures) {
        this.box = box;
        this.pictures = pictures;
    }

    void begin() {
        items = new ArrayList<>();
    }

    /** What was added since {@link #begin}: {type, text, value, picture url, note colour} (for saving it). */
    List<String[]> items() {
        return items;
    }

    static boolean isRow(String[] it) {
        return Integer.parseInt(it[0]) == ROW;
    }

    static boolean isSection(String[] it) {
        return Integer.parseInt(it[0]) == SECTION;
    }

    static boolean isTitle(String[] it) {
        return Integer.parseInt(it[0]) == TITLE;
    }

    /** The title, with a note after it (in {@code noteColor}, or muted when 0). */
    void title(String text, String note, int noteColor) {
        items.add(new String[]{String.valueOf(TITLE), text, note == null ? "" : note, "", String.valueOf(noteColor)});
    }

    void section(String text, String note) {
        items.add(new String[]{String.valueOf(SECTION), text, note == null ? "" : note, "", "0"});
    }

    void line(String text) {
        items.add(new String[]{String.valueOf(LINE), text, "", "", "0"});
    }

    /** A row: {@code label} is translated; an empty value leaves the row out. */
    void row(String label, String value, String picture) {
        if (value != null && !value.isEmpty())
            items.add(new String[]{String.valueOf(ROW), I18n.t(label), value, picture == null ? "" : picture, "0"});
    }

    void row(String label, String value) {
        row(label, value, "");
    }

    /** Shows what was added since {@link #begin}; {@code small}: a multi-view pane. */
    void end(boolean small) {
        end(small, false);
    }

    void end(boolean small, boolean compact) {
        float sp = compact ? (small ? 9.5f : 11) : (small ? 10 : 12);
        if (same(items, shownItems) && builtSp == sp) return;
        boolean layoutSame = items.size() == shownItems.size();
        for (int i = 0; layoutSame && i < items.size(); i++) {
            String[] a = items.get(i), b = shownItems.get(i);
            layoutSame = a[0].equals(b[0]) && a[1].equals(b[1]) && a[3].isEmpty() == b[3].isEmpty();
        }
        shownItems = items;
        if (!layoutSame || sp != builtSp) build(sp, small, compact); // new rows, or the pane changed size
        builtSp = sp;
        for (int i = 0; i < items.size(); i++) fill(box.getChildAt(i), items.get(i));
    }

    /** Draws it again from scratch next time (the pane changed size). */
    void restyle() {
        builtSp = 0;
    }

    private static boolean same(List<String[]> x, List<String[]> y) {
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) if (!Arrays.equals(x.get(i), y.get(i))) return false;
        return true;
    }

    private void build(float sp, boolean small, boolean compact) {
        box.removeAllViews();
        Context c = box.getContext();
        Paint paint = new Paint();
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, c.getResources().getDisplayMetrics()));
        float labelW = 0;
        for (String[] it : items) if (Integer.parseInt(it[0]) == ROW) labelW = Math.max(labelW, paint.measureText(it[1]));
        int labelPx = Math.round(labelW) + Ui.dp(c, 14);
        int width = Ui.dp(c, compact ? (small ? 240 : 312) : (small ? 300 : 560));
        if (compact) labelPx = Math.min(labelPx, width * 2 / 5);
        int maxValue = width - labelPx;
        int gap = Ui.dp(c, compact ? 1 : 2);
        for (String[] it : items) {
            int type = Integer.parseInt(it[0]);
            if (type != ROW) {
                TextView t = Ui.text(c, "", sp, Ui.TEXT, false);
                t.setMaxWidth(width);
                if (compact) t.setIncludeFontPadding(false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.topMargin = type == SECTION ? Ui.dp(c, 10) : type == LINE ? gap : 0;
                lp.bottomMargin = type == TITLE ? Ui.dp(c, 4) : 0;
                box.addView(t, lp);
                continue;
            }
            LinearLayout r = new LinearLayout(c);
            r.setOrientation(LinearLayout.HORIZONTAL);
            TextView label = Ui.text(c, "", sp, MUTED, false);
            if (compact) label.setIncludeFontPadding(false);
            r.addView(label, new LinearLayout.LayoutParams(labelPx, -2));
            int available = maxValue;
            if (!it[3].isEmpty()) {
                ImageView pic = new ImageView(c);
                pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int h = Math.round(paint.getFontSpacing() * 1.25f);
                pic.setAdjustViewBounds(true); // a wide emote keeps its shape
                pic.setMaxWidth(h * 3);
                pic.setMaxHeight(h);
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, h);
                plp.rightMargin = Ui.dp(c, 6);
                plp.gravity = Gravity.CENTER_VERTICAL;
                r.addView(pic, plp);
                if (compact) available -= h * 3 + plp.rightMargin;
            }
            TextView value = Ui.text(c, "", sp, Ui.TEXT, false);
            value.setMaxWidth(Math.max(1, available));
            if (compact) value.setIncludeFontPadding(false);
            r.addView(value, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = gap;
            box.addView(r, lp);
        }
    }

    private void fill(View v, String[] it) {
        int type = Integer.parseInt(it[0]);
        if (type != ROW) {
            SpannableString s = new SpannableString(it[1] + (it[2].isEmpty() ? "" : "   " + it[2]));
            int n = it[1].length();
            if (type == TITLE) s.setSpan(new ForegroundColorSpan(Ui.ACCENT), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (type == TITLE || type == SECTION) s.setSpan(new StyleSpan(Typeface.BOLD), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (type == LINE) s.setSpan(new ForegroundColorSpan(MUTED), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!it[2].isEmpty()) {
                int color = Integer.parseInt(it[4]);
                s.setSpan(new ForegroundColorSpan(color != 0 ? color : MUTED), n, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            ((TextView) v).setText(s);
            return;
        }
        LinearLayout r = (LinearLayout) v;
        ((TextView) r.getChildAt(0)).setText(it[1]);
        ((TextView) r.getChildAt(r.getChildCount() - 1)).setText(it[2]);
        if (r.getChildCount() == 3 && pictures != null) pictures.load((ImageView) r.getChildAt(1), it[3]);
    }
}
