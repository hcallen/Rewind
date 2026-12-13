package app.rewind;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Who was live at the last check, kept between launches: the home screen opens with it straight away (and says
 * when it was checked) while a fresh check runs, and the home screen and live pop-ups share one check instead of
 * each asking every service. Only live channels are kept; any other channel counts as offline.
 */
final class LiveState {
    private static final String PREFS = "livestate";
    private static Map<String, Channel> live;
    private static long at;

    private LiveState() {
    }

    /** The last check: its live channels by lower-case key, and when it finished. */
    static final class Snapshot {
        final Map<String, Channel> live;
        final long at;

        Snapshot(Map<String, Channel> live, long at) {
            this.live = live;
            this.at = at;
        }

        long age() {
            return System.currentTimeMillis() - at;
        }
    }

    /** A copy of the last check, or null when there hasn't been one. */
    static synchronized Snapshot read() {
        return newerThan(0);
    }

    /** Skip copying every live channel when the caller already has this snapshot. */
    static synchronized Snapshot newerThan(long seen) {
        load();
        if (at <= seen || at > System.currentTimeMillis()) return null;
        Map<String, Channel> copy = new HashMap<>();
        for (Map.Entry<String, Channel> e : live.entrySet()) copy.put(e.getKey(), e.getValue().copy());
        return new Snapshot(copy, at);
    }

    /**
     * A check just finished: `checked` holds every channel it looked at (live or not), by lower-case key; others
     * keep what the last check said. Returns its time.
     */
    static synchronized long save(Map<String, Channel> checked) {
        load();
        for (Map.Entry<String, Channel> e : checked.entrySet()) {
            if (e.getValue() != null && e.getValue().live) live.put(e.getKey(), e.getValue().copy());
            else live.remove(e.getKey());
        }
        at = System.currentTimeMillis();
        JSONArray a = new JSONArray();
        for (Channel c : live.values()) a.put(toJson(c));
        prefs().edit().putString("live", a.toString()).putLong("at", at).apply();
        return at;
    }

    private static void load() {
        if (live != null) return;
        live = new HashMap<>();
        if (Provider.app == null) return;
        SharedPreferences p = prefs();
        at = p.getLong("at", 0);
        try {
            JSONArray a = new JSONArray(p.getString("live", "[]"));
            for (int i = 0; i < a.length(); i++) {
                Channel c = fromJson(a.optJSONObject(i));
                if (c != null) live.put(c.key().toLowerCase(Locale.ROOT), c);
            }
        } catch (JSONException e) {
            at = 0;
        }
    }

    private static SharedPreferences prefs() {
        return Provider.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONObject toJson(Channel c) {
        JSONObject o = new JSONObject();
        try {
            o.put("s", c.service.name()).put("id", c.id).put("login", c.login).put("name", c.name).put("avatar", c.avatar)
                    .put("nid", c.numericId).put("title", c.liveTitle).put("cat", c.liveCategory).put("lang", c.language)
                    .put("viewers", c.viewers).put("thumb", c.liveThumb).put("started", c.liveStartedAt)
                    .put("play", c.playUrl).put("vid", c.liveVideoId);
        } catch (JSONException ignored) {
        }
        return o;
    }

    private static Channel fromJson(JSONObject o) {
        if (o == null) return null;
        Service s = Service.tryOf(o.optString("s"));
        if (s == null) return null;
        Channel c = new Channel();
        c.service = s;
        c.id = o.optString("id");
        c.login = o.optString("login");
        c.name = o.optString("name");
        c.avatar = o.optString("avatar");
        c.numericId = o.optLong("nid");
        c.live = true;
        c.liveTitle = o.optString("title");
        c.liveCategory = o.optString("cat");
        c.language = o.optString("lang");
        c.viewers = o.optLong("viewers");
        c.liveThumb = o.optString("thumb");
        c.liveStartedAt = o.optLong("started");
        c.playUrl = o.optString("play");
        c.liveVideoId = o.optString("vid");
        return c.id.isEmpty() ? null : c;
    }
}
