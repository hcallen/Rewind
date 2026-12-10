package app.rewind;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YouTube: through the official YouTube Data API when there is a key or a sign-in, otherwise from
 * YouTube's public mobile pages and channel feeds ({@link YouTubeWeb}), so it works with no setup.
 * Channel id = "UC…" id; video id = YouTube video id. Live status of followed channels comes
 * from each channel's public feed plus one cheap batched API call, to stay well inside the daily quota.
 */
final class YouTubeProvider extends Provider {
    private OAuth auth;
    private List<Channel> liveCache;
    private long liveCachedAt;

    OAuth auth() {
        if (auth == null || !auth.clientIs(Keys.get(Keys.GOOGLE_CLIENT_ID))) {
            OAuth.Config c = new OAuth.Config();
            c.deviceUrl = "https://oauth2.googleapis.com/device/code";
            c.tokenUrl = "https://oauth2.googleapis.com/token";
            c.clientId = Keys.get(Keys.GOOGLE_CLIENT_ID);
            c.clientSecret = Keys.get(Keys.GOOGLE_CLIENT_SECRET);
            c.scope = "https://www.googleapis.com/auth/youtube.readonly";
            auth = new OAuth("youtube", c);
        }
        return auth;
    }

    @Override
    Service service() {
        return Service.YOUTUBE;
    }

    static boolean hasKey() {
        return !Keys.get(Keys.GOOGLE_API_KEY).isEmpty();
    }

    /** The official API can be used (a key, or signed in). */
    private boolean useApi() {
        return (auth().configured() && auth().signedIn()) || hasKey();
    }

    @Override
    boolean ready() {
        return true;
    }

    /** Channels seen live lately: checked again on each refresh even without new videos. */
    private final java.util.Set<String> seenLive = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private final Map<String, YouTubeWeb.Page> pageCache = new HashMap<>();
    private final Map<String, Long> pageCachedAt = new HashMap<>();

    private YouTubeWeb.Page page(String id) throws IOException {
        synchronized (pageCache) {
            Long at = pageCachedAt.get(id);
            if (at != null && System.currentTimeMillis() - at < 60_000) return pageCache.get(id);
        }
        YouTubeWeb.Page p = YouTubeWeb.channel(id, "streams");
        if (p.videos.isEmpty() && !p.channel.live) {
            // A channel that hasn't streamed: its uploads instead.
            try {
                YouTubeWeb.Page v = YouTubeWeb.channel(id, "videos");
                p.videos.addAll(v.videos);
                if (p.channel.name.isEmpty()) p.channel = v.channel;
            } catch (IOException ignored) {
            }
        }
        if (p.channel.live) seenLive.add(id);
        else seenLive.remove(id);
        synchronized (pageCache) {
            pageCache.put(id, p);
            pageCachedAt.put(id, System.currentTimeMillis());
        }
        return p;
    }

    @Override
    String notReadyReason() {
        if (!auth().configured() && !hasKey()) return "Not set up: add a Google API key or OAuth client (see README).";
        return "Sign in to use YouTube.";
    }

    @Override
    boolean signedIn() {
        return auth().signedIn();
    }

    @Override
    void signOut() {
        auth().signOut();
    }

    void loadMe() throws IOException {
        JSONArray a = api("channels?part=snippet&mine=true").optJSONArray("items");
        JSONObject me = a == null ? null : a.optJSONObject(0);
        if (me != null) auth().setUser(J.str(me, "id"), J.str(me.optJSONObject("snippet"), "title"));
        else auth().setUser("", "YouTube account");
    }

    private JSONObject api(String path) throws IOException {
        if (!(auth().configured() && auth().signedIn())) {
            if (!hasKey()) throw new Http.HttpError(401, "not signed in");
            return (JSONObject) Http.getJson("https://www.googleapis.com/youtube/v3/" + path + "&key=" + Http.enc(Keys.get(Keys.GOOGLE_API_KEY)), null);
        }
        for (int attempt = 0; ; attempt++) {
            Map<String, String> h = new HashMap<>();
            h.put("Authorization", "Bearer " + auth().token(attempt > 0));
            try {
                return (JSONObject) Http.getJson("https://www.googleapis.com/youtube/v3/" + path, h);
            } catch (Http.HttpError e) {
                if (e.code != 401 || attempt > 0) throw e;
            }
        }
    }

