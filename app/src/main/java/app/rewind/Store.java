package app.rewind;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Saved positions, followed channels and settings. All stay on the device. */
final class Store {
    /** A video counts as watched once less than this much is left. */
    static final long FINISHED_REMAINING_MS = 2 * 60 * 1000;
    /** Positions under this aren't worth resuming. */
    static final long MIN_RESUME_MS = 30 * 1000;

    private final SharedPreferences progress;
    private final SharedPreferences follows;
    private final SharedPreferences settings;

    Store(Context c) {
        progress = c.getSharedPreferences("progress", Context.MODE_PRIVATE);
        follows = c.getSharedPreferences("follows", Context.MODE_PRIVATE);
        settings = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    // ---------------- settings ----------------

    boolean chatVisible() {
        return settings.getBoolean("chat", true);
    }

    void setChatVisible(boolean on) {
        settings.edit().putBoolean("chat", on).apply();
    }

    /** Chat replay drawn over the video with no background, instead of in a panel beside it. */
    boolean chatClear() {
        return settings.getBoolean("chatClear", false);
    }

    void setChatClear(boolean on) {
        settings.edit().putBoolean("chatClear", on).apply();
    }

    /** Multi-view picture height for every stream: -1 automatic (by how many are on), 0 best, else e.g. 720. */
    int multiQuality() {
        return settings.getInt("mvQuality", -1);
    }

    void setMultiQuality(int h) {
        settings.edit().putInt("mvQuality", h).apply();
    }

    /** Multi-view focus layout: one large stream with the rest stacked beside it. */
    boolean multiFocus() {
        return settings.getBoolean("mvFocus", false);
    }

    void setMultiFocus(boolean on) {
        settings.edit().putBoolean("mvFocus", on).apply();
    }

    boolean liveChat() {
        return settings.getBoolean("liveChat", false);
    }

    void setLiveChat(boolean on) {
        settings.edit().putBoolean("liveChat", on).apply();
    }

    boolean autoNext() {
        return settings.getBoolean("autoNext", true);
    }

    void setAutoNext(boolean on) {
        settings.edit().putBoolean("autoNext", on).apply();
    }

    boolean hideEmoteOnly() {
        return settings.getBoolean("hideEmoteOnly", false);
    }

    void setHideEmoteOnly(boolean on) {
        settings.edit().putBoolean("hideEmoteOnly", on).apply();
    }

    // ---------------- positions ----------------

    static final class Progress {
        Video video;
        long positionMs;
        long durationMs;
        long updatedAt;
        boolean live; // saved while the stream was still live, so more may have been added since

        boolean finished() {
            return !live && durationMs > 0 && durationMs - positionMs < FINISHED_REMAINING_MS;
        }

        boolean resumable() {
            return positionMs >= MIN_RESUME_MS && !finished();
        }

        float fraction() {
            return durationMs > 0 ? Math.min(1f, positionMs / (float) durationMs) : 0f;
        }
    }

    Progress get(Video v) {
        String s = progress.getString(v.key(), null);
        if (s == null) return null;
        try {
            Progress p = parse(new JSONObject(s));
            p.video.service = v.service;
            p.video.id = v.id;
            return p;
        } catch (JSONException e) {
            return null;
        }
    }

    /** The channel list knows more than a saved entry: the stream may have ended or grown since. */
    Progress getFor(Video v) {
        Progress p = get(v);
        if (p == null) return null;
        if (v.durationMs > p.durationMs) p.durationMs = v.durationMs;
        if (!v.live) p.live = false;
        return p;
    }

    void save(Video v, long positionMs, long durationMs) {
        if (v == null || v.id.isEmpty() || durationMs <= 0) return;
        try {
            JSONObject o = new JSONObject();
            o.put("live", v.live);
            o.put("pos", Math.max(0, Math.min(positionMs, durationMs)));
            o.put("dur", durationMs);
            o.put("at", System.currentTimeMillis());
            o.put("title", v.title);
            o.put("cid", v.channelId);
            o.put("clogin", v.channelLogin);
            o.put("name", v.channelName);
            o.put("avatar", v.avatar);
            o.put("thumb", v.thumb);
            o.put("started", v.startedAt);
            o.put("category", v.category);
            o.put("play", v.playUrl);
            progress.edit().putString(v.key(), o.toString()).apply();
            if (!v.live && durationMs - positionMs < FINISHED_REMAINING_MS) removeWatchLater(v);
        } catch (JSONException ignored) {
        }
    }

    void markWatched(Video v) {
        long d = v.durationMs > 0 ? v.durationMs : 1;
        Progress p = get(v);
        if (p != null && p.durationMs > 0) d = Math.max(d, p.durationMs);
        boolean wasLive = v.live;
        v.live = false;
        save(v, d, d);
        v.live = wasLive;
    }

    void clear(Video v) {
        progress.edit().remove(v.key()).apply();
    }

    /** Videos started but not finished, most recently watched first. */
    List<Progress> continueWatching() {
        List<Progress> out = new ArrayList<>();
        for (Map.Entry<String, ?> e : progress.getAll().entrySet()) {
            if (!(e.getValue() instanceof String)) continue;
            int colon = e.getKey().indexOf(':');
            if (colon < 0) continue;
            try {
                Progress p = parse(new JSONObject((String) e.getValue()));
                p.video.service = Service.of(e.getKey().substring(0, colon));
                p.video.id = e.getKey().substring(colon + 1);
                if (p.resumable()) out.add(p);
            } catch (JSONException ignored) {
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        return out;
    }

    private static Progress parse(JSONObject o) {
        Progress p = new Progress();
        p.positionMs = o.optLong("pos");
        p.durationMs = o.optLong("dur");
        p.updatedAt = o.optLong("at");
        p.live = o.optBoolean("live");
        Video v = new Video();
        v.live = p.live;
        v.title = o.optString("title", "");
        v.channelId = o.optString("cid", "");
        v.channelLogin = o.optString("clogin", v.channelId);
        v.channelName = o.optString("name", "");
        v.avatar = o.optString("avatar", "");
        v.thumb = o.optString("thumb", "");
        v.startedAt = o.optLong("started");
        v.category = o.optString("category", "");
        v.playUrl = o.optString("play", "");
        v.durationMs = p.durationMs;
        p.video = v;
        return p;
    }

    // ---------------- follows ----------------

    static final class Followed {
        Service service = Service.KICK;
        String id = "";
        String name = "";
        String avatar = "";

        String key() {
            return service.name() + ":" + id;
        }

        static Followed of(Channel c) {
            Followed f = new Followed();
            f.service = c.service;
            f.id = c.id;
            f.name = c.name;
            f.avatar = c.avatar;
            return f;
        }
    }

    /** Channels followed in this app. */
    List<Followed> followed() {
        return readList(follows.getString("local", "[]"));
    }

    boolean isFollowed(Channel c) {
        for (Followed f : followed()) if (f.key().equalsIgnoreCase(c.key())) return true;
        return false;
    }

    void follow(Channel c) {
        List<Followed> list = followed();
        for (Followed f : list) if (f.key().equalsIgnoreCase(c.key())) return;
        list.add(Followed.of(c));
        follows.edit().putString("local", toJson(list)).apply();
    }

    void unfollow(Channel c) {
        List<Followed> list = followed();
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).key().equalsIgnoreCase(c.key())) list.remove(i);
        follows.edit().putString("local", toJson(list)).apply();
    }

    /** Channels the signed-in account follows on a service. */
    List<Followed> accountFollowed(Service s) {
        return readList(follows.getString("acct_" + s.name(), "[]"));
    }

    boolean isAccountFollowed(Channel c) {
        for (Followed f : accountFollowed(c.service)) if (f.id.equalsIgnoreCase(c.id)) return true;
        for (Followed f : importedFollowed(c.service)) if (f.id.equalsIgnoreCase(c.id)) return true;
        return false;
    }

    void setAccountFollowed(Service s, List<Followed> list) {
        follows.edit().putString("acct_" + s.name(), toJson(list)).putLong("acctAt_" + s.name(), System.currentTimeMillis()).apply();
    }

    long accountSyncedAt(Service s) {
        return follows.getLong("acctAt_" + s.name(), 0);
    }

    void clearAccountFollowed(Service s) {
        follows.edit().remove("acct_" + s.name()).remove("acctAt_" + s.name()).apply();
    }

    /** Channels imported from someone's public follow list (by username), and that username. */
    List<Followed> importedFollowed(Service s) {
        return readList(follows.getString("imp_" + s.name(), "[]"));
    }

    String importedFrom(Service s) {
        return follows.getString("impFrom_" + s.name(), "");
    }

    long importedAt(Service s) {
        return follows.getLong("impAt_" + s.name(), 0);
    }

    void setImported(Service s, String from, List<Followed> list) {
        follows.edit().putString("imp_" + s.name(), toJson(list)).putString("impFrom_" + s.name(), from)
                .putLong("impAt_" + s.name(), System.currentTimeMillis()).apply();
    }

    void clearImported(Service s) {
        follows.edit().remove("imp_" + s.name()).remove("impFrom_" + s.name()).remove("impAt_" + s.name()).apply();
    }

    /** Followed here, on signed-in accounts, and imported by username; without repeats. */
    List<Followed> allFollowed() {
        List<Followed> out = followed();
        for (Service s : Service.values()) {
            List<Followed> more = accountFollowed(s);
            more.addAll(importedFollowed(s));
            for (Followed k : more) {
                boolean dup = false;
                for (Followed f : out) if (f.key().equalsIgnoreCase(k.key())) dup = true;
                if (!dup) out.add(k);
            }
        }
        return out;
    }

    /** Keeps stored names and pictures current when a channel's page is opened. */
    void refreshFollowed(Channel c) {
        List<Followed> list = followed();
        boolean changed = false;
        for (Followed f : list) {
            if (f.key().equalsIgnoreCase(c.key()) && (!c.name.equals(f.name) || (!c.avatar.isEmpty() && !c.avatar.equals(f.avatar)))) {
                f.name = c.name;
                if (!c.avatar.isEmpty()) f.avatar = c.avatar;
                changed = true;
            }
        }
        if (changed) follows.edit().putString("local", toJson(list)).apply();
    }

    private static List<Followed> readList(String json) {
        List<Followed> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Followed f = new Followed();
                f.service = Service.of(o.optString("service", "KICK"));
                f.id = o.optString("id", "");
                f.name = o.optString("name", f.id);
                f.avatar = o.optString("avatar", "");
                if (!f.id.isEmpty()) out.add(f);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static String toJson(List<Followed> list) {
        JSONArray a = new JSONArray();
        try {
            for (Followed f : list) {
                JSONObject o = new JSONObject();
                o.put("service", f.service.name());
                o.put("id", f.id);
                o.put("name", f.name);
                o.put("avatar", f.avatar);
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        return a.toString();
    }

    // ---------------- multi-view line-ups ----------------

    static final class Lineup {
        String name = "";
        boolean focus;
        List<Channel> channels = new ArrayList<>();
    }

    List<Lineup> lineups() {
        List<Lineup> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(settings.getString("lineups", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Lineup l = new Lineup();
                l.name = o.optString("name", "");
                l.focus = o.optBoolean("focus", false);
                JSONArray cs = o.optJSONArray("channels");
                if (cs != null) {
                    for (int j = 0; j < cs.length(); j++) {
                        JSONObject co = cs.getJSONObject(j);
                        Channel c = new Channel();
                        c.service = Service.of(co.optString("service", "KICK"));
                        c.id = co.optString("id", "");
                        c.login = co.optString("login", c.id);
                        c.name = co.optString("name", c.id);
                        c.avatar = co.optString("avatar", "");
                        if (!c.id.isEmpty()) l.channels.add(c);
                    }
                }
                if (!l.name.isEmpty() && !l.channels.isEmpty()) out.add(l);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    void saveLineup(Lineup l) {
        if (l == null || l.name.isEmpty() || l.channels.isEmpty()) return;
        List<Lineup> all = lineups();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).name.equalsIgnoreCase(l.name)) all.remove(i);
        }
        all.add(0, l);
        writeLineups(all);
    }

    void deleteLineup(String name) {
        List<Lineup> all = lineups();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).name.equalsIgnoreCase(name)) all.remove(i);
        }
        writeLineups(all);
    }

    private void writeLineups(List<Lineup> list) {
        JSONArray a = new JSONArray();
        try {
            for (Lineup l : list) {
                JSONObject o = new JSONObject();
                o.put("name", l.name);
                o.put("focus", l.focus);
                JSONArray cs = new JSONArray();
                for (Channel c : l.channels) {
                    JSONObject co = new JSONObject();
                    co.put("service", c.service.name());
                    co.put("id", c.id);
                    co.put("login", c.login);
                    co.put("name", c.name);
                    co.put("avatar", c.avatar);
                    cs.put(co);
                }
                o.put("channels", cs);
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        settings.edit().putString("lineups", a.toString()).apply();
    }

    // ---------------- follow groups ----------------

    static final class Group {
        String name = "";
        List<String> keys = new ArrayList<>();
    }

    List<Group> groups() {
        List<Group> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(follows.getString("groups", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Group g = new Group();
                g.name = o.optString("name", "");
                JSONArray ks = o.optJSONArray("keys");
                if (ks != null) for (int j = 0; j < ks.length(); j++) {
                    String k = ks.optString(j, "").toLowerCase();
                    if (!k.isEmpty() && !g.keys.contains(k)) g.keys.add(k);
                }
                if (!g.name.isEmpty()) out.add(g);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    void addGroup(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return;
        List<Group> all = groups();
        for (Group g : all) if (g.name.equalsIgnoreCase(n)) return;
        Group g = new Group();
        g.name = n;
        all.add(g);
        writeGroups(all);
    }

    void deleteGroup(String name) {
        List<Group> all = groups();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).name.equalsIgnoreCase(name)) all.remove(i);
        }
        writeGroups(all);
    }

    boolean inGroup(String groupName, Channel c) {
        String k = c.key().toLowerCase();
        for (Group g : groups()) if (g.name.equalsIgnoreCase(groupName)) return g.keys.contains(k);
        return false;
    }

    boolean toggleGroup(String groupName, Channel c) {
        String k = c.key().toLowerCase();
        List<Group> all = groups();
        boolean added = false;
        for (Group g : all) {
            if (!g.name.equalsIgnoreCase(groupName)) continue;
            if (g.keys.contains(k)) g.keys.remove(k);
            else {
                g.keys.add(k);
                added = true;
            }
            break;
        }
        writeGroups(all);
        if (added && !isFollowed(c) && !isAccountFollowed(c)) follow(c);
        return added;
    }

    List<String> groupsOf(Channel c) {
        String k = c.key().toLowerCase();
        List<String> out = new ArrayList<>();
        for (Group g : groups()) if (g.keys.contains(k)) out.add(g.name);
        return out;
    }

    private void writeGroups(List<Group> list) {
        JSONArray a = new JSONArray();
        try {
            for (Group g : list) {
                JSONObject o = new JSONObject();
                o.put("name", g.name);
                JSONArray ks = new JSONArray();
                for (String k : g.keys) ks.put(k);
                o.put("keys", ks);
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        follows.edit().putString("groups", a.toString()).apply();
    }

    // ---------------- recent searches ----------------

    List<String> recentSearches() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(settings.getString("recentSearches", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    void addSearch(String query) {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) return;
        List<String> all = recentSearches();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).equalsIgnoreCase(q)) all.remove(i);
        all.add(0, q);
        while (all.size() > 12) all.remove(all.size() - 1);
        writeSearches(all);
    }

    void removeSearch(String query) {
        List<String> all = recentSearches();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).equalsIgnoreCase(query)) all.remove(i);
        writeSearches(all);
    }

    void clearSearches() {
        settings.edit().remove("recentSearches").apply();
    }

    private void writeSearches(List<String> list) {
        JSONArray a = new JSONArray();
        for (String s : list) a.put(s);
        settings.edit().putString("recentSearches", a.toString()).apply();
    }

    // ---------------- recently watched streamers ----------------

    List<Channel> recentChannels() {
        List<Channel> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(settings.getString("recentChannels", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Channel c = new Channel();
                c.service = Service.of(o.optString("service", "KICK"));
                c.id = o.optString("id", "");
                c.login = o.optString("login", c.id);
                c.name = o.optString("name", c.id);
                c.avatar = o.optString("avatar", "");
                if (!c.id.isEmpty()) out.add(c);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    void recordWatched(Channel c) {
        if (c == null || c.id.isEmpty()) return;
        List<Channel> all = recentChannels();
        String existingAvatar = "";
        String existingName = "";
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).key().equalsIgnoreCase(c.key())) {
                existingAvatar = all.get(i).avatar;
                existingName = all.get(i).name;
                all.remove(i);
            }
        }
        Channel copy = new Channel();
        copy.service = c.service;
        copy.id = c.id;
        copy.login = c.login.isEmpty() ? c.id : c.login;
        copy.name = c.name.isEmpty() ? (existingName.isEmpty() ? c.id : existingName) : c.name;
        copy.avatar = c.avatar.isEmpty() ? existingAvatar : c.avatar;
        all.add(0, copy);
        while (all.size() > 16) all.remove(all.size() - 1);
        writeRecentChannels(all);
    }

    void removeRecentChannel(Channel c) {
        if (c == null) return;
        List<Channel> all = recentChannels();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).key().equalsIgnoreCase(c.key())) all.remove(i);
        }
        writeRecentChannels(all);
    }

    void clearRecentChannels() {
        settings.edit().remove("recentChannels").apply();
    }

    private void writeRecentChannels(List<Channel> list) {
        JSONArray a = new JSONArray();
        try {
            for (Channel c : list) {
                JSONObject o = new JSONObject();
                o.put("service", c.service.name());
                o.put("id", c.id);
                o.put("login", c.login);
                o.put("name", c.name);
                o.put("avatar", c.avatar);
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        settings.edit().putString("recentChannels", a.toString()).apply();
    }

    // ---------------- watch later queue ----------------

    List<Video> watchLater() {
        List<Video> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(settings.getString("watchLater", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Video v = new Video();
                v.service = Service.of(o.optString("service", "KICK"));
                v.id = o.optString("id", "");
                v.title = o.optString("title", "");
                v.channelId = o.optString("cid", "");
                v.channelLogin = o.optString("clogin", v.channelId);
                v.channelName = o.optString("name", "");
                v.avatar = o.optString("avatar", "");
                v.thumb = o.optString("thumb", "");
                v.startedAt = o.optLong("started");
                v.durationMs = o.optLong("dur");
                v.category = o.optString("category", "");
                v.playUrl = o.optString("play", "");
                if (!v.id.isEmpty()) out.add(v);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    boolean inWatchLater(Video v) {
        if (v == null || v.id.isEmpty()) return false;
        for (Video x : watchLater()) if (x.key().equalsIgnoreCase(v.key())) return true;
        return false;
    }

    void addWatchLater(Video v) {
        if (v == null || v.id.isEmpty()) return;
        List<Video> all = watchLater();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).key().equalsIgnoreCase(v.key())) all.remove(i);
        all.add(0, v);
        while (all.size() > 40) all.remove(all.size() - 1);
        writeWatchLater(all);
    }

    void removeWatchLater(Video v) {
        if (v == null || v.id.isEmpty()) return;
        List<Video> all = watchLater();
        boolean changed = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).key().equalsIgnoreCase(v.key())) {
                all.remove(i);
                changed = true;
            }
        }
        if (changed) writeWatchLater(all);
    }

    private void writeWatchLater(List<Video> list) {
        JSONArray a = new JSONArray();
        try {
            for (Video v : list) {
                JSONObject o = new JSONObject();
                o.put("service", v.service.name());
                o.put("id", v.id);
                o.put("title", v.title);
                o.put("cid", v.channelId);
                o.put("clogin", v.channelLogin);
                o.put("name", v.channelName);
                o.put("avatar", v.avatar);
                o.put("thumb", v.thumb);
                o.put("started", v.startedAt);
                o.put("dur", v.durationMs);
                o.put("category", v.category);
                o.put("play", v.playUrl);
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        settings.edit().putString("watchLater", a.toString()).apply();
    }

    // ---------------- video bookmarks ----------------

    List<Long> bookmarks(Video v) {
        List<Long> out = new ArrayList<>();
        if (v == null || v.id.isEmpty()) return out;
        try {
            JSONObject all = new JSONObject(settings.getString("bookmarks", "{}"));
            JSONArray a = all.optJSONArray(v.key());
            if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.getLong(i));
            Collections.sort(out);
        } catch (JSONException ignored) {
        }
        return out;
    }

    void addBookmark(Video v, long posMs) {
        if (v == null || v.id.isEmpty() || posMs < 0) return;
        List<Long> list = bookmarks(v);
        for (Long x : list) if (Math.abs(x - posMs) < 5000) return; // avoid near-duplicates
        list.add(posMs);
        Collections.sort(list);
        writeBookmarks(v, list);
    }

    void removeBookmark(Video v, long posMs) {
        if (v == null || v.id.isEmpty()) return;
        List<Long> list = bookmarks(v);
        list.remove(posMs);
        writeBookmarks(v, list);
    }

    private void writeBookmarks(Video v, List<Long> list) {
        try {
            JSONObject all = new JSONObject(settings.getString("bookmarks", "{}"));
            if (list.isEmpty()) all.remove(v.key());
            else {
                JSONArray a = new JSONArray();
                for (Long ms : list) a.put(ms);
                all.put(v.key(), a);
            }
            settings.edit().putString("bookmarks", all.toString()).apply();
        } catch (JSONException ignored) {
        }
    }
}
