package app.rewind;

import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/** Kick, through the same public JSON the kick.com pages read. Channel id = slug. */
final class KickProvider extends Provider {
    static final String SITE = "https://kick.com";

    @Override
    Service service() {
        return Service.KICK;
    }

    @Override
    List<Channel> liveNow() throws IOException {
        JSONObject o = (JSONObject) Http.getJson(SITE + "/stream/livestreams/en?page=1&limit=24&sort=desc");
        List<Channel> out = new ArrayList<>();
        JSONArray data = o.optJSONArray("data");
        if (data == null) return out;
        for (int i = 0; i < data.length(); i++) {
            JSONObject s = data.optJSONObject(i);
            JSONObject ch = s == null ? null : s.optJSONObject("channel");
            if (ch == null) continue;
            Channel c = basics(ch);
            c.live = true;
            c.liveTitle = J.str(s, "session_title");
            c.viewers = s.optLong("viewer_count", s.optLong("viewers"));
            c.liveCategory = firstCategory(s.optJSONArray("categories"));
            c.liveStartedAt = J.utc(J.str(s, "start_time"));
            JSONObject th = s.optJSONObject("thumbnail");
            if (th != null) c.liveThumb = J.str(th, "src");
            out.add(c);
        }
        return out;
    }

    @Override
    Channel channel(String slug) throws IOException {
        JSONObject o = (JSONObject) Http.getJson(SITE + "/api/v2/channels/" + Http.enc(slug));
        Channel c = basics(o);
        c.followers = J.parseLong(o.opt("followers_count"));
        c.hasPastStreams = o.optBoolean("vod_enabled", true);
        JSONObject u = o.optJSONObject("user");
        if (u != null) c.bio = J.str(u, "bio");
        JSONObject ls = o.optJSONObject("livestream");
        if (ls != null && ls.optBoolean("is_live", true)) {
            c.live = true;
            c.liveTitle = J.str(ls, "session_title");
            c.viewers = ls.optLong("viewer_count");
            c.liveCategory = firstCategory(ls.optJSONArray("categories"));
            c.liveStartedAt = J.utc(J.str(ls, "start_time"));
            JSONObject th = ls.optJSONObject("thumbnail");
            if (th != null) c.liveThumb = th.optString("url", th.optString("src", ""));
        }
        return c;
    }

