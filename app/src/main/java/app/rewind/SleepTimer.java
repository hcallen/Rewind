package app.rewind;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** Stops playback after a while; it carries on across streams until it goes off. */
final class SleepTimer {
    private static final int[] STEPS = {0, 15, 30, 60, 90};
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile long endsAt;
    private static volatile boolean atEnd;
    private static final Runnable fire = () -> {
        endsAt = 0;
        atEnd = false;
        Activity a = App.current();
        if (a instanceof WebPlayer || a instanceof NativePlayer || a instanceof MultiView) {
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
        return min + " min left";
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

    /** Off → 15 → 30 → 60 → 90 minutes → End of video → Off. */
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
