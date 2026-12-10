package app.rewind;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;

/** Knows when Rewind is on screen: the phone page and go-live alerts run only then. */
final class App implements Application.ActivityLifecycleCallbacks {
    private static WeakReference<Activity> current = new WeakReference<>(null);
    private static int started;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Runnable stopAll = () -> {
        PhoneLink.stopGlobal();
        Alerts.stop();
    };

    static void register(Application a) {
        a.registerActivityLifecycleCallbacks(new App());
    }

    /** The activity on screen, or null. */
    static Activity current() {
        return current.get();
    }

    @Override
    public void onActivityStarted(Activity a) {
        if (started++ == 0) {
            main.removeCallbacks(stopAll);
            PhoneLink.startGlobal();
            Alerts.start();
        }
    }

    @Override
    public void onActivityStopped(Activity a) {
        if (--started <= 0) {
            started = 0;
            main.postDelayed(stopAll, 20_000);
        }
    }

    @Override
    public void onActivityResumed(Activity a) {
        current = new WeakReference<>(a);
    }

    @Override
    public void onActivityPaused(Activity a) {
        if (current.get() == a) current = new WeakReference<>(null);
    }

    @Override
    public void onActivityCreated(Activity a, Bundle b) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity a, Bundle b) {
    }

    @Override
    public void onActivityDestroyed(Activity a) {
    }
}