    private static String thumb(JSONObject snippet) {
        JSONObject t = snippet == null ? null : snippet.optJSONObject("thumbnails");
        if (t == null) return "";
        for (String k : new String[]{"high", "medium", "standard", "default"}) {
            JSONObject x = t.optJSONObject(k);
            if (x != null) return J.str(x, "url");
        }
        return "";
    }

    /** Details for up to 50 videos per request (1 quota unit each). */
    private List<JSONObject> videoDetails(List<String> ids) throws IOException {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += 50) {
            String joined = android.text.TextUtils.join(",", ids.subList(i, Math.min(ids.size(), i + 50)));
            JSONArray a = api("videos?part=snippet,contentDetails,liveStreamingDetails&maxResults=50&id=" + joined).optJSONArray("items");
            if (a != null) for (int k = 0; k < a.length(); k++) out.add(a.optJSONObject(k));
        }
        return out;
    }

    private static Channel liveChannel(JSONObject v) {
        JSONObject sn = v.optJSONObject("snippet");
        JSONObject ld = v.optJSONObject("liveStreamingDetails");
        Channel c = new Channel();
        c.service = Service.YOUTUBE;
        c.id = J.str(sn, "channelId");
        c.login = c.id;
        c.name = J.str(sn, "channelTitle");
        c.live = true;
        c.liveTitle = J.str(sn, "title");
        c.liveVideoId = J.str(v, "id");
        c.liveThumb = thumb(sn);
        if (ld != null) {
            c.viewers = J.parseLong(ld.opt("concurrentViewers"));
            c.liveStartedAt = J.utc(J.str(ld, "actualStartTime"));
        }
        return c;
    }

    private static boolean isLive(JSONObject v) {
        return "live".equals(J.str(v.optJSONObject("snippet"), "liveBroadcastContent"));
    }

    /** Fills channel pictures for up to 50 channels per request. */
    private void addAvatars(List<Channel> list) throws IOException {
        Map<String, List<Channel>> byId = new LinkedHashMap<>();
        for (Channel c : list) if (c.avatar.isEmpty()) {
            List<Channel> l = byId.get(c.id);
            if (l == null) byId.put(c.id, l = new ArrayList<>());
            l.add(c);
        }
        List<String> ids = new ArrayList<>(byId.keySet());
        for (int i = 0; i < ids.size(); i += 50) {
            String joined = android.text.TextUtils.join(",", ids.subList(i, Math.min(ids.size(), i + 50)));
            JSONArray a = api("channels?part=snippet&maxResults=50&id=" + joined).optJSONArray("items");
            if (a == null) continue;
            for (int k = 0; k < a.length(); k++) {
                JSONObject ch = a.optJSONObject(k);
                List<Channel> l = byId.get(J.str(ch, "id"));
                if (l == null) continue;
                JSONObject t = ch.optJSONObject("snippet") == null ? null : ch.optJSONObject("snippet").optJSONObject("thumbnails");
                JSONObject d = t == null ? null : t.optJSONObject("default");
                for (Channel c : l) c.avatar = d == null ? "" : J.str(d, "url");
            }
        }
    }

    @Override
    List<Channel> liveInCategory(String category) throws IOException {
        if (category == null || category.trim().isEmpty()) return new ArrayList<>();
        // Always use YouTubeWeb for category browsing to preserve the daily Data API quota.
        List<Channel> out = YouTubeWeb.liveQuery(category.trim());
        for (Channel c : out) c.liveCategory = category.trim();
        return out;
    }

    @Override
    synchronized List<Channel> liveNow() throws IOException {
        // A search costs 100 of the 10,000 daily quota units, so the list is kept for 20 minutes.
        if (liveCache != null && System.currentTimeMillis() - liveCachedAt < 20 * 60_000) return new ArrayList<>(liveCache);
        if (!useApi()) {
            liveCache = YouTubeWeb.liveNow();
            liveCachedAt = System.currentTimeMillis();
            return new ArrayList<>(liveCache);
        }
        String region = Locale.getDefault().getCountry();
        JSONArray a = api("search?part=snippet&eventType=live&type=video&order=viewCount&maxResults=24"
                + (region.length() == 2 ? "&regionCode=" + region : "")).optJSONArray("items");
        List<String> ids = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject id = a.optJSONObject(i).optJSONObject("id");
            if (id != null) ids.add(J.str(id, "videoId"));
        }
        List<Channel> out = new ArrayList<>();
        for (JSONObject v : videoDetails(ids)) if (isLive(v)) out.add(liveChannel(v));
        addAvatars(out);
        liveCache = out;
        liveCachedAt = System.currentTimeMillis();
        return new ArrayList<>(out);
    }

    @Override
    Channel channel(String id) throws IOException {
        if (!useApi()) return page(id).channel;
        JSONArray a = api("channels?part=snippet,statistics&id=" + Http.enc(id)).optJSONArray("items");
        JSONObject ch = a == null ? null : a.optJSONObject(0);
        if (ch == null) throw new IOException("Channel not found");
        Channel c = new Channel();
        c.service = Service.YOUTUBE;
        c.id = id;
        JSONObject sn = ch.optJSONObject("snippet");
        c.name = J.str(sn, "title");
        c.login = J.first(J.str(sn, "customUrl"), id);
        c.bio = J.str(sn, "description");
        JSONObject t = sn == null ? null : sn.optJSONObject("thumbnails");
        JSONObject d = t == null ? null : t.optJSONObject("medium");
        if (d == null && t != null) d = t.optJSONObject("default");
        c.avatar = d == null ? "" : J.str(d, "url");
        JSONObject st = ch.optJSONObject("statistics");
        if (st != null) c.followers = J.parseLong(st.opt("subscriberCount"));
        for (JSONObject v : videoDetails(recentIds(id, 5))) {
            if (isLive(v)) {
                Channel l = liveChannel(v);
                c.live = true;
                c.liveTitle = l.liveTitle;
                c.liveVideoId = l.liveVideoId;
                c.liveThumb = l.liveThumb;
                c.viewers = l.viewers;
                c.liveStartedAt = l.liveStartedAt;
                break;
            }
        }
        return c;
    }

    private static final Pattern FEED_ID = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>");

    /** Newest video ids from the channel's public feed (no quota). */
    private static List<String> recentIds(String channelId, int max) throws IOException {
        String s = Http.getString("https://www.youtube.com/feeds/videos.xml?channel_id=" + Http.enc(channelId), null);
        List<String> out = new ArrayList<>();
        Matcher m = FEED_ID.matcher(s);
        while (m.find() && out.size() < max) out.add(m.group(1));
        return out;
    }

    @Override
    List<Video> videos(Channel ch) throws IOException {
        if (!useApi()) return new ArrayList<>(page(ch.id).videos);
        String uploads = ch.id.startsWith("UC") ? "UU" + ch.id.substring(2) : "";
        List<String> ids = new ArrayList<>();
        if (!uploads.isEmpty()) {
            JSONArray a = api("playlistItems?part=contentDetails&maxResults=40&playlistId=" + uploads).optJSONArray("items");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject cd = a.optJSONObject(i).optJSONObject("contentDetails");
                if (cd != null) ids.add(J.str(cd, "videoId"));
            }
        }
        List<Video> out = new ArrayList<>();
        for (JSONObject o : videoDetails(ids)) {
            JSONObject sn = o.optJSONObject("snippet");
            String state = J.str(sn, "liveBroadcastContent");
            if ("upcoming".equals(state)) continue;
            Video v = new Video();
            v.service = Service.YOUTUBE;
            v.id = J.str(o, "id");
            v.title = J.str(sn, "title");
            v.thumb = thumb(sn);
            JSONObject ld = o.optJSONObject("liveStreamingDetails");
            v.startedAt = ld != null && !J.str(ld, "actualStartTime").isEmpty() ? J.utc(J.str(ld, "actualStartTime")) : J.utc(J.str(sn, "publishedAt"));
            v.live = "live".equals(state);
            JSONObject cd = o.optJSONObject("contentDetails");
            v.durationMs = v.live ? Math.max(0, System.currentTimeMillis() - v.startedAt) : J.duration(cd == null ? "" : J.str(cd, "duration"));
            if (!v.live && v.durationMs > 0 && v.durationMs < 61_000) continue; // Shorts
            v.channelId = ch.id;
            v.channelLogin = ch.login;
            v.channelName = J.first(ch.name, J.str(sn, "channelTitle"));
            v.avatar = ch.avatar;
            out.add(v);
        }
        return out;
    }

    @Override
    Video liveRecording(Channel c) throws IOException {
        Channel fresh = c.liveVideoId.isEmpty() ? channel(c.id) : c;
        if (!fresh.live || fresh.liveVideoId.isEmpty()) return null;
        Video v = new Video();
        v.service = Service.YOUTUBE;
        v.id = fresh.liveVideoId;
        v.title = fresh.liveTitle;
        v.live = true;
        v.startedAt = fresh.liveStartedAt > 0 ? fresh.liveStartedAt : YouTubeWeb.liveStartedAt(fresh.liveVideoId);
        v.durationMs = v.startedAt > 0 ? System.currentTimeMillis() - v.startedAt : 0;
        v.thumb = fresh.liveThumb;
        v.channelId = fresh.id;
        v.channelLogin = fresh.login;
        v.channelName = fresh.name;
        v.avatar = fresh.avatar;
        return v;
    }

    @Override
    List<Channel> search(String q) throws IOException {
        if (!useApi()) return YouTubeWeb.search(q);
        JSONArray a = api("search?part=snippet&type=channel&maxResults=15&q=" + Http.enc(q)).optJSONArray("items");
        List<Channel> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject it = a.optJSONObject(i);
            JSONObject sn = it.optJSONObject("snippet");
            Channel c = new Channel();
            c.service = Service.YOUTUBE;
            c.id = J.first(J.str(sn, "channelId"), it.optJSONObject("id") == null ? "" : J.str(it.optJSONObject("id"), "channelId"));
            c.login = c.id;
            c.name = J.str(sn, "channelTitle");
            if (c.name.isEmpty()) c.name = J.str(sn, "title");
            JSONObject t = sn == null ? null : sn.optJSONObject("thumbnails");
            JSONObject d = t == null ? null : t.optJSONObject("default");
            c.avatar = d == null ? "" : J.str(d, "url");
            c.live = "live".equals(J.str(sn, "liveBroadcastContent"));
            out.add(c);
        }
        return out;
    }

    @Override
    List<Channel> refresh(List<Store.Followed> list) throws IOException {
        if (!useApi()) return refreshWeb(list);
        // Newest 3 videos of each channel from its public feed, then one batched lookup for which are live.
        ExecutorService pool = Executors.newFixedThreadPool(6);
        Map<String, Future<List<String>>> feeds = new LinkedHashMap<>();
        for (Store.Followed f : list) feeds.put(f.id, pool.submit(() -> recentIds(f.id, 3)));
        List<String> ids = new ArrayList<>();
        for (Future<List<String>> fu : feeds.values()) {
            try {
                ids.addAll(fu.get());
            } catch (Exception ignored) {
            }
        }
        pool.shutdown();
        Map<String, Channel> live = new HashMap<>();
        for (JSONObject v : videoDetails(ids)) if (isLive(v)) {
            Channel c = liveChannel(v);
            if (!live.containsKey(c.id)) live.put(c.id, c);
        }
        List<Channel> out = new ArrayList<>();
        for (Store.Followed f : list) {
            Channel c = live.get(f.id);
            if (c == null) {
                c = new Channel();
                c.service = Service.YOUTUBE;
                c.id = f.id;
                c.login = f.id;
            }
            c.name = J.first(f.name, c.name);
            c.avatar = J.first(f.avatar, c.avatar);
            out.add(c);
        }
        return out;
    }

    /**
     * Without the API: each channel's small public feed first; only channels with something new in
     * the last three days (or live last time) get their page read to see whether they are live.
     */
    private List<Channel> refreshWeb(List<Store.Followed> list) {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        long recent = System.currentTimeMillis() - 3 * 86_400_000L;
        Map<String, Future<Long>> feeds = new LinkedHashMap<>();
        for (Store.Followed f : list) if (!seenLive.contains(f.id)) feeds.put(f.id, pool.submit(() -> YouTubeWeb.newestInFeed(f.id)));
        List<String> check = new ArrayList<>();
        for (Store.Followed f : list) {
            if (seenLive.contains(f.id)) {
                check.add(f.id);
                continue;
            }
            try {
                if (feeds.get(f.id).get() > recent) check.add(f.id);
            } catch (Exception ignored) {
            }
        }
        if (check.size() > 15) check = check.subList(0, 15);
        Map<String, Future<YouTubeWeb.Page>> pages = new HashMap<>();
        for (String id : check) pages.put(id, pool.submit(() -> page(id)));
        List<Channel> out = new ArrayList<>();
        for (Store.Followed f : list) {
            Channel c = null;
            Future<YouTubeWeb.Page> fu = pages.get(f.id);
            if (fu != null) {
                try {
                    c = fu.get().channel;
                } catch (Exception ignored) {
                }
            }
            if (c == null || !c.live) {
                c = new Channel();
                c.service = Service.YOUTUBE;
                c.id = f.id;
                c.login = f.id;
            }
            c.name = J.first(f.name, c.name);
            c.avatar = J.first(f.avatar, c.avatar);
            out.add(c);
        }
        pool.shutdown();
        return out;
    }

    @Override
    List<Store.Followed> accountFollows() throws IOException {
        if (!auth().signedIn()) return new ArrayList<>();
        return subscriptions("mine=true");
    }

    /** Resolves "@handle", a channel link or a UC… id to a channel id. */
    String resolve(String input) throws IOException {
        String s = input.trim().replaceFirst("^https?://(www\\.|m\\.)?youtube\\.com/", "");
        if (s.startsWith("channel/")) s = s.substring(8);
        s = s.replaceFirst("[/?].*$", "");
        if (s.matches("UC[\\w-]{22}")) return s;
        if (!s.startsWith("@")) s = "@" + s;
        if (!useApi()) return YouTubeWeb.resolve(s);
        JSONArray a = api("channels?part=id&forHandle=" + Http.enc(s)).optJSONArray("items");
        if (a == null || a.length() == 0) throw new IOException("No YouTube channel called " + s);
        return J.str(a.optJSONObject(0), "id");
    }

    /** The public subscriptions of any YouTube account (only when that account has made them public). */
    List<Store.Followed> publicFollows(String handle) throws IOException {
        String id = resolve(handle);
        try {
            return subscriptions("channelId=" + Http.enc(id));
        } catch (Http.HttpError e) {
            if (e.code == 403) throw new IOException("This account's subscriptions are private. On YouTube: Settings → Privacy → turn off \"Keep all my subscriptions private\".");
            throw e;
        }
    }

    private List<Store.Followed> subscriptions(String who) throws IOException {
        List<Store.Followed> out = new ArrayList<>();
        String page = "";
        for (int i = 0; i < 20; i++) {
            JSONObject o = api("subscriptions?part=snippet&" + who + "&maxResults=50&order=alphabetical" + (page.isEmpty() ? "" : "&pageToken=" + Http.enc(page)));
            JSONArray a = o.optJSONArray("items");
            if (a != null) for (int k = 0; k < a.length(); k++) {
                JSONObject sn = a.optJSONObject(k).optJSONObject("snippet");
                JSONObject rid = sn == null ? null : sn.optJSONObject("resourceId");
                if (rid == null) continue;
                Store.Followed f = new Store.Followed();
                f.service = Service.YOUTUBE;
                f.id = J.str(rid, "channelId");
                f.name = J.str(sn, "title");
                JSONObject t = sn.optJSONObject("thumbnails");
                JSONObject d = t == null ? null : t.optJSONObject("default");
                f.avatar = d == null ? "" : J.str(d, "url");
                out.add(f);
            }
            page = J.str(o, "nextPageToken");
            if (page.isEmpty()) break;
        }
        return out;
    }
}
