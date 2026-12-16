package app.rewind;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewTreeObserver;

import java.util.function.Supplier;

/**
 * The big sign in the middle of a paused stream (live or past, every player): a round pause symbol, no words (the
 * owner's choice), sized to the pane, so a pause can't be missed from across the room. It centres on the picture ({@code over}),
 * clear of a chat beside it. While it shows, the views it stands in for (a loading spinner and its words) are hidden
 * by their alpha only, so their own show/hide logic is left alone: a pause pressed while loading shows the sign at once.
 */
final class PausedSign extends View {
    /** Its size against the picture's smaller side, and the smallest and largest it gets (dp). */
    static final float SHARE = 0.26f, MIN_DP = 44, MAX_DP = 180;

    private final Supplier<View> over;
    private final View[] under;
    private final Paint disk = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int seenL, seenT, seenR, seenB;
    /** While shown: redraws when the picture moves or changes size (a chat opening beside it, a layout change). */
    private final ViewTreeObserver.OnGlobalLayoutListener follow = () -> {
        View v = target();
        if (v.getLeft() == seenL && v.getTop() == seenT && v.getRight() == seenR && v.getBottom() == seenB) return;
        seenL = v.getLeft();
        seenT = v.getTop();
        seenR = v.getRight();
        seenB = v.getBottom();
        invalidate();
    };
    private boolean shown, following;

    /** {@code over}: the picture's view, a sibling of this sign (looked up each time: a site player's page can be replaced). */
    PausedSign(Context c, Supplier<View> over, View... under) {
        super(c);
        this.over = over;
        this.under = under;
        disk.setColor(0xB3000000);
        bar.setColor(Ui.TEXT);
        setVisibility(GONE);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Shows or hides it; nothing changes when it already is so. */
    void show(boolean on) {
        if (on == shown) return;
        shown = on;
        setVisibility(on ? VISIBLE : GONE);
        for (View v : under) if (v != null) v.setAlpha(on ? 0f : 1f);
        if (on != following) {
            following = on;
            if (on) getViewTreeObserver().addOnGlobalLayoutListener(follow);
            else getViewTreeObserver().removeOnGlobalLayoutListener(follow);
        }
        if (on) invalidate();
    }

    boolean shown() {
        return shown;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (following) getViewTreeObserver().removeOnGlobalLayoutListener(follow);
        following = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (shown && !following) {
            following = true;
            getViewTreeObserver().addOnGlobalLayoutListener(follow);
        }
    }

    private View target() {
        View v = over.get();
        return v != null && v.getParent() == getParent() && v.getWidth() > 0 ? v : this;
    }

    /** The symbol's width in px for a picture w × h px: a share of its smaller side, kept between MIN_DP and MAX_DP. */
    static float diameter(int w, int h, float density) {
        float d = Math.min(w, h) * SHARE;
        return Math.max(MIN_DP * density, Math.min(MAX_DP * density, d));
    }

    @Override
    protected void onDraw(Canvas c) {
        View t = target();
        float left = t == this ? 0 : t.getLeft() - getLeft(), top = t == this ? 0 : t.getTop() - getTop();
        float w = t.getWidth(), h = t.getHeight();
        float d = diameter((int) w, (int) h, getResources().getDisplayMetrics().density);
        float cx = left + w / 2, cy = top + h / 2;
        c.drawCircle(cx, cy, d / 2, disk);
        float bw = d * 0.11f, bh = d * 0.40f, bg = d * 0.10f, round = bw * 0.3f;
        r.set(cx - bg / 2 - bw, cy - bh / 2, cx - bg / 2, cy + bh / 2);
        c.drawRoundRect(r, round, round, bar);
        r.set(cx + bg / 2, cy - bh / 2, cx + bg / 2 + bw, cy + bh / 2);
        c.drawRoundRect(r, round, round, bar);
    }
}