    @Override
    List<Video> videos(Channel ch) throws IOException {
        long numeric = ch.numericId;
        if (numeric == 0) numeric = channel(ch.id).numericId;
        JSONObject o = (JSONObject) Http.getJson("https://web.kick.com/api/v1/channels/" + numeric + "/videos");
        List<Video> out = new ArrayList<>();
        JSONArray a = o.optJSONArray("data");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (s == null) continue;
            String status = J.str(s, "status");
            if (!status.isEmpty() && !"public".equals(status)) continue;
            Video x = new Video();
            x.service = Service.KICK;
            x.id = J.str(s, "id");
            if (x.id.isEmpty()) continue;
            x.title = J.str(s, "title");
            x.durationMs = s.optLong("duration") * 1000;
            x.startedAt = J.utc(J.str(s, "start_time"));
            x.live = s.optBoolean("is_live");
            if (x.live) x.durationMs = Math.max(0, System.currentTimeMillis() - x.startedAt);
            JSONObject cat = s.optJSONObject("category");
            if (cat != null) x.category = J.str(cat, "name");
            JSONObject th = s.optJSONObject("thumbnail");
            if (th != null) x.thumb = J.str(th, "src");
            fill(x, ch, numeric);
            out.add(x);
        }
        return out;
    }

    private static void fill(Video x, Channel ch, long numeric) {
        x.channelId = ch.id;
        x.channelLogin = ch.login;
        x.channelName = ch.name;
        x.avatar = ch.avatar;
        x.playUrl = String.valueOf(numeric); // Kick: numeric channel id, used for chat replay
    }

    @Override
    Video liveRecording(Channel ch) throws IOException {
        JSONObject o = (JSONObject) Http.getJson("https://web.kick.com/api/v1/channels/" + Http.enc(ch.id) + "/livestream");
        JSONObject data = o.optJSONObject("data");
        JSONObject ls = data == null ? null : data.optJSONObject("livestream");
        if (ls == null || J.str(ls, "id").isEmpty()) return null;
        Video v = new Video();
        v.service = Service.KICK;
        v.id = J.str(ls, "id");
        v.title = J.str(ls, "title");
        v.startedAt = J.utc(J.str(ls, "start_time"));
        v.durationMs = v.startedAt > 0 ? Math.max(0, System.currentTimeMillis() - v.startedAt) : 0;
        JSONObject cat = ls.optJSONObject("category");
        if (cat != null) v.category = J.str(cat, "name");
        JSONObject th = ls.optJSONObject("thumbnail");
        if (th != null) v.thumb = J.str(th, "src");
        long numeric = ch.numericId;
        if (numeric == 0) numeric = channel(ch.id).numericId;
        fill(v, ch, numeric);
        v.live = true;
        return v;
    }

    @Override
    List<Channel> search(String q) throws IOException {
        JSONObject o = (JSONObject) Http.getJson(SITE + "/api/search?searched_word=" + Http.enc(q));
        List<Channel> out = new ArrayList<>();
        JSONArray a = o.optJSONArray("channels");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject ch = a.optJSONObject(i);
            if (ch == null || ch.optBoolean("is_banned")) continue;
            Channel c = basics(ch);
            c.live = ch.optBoolean("isLive", false);
            c.followers = J.parseLong(ch.opt("followers_count"));
            if (c.followers == 0) c.followers = J.parseLong(ch.opt("followersCount"));
            out.add(c);
        }
        return out;
    }

    static String videoPageUrl(Video v, long startMs) {
        String u = SITE + "/" + Http.enc(v.channelLogin.isEmpty() ? v.channelId : v.channelLogin) + "/videos/" + Http.enc(v.id);
        if (startMs > 0) u += "?t=" + (startMs / 1000);
        return u;
    }

    // ---------------- chat replay ----------------

    @Override
    ChatSource chat(Video v) {
        final String chatId = v.playUrl;
        if (chatId == null || chatId.isEmpty() || "0".equals(chatId)) return null;
        return fromMs -> {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            JSONObject o = (JSONObject) Http.getJson("https://web.kick.com/api/v1/chat/" + chatId + "/history?start_time="
                    + Http.enc(f.format(new Date(fromMs))));
            List<ChatSource.Message> out = new ArrayList<>();
            JSONObject data = o.optJSONObject("data");
            JSONArray a = data == null ? null : data.optJSONArray("messages");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject m = a.optJSONObject(i);
                if (m == null) continue;
                ChatSource.Message x = new ChatSource.Message();
                x.id = J.str(m, "id");
                x.at = J.utc(J.str(m, "created_at"));
                String raw = J.str(m, "content");
                x.emoteOnly = ChatSource.onlyEmoji(raw.replaceAll("\\[emote:\\d+:[^\\]]*\\]", ""));
                x.text = raw.replaceAll("\\[emote:\\d+:([^\\]]+)\\]", "$1");
                JSONObject s = m.optJSONObject("sender");
                if (s != null) {
                    x.user = J.str(s, "username");
                    JSONObject id = s.optJSONObject("identity");
                    if (id != null) x.color = J.color(J.str(id, "color"), x.color);
                }
                out.add(x);
            }
            return out;
        };
    }

    // ---------------- account (signed in on Kick's own page) ----------------

    static String sessionToken() {
        String all = CookieManager.getInstance().getCookie(SITE);
        if (all == null) return null;
        for (String part : all.split(";")) {
            String p = part.trim();
            if (p.startsWith("session_token=")) {
                String v = p.substring("session_token=".length());
                try {
                    v = URLDecoder.decode(v, StandardCharsets.UTF_8.name());
                } catch (Exception ignored) {
                }
                return v.isEmpty() ? null : v;
            }
        }
        return null;
    }

    @Override
    boolean signedIn() {
        return sessionToken() != null;
    }

    @Override
    void signOut() {
        WebLogin.clearCookies(SITE);
    }

    @Override
    List<Store.Followed> accountFollows() throws IOException {
        String token = sessionToken();
        if (token == null) return new ArrayList<>();
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + token);
        String cookies = CookieManager.getInstance().getCookie(SITE);
        if (cookies != null) h.put("Cookie", cookies);

        List<Store.Followed> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String cursor = null;
        for (int page = 0; page < 40; page++) {
            String url = SITE + "/api/v2/channels/followed-page" + (cursor != null ? "?cursor=" + Http.enc(cursor) : "");
            Object r = Http.getJson(url, h);
            JSONArray items = null;
            String next = null;
            if (r instanceof JSONArray) {
                items = (JSONArray) r;
            } else if (r instanceof JSONObject) {
                JSONObject o = (JSONObject) r;
                items = o.optJSONArray("channels");
                if (items == null) items = o.optJSONArray("data");
                for (String k : new String[]{"nextCursor", "next_cursor", "cursor"}) {
                    String c = J.str(o, k);
                    if (!c.isEmpty() && !"0".equals(c) && !"false".equals(c)) {
                        next = c;
                        break;
                    }
                }
            }
            int added = 0;
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject it = items.optJSONObject(i);
                    if (it == null) continue;
                    JSONObject ch = it.optJSONObject("channel");
                    JSONObject user = it.optJSONObject("user");
                    if (user == null && ch != null) user = ch.optJSONObject("user");
                    Store.Followed f = new Store.Followed();
                    f.service = Service.KICK;
                    f.id = J.first(J.str(it, "channel_slug"), J.str(it, "slug"), ch == null ? "" : J.str(ch, "slug"));
                    if (f.id.isEmpty() || !seen.add(f.id.toLowerCase(Locale.ROOT))) continue;
                    f.name = J.first(J.str(it, "user_username"), J.str(it, "username"), user == null ? "" : J.str(user, "username"), f.id);
                    f.avatar = J.first(J.str(it, "profile_picture"), J.str(it, "profile_pic"), user == null ? "" : J.str(user, "profile_pic"));
                    out.add(f);
                    added++;
                }
            }
            if (next == null || next.equals(cursor) || added == 0) break;
            cursor = next;
        }
        return out;
    }

    // ---------------- parsing ----------------

    private static Channel basics(JSONObject ch) {
        Channel c = new Channel();
        c.service = Service.KICK;
        c.numericId = ch.optLong("id");
        c.id = J.str(ch, "slug");
        c.login = c.id;
        c.playUrl = J.str(ch, "playback_url");
        JSONObject u = ch.optJSONObject("user");
        if (u != null) {
            c.name = J.str(u, "username");
            c.avatar = J.str(u, "profile_pic");
        }
        if (c.name.isEmpty()) c.name = c.id;
        return c;
    }

    private static String firstCategory(JSONArray cats) {
        if (cats == null || cats.length() == 0) return "";
        JSONObject c = cats.optJSONObject(0);
        return c == null ? "" : J.str(c, "name");
    }
}
