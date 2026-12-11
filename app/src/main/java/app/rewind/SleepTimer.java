package app.rewind;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** Stops playback after a while; it carries on across streams until it goes off. */
final class SleepTimer {
    private static final int[] STEPS = {0, 15, 30, 60, 90, 120, 150, 180};
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile long endsAt;
    private static volatile boolean atEnd;
    private static final Runnable fire = () -> {
        endsAt = 0;
        atEnd = false;
        Activity a = App.current();
        if (a instanceof MultiView) {
            a.finish();
            Toast.makeText(Provider.app, I18n.t("Sleep timer: playback stopped"), Toast.LENGTH_LONG).show();
        }
    };

    private SleepTimer() {
    }

    static String label() {
        if (atEnd) return "End of video";
        if (endsAt == 0) return "Off";
        long min = Math.max(1, (endsAt - System.currentTimeMillis() + 59_999) / 60_000);
        if (min < 60) return min + " min left";
        return min % 60 == 0 ? (min / 60) + " h left" : (min / 60) + " h " + (min % 60) + " min left";
    }

    /** Called when a past stream finishes. Returns true if playback was stopped by the timer. */
    static boolean onVideoEnded(Activity a) {
        if (!atEnd) return false;
        atEnd = false;
        main.removeCallbacks(fire);
        endsAt = 0;
        if (a != null && !a.isFinishing()) a.finish();
        Toast.makeText(Provider.app, I18n.t("Sleep timer: stopped at end of video"), Toast.LENGTH_LONG).show();
        return true;
    }

    /** Every choice, for the options sub-menu: Off, the times, End of video. */
    static String[] choices() {
        String[] out = new String[STEPS.length + 1];
        for (int i = 0; i < STEPS.length; i++) {
            int m = STEPS[i];
            out[i] = m == 0 ? "Off" : m < 60 ? m + " min" : m % 60 == 0 ? (m / 60) + " h" : (m / 60) + " h " + (m % 60) + " min";
        }
        out[STEPS.length] = "End of video";
        return out;
    }

    /** The ticked choice: Off or End of video; a running timer has none (its row shows the time left). */
    static int choiceIndex() {
        return atEnd ? STEPS.length : endsAt == 0 ? 0 : -1;
    }

    /** Sets the timer to {@link #choices()}[i], counting from now. */
    static void set(int i) {
        main.removeCallbacks(fire);
        atEnd = i >= STEPS.length;
        endsAt = 0;
        if (atEnd || i <= 0) return;
        endsAt = System.currentTimeMillis() + STEPS[i] * 60_000L;
        main.postDelayed(fire, STEPS[i] * 60_000L);
    }

    /** Off → 15 → 30 min, then every 30 min up to 3 h → End of video → Off. */
    static void next() {
        main.removeCallbacks(fire);
        if (atEnd) {
            atEnd = false;
            endsAt = 0;
            return;
        }
        int cur = 0;
        if (endsAt != 0) {
            long left = (endsAt - System.currentTimeMillis()) / 60_000;
            for (int i = 1; i < STEPS.length; i++) if (left <= STEPS[i]) {
                cur = i;
                break;
            }
            if (cur == 0) cur = STEPS.length - 1;
        }
        int nxt = cur + 1;
        if (nxt >= STEPS.length) {
            endsAt = 0;
            atEnd = true;
            return;
        }
        atEnd = false;
        endsAt = System.currentTimeMillis() + STEPS[nxt] * 60_000L;
        main.postDelayed(fire, STEPS[nxt] * 60_000L);
    }
}
