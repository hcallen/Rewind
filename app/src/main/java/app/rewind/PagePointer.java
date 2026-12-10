package app.rewind;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;

/** A mouse pointer for using a web page with the remote: arrows move it, OK clicks. */
final class PagePointer extends View {
    float x = -1, y = -1;
    private final WebView web;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float r;

    PagePointer(Context c, WebView web) {
        super(c);
        this.web = web;
        r = Ui.dp(c, 11);
        fill.setColor(0xDDFFFFFF);
        edge.setColor(0xFF000000);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Ui.dp(c, 2));
    }

    void centre() {
        if (x < 0) moveTo(getWidth() > 0 ? getWidth() / 2f : web.getWidth() / 2f, getHeight() > 0 ? getHeight() / 2f : web.getHeight() / 2f);
    }

    void moveTo(float nx, float ny) {
        x = nx;
        y = ny;
        invalidate();
    }

    /** Handles arrows and OK; returns false for every other key. */
    boolean handleKey(KeyEvent e) {
        int k = e.getKeyCode();
        boolean arrow = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
        if (!arrow && !ok) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (x < 0) centre();
        if (ok) {
            if (e.getRepeatCount() == 0) click();
            return true;
        }
        float step = Ui.dp(getContext(), 10 + Math.min(e.getRepeatCount(), 15) * 3);
        float nx = x, ny = y;
        if (k == KeyEvent.KEYCODE_DPAD_LEFT) nx -= step;
        if (k == KeyEvent.KEYCODE_DPAD_RIGHT) nx += step;
        if (k == KeyEvent.KEYCODE_DPAD_UP) ny -= step;
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) ny += step;
        int margin = Ui.dp(getContext(), 4);
        int w = web.getWidth(), h = web.getHeight();
        if (ny < margin) scroll(-Math.round(step * 2));
        if (ny > h - margin) scroll(Math.round(step * 2));
        moveTo(Math.max(margin, Math.min(w - margin, nx)), Math.max(margin, Math.min(h - margin, ny)));
        return true;
    }

    /** Scrolls the page, or the scrollable box under the pointer. */
    private void scroll(int dy) {
        float d = getResources().getDisplayMetrics().density;
        web.evaluateJavascript("(function(x,y,dy){var e=document.elementFromPoint(x,y);"
                + "while(e&&e!==document.body){var s=getComputedStyle(e).overflowY;if((s==='auto'||s==='scroll')&&e.scrollHeight>e.clientHeight){e.scrollBy(0,dy);return;}e=e.parentElement;}"
                + "window.scrollBy(0,dy);})(" + (x / d) + "," + (y / d) + "," + Math.round(dy / d) + ")", null);
    }

    private void click() {
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(down);
        down.recycle();
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(up);
        up.recycle();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (x < 0) return;
        canvas.drawCircle(x, y, r, fill);
        canvas.drawCircle(x, y, r, edge);
        canvas.drawCircle(x, y, r / 4f, edge);
    }
}
