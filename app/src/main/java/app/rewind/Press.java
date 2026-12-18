package app.rewind;

import android.view.KeyEvent;

/**
 * A key acted on when it's let go, and only for a press that began here: not the press that opened this screen or
 * menu, whose release arrives after it opened.
 */
final class Press {
    private boolean armed;

    /** True on the release of a press whose first down came here; a cancelled press doesn't count. */
    boolean released(KeyEvent e) {
        return released(e.getAction() == KeyEvent.ACTION_DOWN, e.getRepeatCount(), e.isCanceled());
    }

    boolean released(boolean down, int repeat, boolean canceled) {
        if (down) {
            if (repeat == 0) armed = true;
            return false;
        }
        boolean fire = armed && !canceled;
        armed = false;
        return fire;
    }

    /** True once while a press that began here is held down (repeating); its release then does nothing. */
    boolean held(KeyEvent e) {
        return held(e.getAction() == KeyEvent.ACTION_DOWN, e.getRepeatCount());
    }

    boolean held(boolean down, int repeat) {
        if (!down || repeat == 0 || !armed) return false;
        armed = false;
        return true;
    }

    void reset() {
        armed = false;
    }
}
