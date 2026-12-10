package app.rewind;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * API keys: the ones entered in the app (Settings, or from a phone) come first; otherwise the
 * ones built into the app from keys.properties.
 */
final class Keys {
    static final String TWITCH_CLIENT_ID = "TWITCH_CLIENT_ID";
    static final String GOOGLE_CLIENT_ID = "GOOGLE_CLIENT_ID";
    static final String GOOGLE_CLIENT_SECRET = "GOOGLE_CLIENT_SECRET";
    static final String GOOGLE_API_KEY = "GOOGLE_API_KEY";
    static final String[] ALL = {TWITCH_CLIENT_ID, GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GOOGLE_API_KEY};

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
        switch (name) {
            case TWITCH_CLIENT_ID: return BuildConfig.TWITCH_CLIENT_ID;
            case GOOGLE_CLIENT_ID: return BuildConfig.GOOGLE_CLIENT_ID;
            case GOOGLE_CLIENT_SECRET: return BuildConfig.GOOGLE_CLIENT_SECRET;
            case GOOGLE_API_KEY: return BuildConfig.GOOGLE_API_KEY;
            default: return "";
        }
    }

    static String label(String name) {
        switch (name) {
            case TWITCH_CLIENT_ID: return "Twitch client ID";
            case GOOGLE_CLIENT_ID: return "Google OAuth client ID";
            case GOOGLE_CLIENT_SECRET: return "Google OAuth client secret";
            default: return "Google API key";
        }
    }
}
