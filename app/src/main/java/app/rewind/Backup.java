package app.rewind;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Rewind's follows, places in streams, settings and saved multi-views as one JSON file. */
final class Backup {
    /** Never in a backup: sign-ins and cookies stay on the TV they were made on. */
    private static final String[] FILES = {"settings", "follows", "progress", "stats"};

    private Backup() {
    }

    static JSONObject export(boolean withKeys) throws Exception {
        JSONObject o = new JSONObject();
        o.put("app", "Rewind");
        o.put("version", BuildConfig.VERSION_NAME);
        o.put("savedAt", System.currentTimeMillis());
        for (String f : FILES) o.put(f, dump(prefs(f)));
        if (withKeys) {
            // Only keys that are actually set: an empty one would wipe the other TV's key.
            JSONObject k = dump(prefs("keys")), set = new JSONObject();
            for (Iterator<String> it = k.keys(); it.hasNext(); ) {
                String name = it.next();
                if (!k.getJSONObject(name).optString("v").trim().isEmpty()) set.put(name, k.getJSONObject(name));
            }
            if (set.length() > 0) o.put("keys", set);
        }
        return o;
    }

    /** Replaces what's on this TV with the backup; returns how many values were restored. */
    static int restore(JSONObject o) throws Exception {
        if (!"Rewind".equals(o.optString("app"))) throw new Exception("not a Rewind backup");
        int n = 0;
        // Everything is read first; nothing is saved unless the whole file is good (no half-restored TV).
        java.util.List<SharedPreferences.Editor> ready = new java.util.ArrayList<>();
        for (String f : new String[]{"settings", "follows", "progress", "stats", "keys"}) {
            JSONObject d = o.optJSONObject(f);
            if (d == null) continue;
            SharedPreferences.Editor e = prefs(f).edit();
            if (!f.equals("keys")) e.clear();
            for (Iterator<String> it = d.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject v = d.getJSONObject(k);
                // Never replace a key on this TV with an empty one (older backups saved blanks).
                if (f.equals("keys") && v.optString("v").trim().isEmpty()) continue;
                switch (v.getString("t")) {
                    case "b": e.putBoolean(k, v.getBoolean("v")); break;
                    case "i": e.putInt(k, v.getInt("v")); break;
                    case "l": e.putLong(k, v.getLong("v")); break;
                    case "f": e.putFloat(k, (float) v.getDouble("v")); break;
                    case "set": {
                        JSONArray a = v.getJSONArray("v");
                        java.util.HashSet<String> s = new java.util.HashSet<>();
                        for (int i = 0; i < a.length(); i++) s.add(a.getString(i));
                        e.putStringSet(k, s);
                        break;
                    }
                    default: e.putString(k, v.getString("v"));
                }
                n++;
            }
            ready.add(e);
        }
        synchronized (Store.WRITE_LOCK) {
            synchronized (Stats.class) {
                Stats.clearPending();
                for (SharedPreferences.Editor e : ready) e.commit();
            }
            I18n.set(Provider.app, prefs("settings").getString("language", "auto"));
            Store.invalidateCaches();
            ImageLoader.configure(new Store(Provider.app).lowMemory());
            MultiView.clearCache();
        }
        return n;
    }

    private static SharedPreferences prefs(String name) {
        return Provider.app.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    private static JSONObject dump(SharedPreferences p) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (e.getKey().equals("net:last") || e.getKey().equals("net:boot")) continue; // this TV's traffic counter
            Object v = e.getValue();
            JSONObject x = new JSONObject();
            if (v instanceof Boolean) x.put("t", "b");
            else if (v instanceof Integer) x.put("t", "i");
            else if (v instanceof Long) x.put("t", "l");
            else if (v instanceof Float) x.put("t", "f");
            else if (v instanceof Set) {
                x.put("t", "set");
                x.put("v", new JSONArray((Set<?>) v));
                o.put(e.getKey(), x);
                continue;
            } else x.put("t", "s");
            x.put("v", v);
            o.put(e.getKey(), x);
        }
        return o;
    }
}
