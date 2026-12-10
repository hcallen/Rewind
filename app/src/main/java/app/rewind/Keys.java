package app.rewind;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * API keys: the ones entered in the app (Settings, or from a phone) come first; otherwise the
 * ones built into the app from keys.properties.
 */
final class Keys {
    static final String TWITCH_CLIENT_ID = "TWITCH_CLIENT_ID";
    static final String TWITCH_CLIENT_SECRET = "TWITCH_CLIENT_SECRET";
    static final String[] ALL = {TWITCH_CLIENT_ID, TWITCH_CLIENT_SECRET};

    private Keys() {
    }

    private static SharedPreferences prefs() {
        return Provider.app.getSharedPreferences("keys", Context.MODE_PRIVATE);
    }

    static String get(String name) {
        String v = Provider.app == null ? "" : prefs().getString(name, "");
        return v.isEmpty() ? built(name) : v;
    }

    /** Entered in the app (not built in). */
    static boolean entered(String name) {
        return !prefs().getString(name, "").isEmpty();
    }

    static void set(String name, String value) {
        prefs().edit().putString(name, value == null ? "" : value.trim()).apply();
    }

    static String built(String name) {
        if (TWITCH_CLIENT_ID.equals(name)) return BuildConfig.TWITCH_CLIENT_ID;
        return "";
    }

    static String label(String name) {
        if (TWITCH_CLIENT_SECRET.equals(name)) return "Twitch client secret";
        return "Twitch client ID";
    }
}
