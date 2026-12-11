package app.rewind;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The bottom overlay of a video: state, title, progress bar with seek marker, bookmark ticks, times. */
final class SeekBar extends LinearLayout {
    private final TextView state, title, sub, left, right, hint;
    private final HypeGraph graph;
    private final FrameLayout bar;
    private final View fill, seek;
    private final List<View> markViews = new ArrayList<>();
    private List<Long> marks = new ArrayList<>();
    private long lastTotal;

    SeekBar(Context c, Video v, String hintText) {
        super(c);
        setOrientation(VERTICAL);
        setPadding(Ui.dp(c, 48), Ui.dp(c, 48), Ui.dp(c, 48), Ui.dp(c, 28));
        setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xF0000000, 0x00000000}));

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.serviceChip(c, v.service, 11));
        state = Ui.text(c, "", 14, Ui.ACCENT, true);
        state.setPadding(Ui.dp(c, 10), 0, 0, 0);
        top.addView(state);
        addView(top);
        title = Ui.text(c, v.title, 22, Ui.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(0, Ui.dp(c, 4), 0, 0);
        addView(title);
        sub = Ui.text(c, Ui.join(v.channelName, Ui.when(c, v.startedAt), v.category), 15, Ui.MUTED, false);
        sub.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 14));
        addView(sub);

        graph = new HypeGraph(c);
        graph.setVisibility(GONE);
        LayoutParams glp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 22));
        glp.bottomMargin = Ui.dp(c, 4);
        addView(graph, glp);

        bar = new FrameLayout(c);
        bar.setBackground(Ui.rounded(0x55FFFFFF, Ui.dp(c, 3)));
        fill = new View(c);
        fill.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(c, 3)));
        bar.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        seek = new View(c);
        seek.setBackground(Ui.rounded(0xFFFFFFFF, Ui.dp(c, 2)));
        seek.setVisibility(GONE);
        bar.addView(seek, new FrameLayout.LayoutParams(Ui.dp(c, 4), ViewGroup.LayoutParams.MATCH_PARENT));
        addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 6)));

        LinearLayout times = new LinearLayout(c);
        times.setPadding(0, Ui.dp(c, 8), 0, 0);
        left = Ui.text(c, "", 15, Ui.TEXT, true);
        times.addView(left, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        hint = Ui.text(c, hintText, 13, Ui.MUTED, false);
        times.addView(hint);
        right = Ui.text(c, "", 15, Ui.TEXT, true);
        right.setGravity(Gravity.END);
        times.addView(right, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        addView(times);
    }

    /** How busy chat was along the stream, drawn just above the bar (hype moments in orange). */
    void setHype(Hype.Map m, String hintText) {
        graph.map = m;
        graph.setVisibility(m == null ? GONE : VISIBLE);
        graph.invalidate();
        if (hintText != null) hint.setText(I18n.t(hintText));
    }

    void setTitle(String t) {
        title.setText(t);
    }

    /** Saved bookmark timestamps in ms, drawn as gold ticks along the seek bar. */
    void setBookmarks(List<Long> times) {
        marks = times == null ? new ArrayList<>() : new ArrayList<>(times);
        drawMarks(lastTotal);
    }

    private void drawMarks(long total) {
        for (View v : markViews) bar.removeView(v);
        markViews.clear();
        int w = bar.getWidth();
        if (w <= 0 || total <= 0 || marks.isEmpty()) return;
        int tickW = Ui.dp(getContext(), 4);
        for (Long ms : marks) {
            View tick = new View(getContext());
            tick.setBackground(Ui.rounded(0xFFFFD166, Ui.dp(getContext(), 2)));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(tickW, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.leftMargin = Math.max(0, Math.min(w - tickW, Math.round(w * Math.min(1f, ms / (float) total)) - tickW / 2));
            bar.addView(tick, lp);
            markViews.add(tick);
        }
    }

    /** Chat activity as thin columns: faint white, hype moments orange. */
    private static final class HypeGraph extends View {
        Hype.Map map;
        private final android.graphics.Paint paint = new android.graphics.Paint();

        HypeGraph(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(android.graphics.Canvas cv) {
            Hype.Map m = map;
            if (m == null) return;
            int n = m.levels.length, w = getWidth(), h = getHeight();
            float colW = w / (float) n, gap = colW > 4 ? 1 : 0;
            for (int i = 0; i < n; i++) {
                float bh = Math.max(2, h * m.levels[i]);
                paint.setColor(m.peak[i] ? 0xFFFF7A45 : 0x47FFFFFF);
                cv.drawRect(i * colW, h - bh, (i + 1) * colW - gap, h, paint);
            }
        }
    }

    /** pending < 0: no seek in progress. */
    void update(long pos, long pending, long total, String stateText, String rightText) {
        left.setText(Ui.clock(pending >= 0 ? pending : pos));
        right.setText(rightText);
        state.setText(stateText);
        int w = bar.getWidth();
        if (w <= 0 || total <= 0) return;
        if (total != lastTotal || (markViews.isEmpty() && !marks.isEmpty())) {
            lastTotal = total;
            drawMarks(total);
        }
        ViewGroup.LayoutParams lp = fill.getLayoutParams();
        lp.width = (int) (w * Math.min(1f, Math.max(0, pos) / (float) total));
        fill.setLayoutParams(lp);
        if (pending >= 0) {
            seek.setVisibility(VISIBLE);
            seek.setTranslationX(w * Math.min(1f, pending / (float) total) - seek.getWidth() / 2f);
        } else {
            seek.setVisibility(GONE);
        }
    }
}
