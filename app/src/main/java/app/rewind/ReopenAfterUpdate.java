package app.rewind;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * Sidestream opens again by itself after it's updated or reinstalled, but only after its own update (About & updates)
 * or when it was the app on screen: an update that comes while another app is in use leaves that app in front.
 */
public final class ReopenAfterUpdate extends BroadcastReceiver {
    private static final String IN_FRONT = "in-front", UPDATING = "updating";
    /** An update Sidestream started and nobody finished within this long (the TV turned off at the installer's question) doesn't count. */
    static final long UPDATE_WAITS_MS = 60 * 60 * 1000L;

    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        File dir = c.getFilesDir();
        boolean own = ownUpdate(dir, System.currentTimeMillis());
        notUpdating(dir);
        if (!own && !onScreenWhenUpdated(dir, diedHow(c, inFrontPid(dir)))) return;
        try {
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Exception ignored) {
            // Android may refuse to open an app from the background; it then opens next time as usual.
        }
    }

    /**
     * Sidestream came on screen (true: the process's id is kept) or left it (false): kept in a file, since an update ends
     * the process. Only on a change.
     */
    static void mark(File dir, boolean inFront) {
        File f = new File(dir, IN_FRONT);
        if (!inFront) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return;
        }
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
            out.write(String.valueOf(android.os.Process.myPid()).getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException | RuntimeException ignored) {
        }
    }

    /** The process that was on screen, or 0 when none was (or it's an older marker without one). */
    static int inFrontPid(File dir) {
        File f = new File(dir, IN_FRONT);
        if (!f.exists()) return -1;
        try {
            return Integer.parseInt(new String(CacheLimit.read(f, 16), StandardCharsets.UTF_8).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Whether Sidestream was on screen when the update came: marked so, and that process wasn't ended by a crash, a freeze
     * or Android meanwhile ({@code died}: Android's reason for its end, -1 when Android has none, as for an update).
     */
    static boolean onScreenWhenUpdated(File dir, int died) {
        // A Java crash or an end worth a report while on screen (a freeze, a native crash, out of memory…)
        return new File(dir, IN_FRONT).exists() && !(died == android.app.ApplicationExitInfo.REASON_CRASH || Crashes.worthReport(died, 100));
    }

    /** How Android says that process ended (ApplicationExitInfo's reason), or -1. Android 11 and later. */
    private static int diedHow(Context c, int pid) {
        if (pid <= 0 || Build.VERSION.SDK_INT < 30) return -1;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            java.util.List<android.app.ApplicationExitInfo> x = am == null ? null : am.getHistoricalProcessExitReasons(null, pid, 1);
            return x == null || x.isEmpty() ? -1 : x.get(0).getReason();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /**
     * The TV's screen that lets Sidestream open by itself again after an update ("Display over other apps": Android 10 and
     * later block an app opening from the background without it), or null where it's allowed already, isn't needed or
     * the TV has no such screen (Fire TV allows it already and only has a stand-in).
     */
    static Intent allowScreen(Context c) {
        boolean allowed = android.provider.Settings.canDrawOverlays(c);
        if (!offerAllow(Build.VERSION.SDK_INT, allowed, null)) return null; // most TVs: nothing to look up
        Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + c.getPackageName()));
        android.content.pm.ResolveInfo r = c.getPackageManager().resolveActivity(i, 0);
        return offerAllow(Build.VERSION.SDK_INT, false, r == null || r.activityInfo == null ? "" : r.activityInfo.name) ? i : null;
    }

    /**
     * Whether to offer that screen: Android 10 or later, not yet allowed, and ({@code handler}: the activity that would
     * open, "" for none, null when not looked up yet) a real screen rather than none or a stand-in.
     */
    static boolean offerAllow(int sdk, boolean allowed, String handler) {
        if (sdk < 29 || allowed) return false;
        return handler == null || !handler.isEmpty() && !handler.contains("Dummy");
    }

    /** Sidestream's own update is on its way (About & updates): reopen after it even though the installer's screen is in front. */
    static void updating(File dir) {
        try {
            //noinspection ResultOfMethodCallIgnored
            new File(dir, UPDATING).createNewFile();
            //noinspection ResultOfMethodCallIgnored
            new File(dir, UPDATING).setLastModified(System.currentTimeMillis());
        } catch (java.io.IOException ignored) {
        }
    }

    static void notUpdating(File dir) {
        //noinspection ResultOfMethodCallIgnored
        new File(dir, UPDATING).delete();
    }

    static boolean ownUpdate(File dir, long now) {
        File f = new File(dir, UPDATING);
        return f.exists() && now - f.lastModified() < UPDATE_WAITS_MS;
    }
}
