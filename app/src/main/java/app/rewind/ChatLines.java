package app.rewind;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/**
 * A column of chat lines stacked from the bottom: the newest line always gets its full height, and once the
 * column is full the oldest lines go off the top. (A plain bottom-gravity LinearLayout squeezes the newest
 * lines into whatever height is left, which cut the latest message off.)
 */
class ChatLines extends LinearLayout {
    ChatLines(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setClipToPadding(false); // older lines run off the very top, not a margin below it
    }

    /**
     * Drops the oldest lines past {@code shown} visible ones. Filtered lines (bots, emote-only…) are kept but don't
     * count, so hiding them doesn't leave the top of the column empty; {@code all} limits the lot.
     */
    void trim(int shown, int all) {
        int visible = 0, keep = 0;
        for (int i = getChildCount() - 1; i >= 0 && keep < all && visible < shown; i--) {
            keep++;
            if (getChildAt(i).getVisibility() != GONE) visible++;
        }
        while (getChildCount() > keep) removeViewAt(0);
    }

    private android.animation.ValueAnimator slide;

    /** Slides the lines up by {@code by} instead of jumping; the background stays where it is. */
    void slideUp(int by, int most) {
        int from = Math.min(-getScrollY() + by, most);
        if (slide != null) slide.cancel();
        setScrollY(-from);
        slide = android.animation.ValueAnimator.ofInt(-from, 0);
        slide.setDuration(220);
        slide.setInterpolator(new android.view.animation.DecelerateInterpolator());
        slide.addUpdateListener(v -> setScrollY((Integer) v.getAnimatedValue()));
        slide.start();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int inner = Math.max(0, w - getPaddingLeft() - getPaddingRight());
        int lineW = MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY);
        int lineH = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int total = getPaddingTop() + getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) c.getLayoutParams();
            c.measure(lp.width == LayoutParams.WRAP_CONTENT
                    ? MeasureSpec.makeMeasureSpec(Math.max(0, inner - lp.leftMargin - lp.rightMargin), MeasureSpec.AT_MOST)
                    : MeasureSpec.makeMeasureSpec(Math.max(0, inner - lp.leftMargin - lp.rightMargin), MeasureSpec.EXACTLY), lineH);
            total += c.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
        }
        int mode = MeasureSpec.getMode(heightSpec), size = MeasureSpec.getSize(heightSpec);
        int h = mode == MeasureSpec.EXACTLY ? size : mode == MeasureSpec.AT_MOST ? Math.min(total, size) : total;
        setMeasuredDimension(MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? inner + getPaddingLeft() + getPaddingRight() : w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int y = b - t - getPaddingBottom();
        int x = getPaddingLeft();
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) c.getLayoutParams();
            y -= lp.bottomMargin;
            int h = c.getMeasuredHeight();
            c.layout(x + lp.leftMargin, y - h, x + lp.leftMargin + c.getMeasuredWidth(), y);
            y -= h + lp.topMargin;
        }
    }
}
