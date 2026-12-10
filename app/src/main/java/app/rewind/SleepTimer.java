package app.rewind;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** Stops playback after a while; it carries on across streams until it goes off. */
final class SleepTimer {
    private static final int[] STEPS = {0, 15, 30, 60, 90};
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long endsAt;
    private static final Runnable fire = () -> {
        endsAt = 0;
        Activity a = App.current();
        if (a instanceof WebPlayer || a instanceof NativePlayer || a instanceof MultiView) {
            a.finish();
            Toast.makeText(Provider.app, "Sleep timer: playback stopped", Toast.LENGTH_LONG).show();
        }
    };

    private SleepTimer() {
    }

    static String label() {
        if (endsAt == 0) return "Off";
        long min = Math.max(1, (endsAt - System.currentTimeMillis() + 59_999) / 60_000);
        return min + " min left";
    }

    /** Off → 15 → 30 → 60 → 90 minutes → off. */
    static void next() {
        int cur = 0;
        if (endsAt != 0) {
            long left = (endsAt - System.currentTimeMillis()) / 60_000;
            for (int i = 1; i < STEPS.length; i++) if (left < STEPS[i]) {
                cur = i;
                break;
            }
            if (cur == 0) cur = STEPS.length - 1;
        }
        int nxt = (cur + 1) % STEPS.length;
        main.removeCallbacks(fire);
        if (STEPS[nxt] == 0) endsAt = 0;
        else {
            endsAt = System.currentTimeMillis() + STEPS[nxt] * 60_000L;
            main.postDelayed(fire, STEPS[nxt] * 60_000L);
        }
    }
}
