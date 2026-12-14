package app.rewind;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BitChute, read from the public API its own site uses (api.bitchute.com, plain JSON requests, no sign-in).
 * Who's live comes from one list of every stream on now; a live stream plays from the HLS address on its
 * public embed page, and past videos from their MP4 files (looked up when played). BitChute has no live chat.
 * Channel id = BitChute's channel id; login = its short name (url slug) when known.
 */
final class BitChuteProvider extends Provider {
    static final String SITE = "https://www.bitchute.com";
    private static final String API = "https://api.bitchute.com/api/beta";
    private static final String LIVE = "https://api.bitchute.com/api/beta9/cache/livestreams";
    private static final Pattern EMBED_HLS = Pattern.compile("media_url\\s*=\\s*'(https://[^'\\s]+)'");
    private static final Pattern ID = Pattern.compile("[\\w-]{1,64}");

    @Override
    Service service() {
        return Service.BITCHUTE;
    }

    private static JSONObject post(String path, JSONObject body) throws IOException {
        return Http.postJson(API + path, body);
    }

    // ---------------- live ----------------

    private static List<Channel> liveCache;
    private static long liveAt;
    /** One fetch at a time: the home screen and Search asking together share one list and one round of checks. */
    private static final Object FETCH = new Object();

    /** Everything live on BitChute now (one request, kept for a minute); the most watched first. */
    @Override
    List<Channel> liveNow() throws IOException {
        synchronized (FETCH) {
            synchronized (BitChuteProvider.class) {
                if (liveCache != null && System.currentTimeMillis() - liveAt < 60_000) return new ArrayList<>(liveCache);
            }
            return fetchLive();
        }
    }

    private static List<Channel> fetchLive() throws IOException {
        List<Channel> out = new ArrayList<>();
        JSONArray vs = Http.postJson(LIVE, new JSONObject()).optJSONArray("videos");
        for (int i = 0; vs != null && i < vs.length(); i++) {
            JSONObject v = vs.optJSONObject(i);
            if (v == null || !forEveryone(v)) continue;
            JSONObject ch = v.optJSONObject("channel");
            if (ch == null || !ID.matcher(J.str(ch, "channel_id")).matches()) continue;
            Channel c = new Channel();
            c.service = Service.BITCHUTE;
            c.id = J.str(ch, "channel_id");
            c.login = c.id;
            c.name = J.first(J.str(ch, "channel_name"), c.id);
            c.avatar = J.str(ch, "thumbnail_url");
            markLive(c, v);
            out.add(c);
            if (out.size() >= 40) break;
        }
        out = sending(out);
        java.util.Collections.sort(out, (x, y) -> Long.compare(y.viewers, x.viewers));
        synchronized (BitChuteProvider.class) {
            liveCache = out;
            liveAt = System.currentTimeMillis();
        }
        return new ArrayList<>(out);
    }

    /**
     * Only the streams actually sending video: BitChute's list also has some that are "live" with nothing to
     * play (its own player can't play them either). Checked a few at a time; each keeps its playlist address.
     */
    private static List<Channel> sending(List<Channel> listed) {
        List<Channel> out = new ArrayList<>();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            List<java.util.concurrent.Future<String>> fs = new ArrayList<>();
            for (Channel c : listed) fs.add(pool.submit(() -> liveUrl(c.liveVideoId)));
            long until = System.currentTimeMillis() + 15_000;
            for (int i = 0; i < listed.size(); i++) {
                try {
                    String u = fs.get(i).get(Math.max(1, until - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS);
                    listed.get(i).playUrl = u;
                    out.add(listed.get(i));
                } catch (Exception ignored) { // nothing to play, or too slow to tell: left out
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return out;
    }

    /** Not marked by BitChute as only for adults or as shocking. */
    private static boolean forEveryone(JSONObject o) {
        String s = J.str(o, "sensitivity_id");
        return s.isEmpty() || s.equals("normal");
    }

    private static void markLive(Channel c, JSONObject v) {
        c.live = true;
        c.liveTitle = J.html(J.str(v, "video_name")).trim();
        c.liveVideoId = J.str(v, "video_id");
        c.liveThumb = J.first(J.str(v, "thumbnail_url"), c.avatar);
        c.viewers = J.parseLong(v.opt("view_count"));
    }

    /** The channel's stream on now, from the live list; null when it's offline. */
    private Channel liveOf(String channelId) {
        try {
            for (Channel c : liveNow()) if (c.id.equals(channelId)) return c;
        } catch (IOException ignored) { // no list: shown as offline
        }
        return null;
    }

    /** Live streams whose title or channel name mentions what was typed. */
    @Override
    List<Channel> liveInCategory(String q) throws IOException {
        String want = q.trim().toLowerCase(Locale.ROOT);
        List<Channel> out = new ArrayList<>();
        if (want.isEmpty()) return out;
        for (Channel c : liveNow()) {
            if (c.name.toLowerCase(Locale.ROOT).contains(want) || c.liveTitle.toLowerCase(Locale.ROOT).contains(want)) out.add(c);
        }
        return out;
    }

    /** The live stream's HLS playlist, from its public embed page (the same one BitChute's player plays). */
    static String liveUrl(String videoId) throws IOException {
        if (!ID.matcher(videoId).matches()) throw new IOException("Not a BitChute video");
        String hls = playlist(Http.getString(SITE + "/embed/" + videoId + "/", null));
        if (hls.isEmpty()) throw new IOException("BitChute didn't give the stream's address");
        String u = hls.replaceFirst("^(https://[^/]+)/+", "$1/"); // some pages write "…com//id/…"
        // A stream listed as live but sending nothing has no playlist yet: treated as offline, not as an error.
        Http.getSmall(u, 64 * 1024, 8000);
        return u;
    }

    /** The playlist's address on an embed page, or "". */
    static String playlist(String page) {
        Matcher m = EMBED_HLS.matcher(page);
        while (m.find()) if (m.group(1).contains(".m3u8")) return m.group(1);
        return "";
    }

    // ---------------- channels ----------------

    /** "omegon", a channel id, or a bitchute.com/channel/… link. */
    static String clean(String s) {
        return s == null ? "" : J.before(s.trim().replaceFirst("(?i)^(https?://)?([a-z]+\\.)?bitchute\\.com/channel/", ""), "/?#")
                .replaceFirst("^@", "");
    }

    @Override
    Channel channel(String id) throws IOException {
        String want = clean(id);
        if (!ID.matcher(want).matches()) throw new IOException("Not a BitChute channel");
        JSONObject o;
        try {
            o = post("/channel", new JSONObject().put("channel_id", want));
        } catch (JSONException e) {
            throw new IOException(e);
        }
        if (J.str(o, "channel_id").isEmpty()) throw new IOException("Channel not found on BitChute");
        Channel c = new Channel();
        c.service = Service.BITCHUTE;
        c.id = J.str(o, "channel_id");
        c.login = J.first(J.str(o, "url_slug"), c.id);
        c.name = J.first(J.str(o, "channel_name"), c.login);
        c.avatar = J.str(o, "thumbnail_url");
        c.bio = J.html(J.str(o, "description")).replaceAll("\\s+", " ").trim();
        c.followers = J.parseLong(o.opt("subscriber_count"));
        Channel l = liveOf(c.id);
        if (l != null) {
            c.live = true;
            c.liveTitle = l.liveTitle;
            c.liveVideoId = l.liveVideoId;
            c.liveThumb = l.liveThumb;
            c.viewers = l.viewers;
            try {
                c.playUrl = liveUrl(c.liveVideoId);
            } catch (IOException ignored) { // listed as live but not sending video: shown as offline
                c.live = false;
            }
        }
        return c;
    }

    /** Live status for followed channels from the one live list: no request per channel. */
    @Override
    List<Channel> refresh(List<Store.Followed> list) throws IOException {
        Map<String, Channel> live = new HashMap<>();
        for (Channel c : liveNow()) live.put(c.id, c);
        List<Channel> out = new ArrayList<>(); // offline ones too, so their names and pictures stay current
        for (Store.Followed f : list) {
            Channel l = live.get(f.id);
            Channel c = new Channel();
            c.service = Service.BITCHUTE;
            c.id = f.id;
            c.login = f.id;
            c.name = l != null ? l.name : J.first(f.name, f.id);
            c.avatar = l != null && !l.avatar.isEmpty() ? l.avatar : f.avatar;
            if (l != null) {
                c.live = true;
                c.liveTitle = l.liveTitle;
                c.liveVideoId = l.liveVideoId;
                c.liveThumb = l.liveThumb;
                c.viewers = l.viewers;
                c.playUrl = l.playUrl;
            }
            out.add(c);
        }
        return out;
    }

    @Override
    List<Channel> search(String q) throws IOException {
        List<Channel> out = new ArrayList<>();
        String want = q.trim();
        if (want.length() < 2) return out;
        JSONArray chs;
        try {
            chs = post("/search/channels", new JSONObject().put("query", want).put("offset", 0).put("limit", 20)
                    .put("sensitivity_id", "normal")).optJSONArray("channels");
        } catch (JSONException e) {
            throw new IOException(e);
        }
        Map<String, Channel> live = new HashMap<>();
        try {
            for (Channel c : liveNow()) live.put(c.id, c);
        } catch (IOException ignored) {
        }
        for (int i = 0; chs != null && i < chs.length(); i++) {
            JSONObject o = chs.optJSONObject(i);
            if (o == null || !forEveryone(o) || J.str(o, "channel_id").isEmpty()) continue;
            Channel c = new Channel();
            c.service = Service.BITCHUTE;
            c.id = J.str(o, "channel_id");
            c.login = c.id;
            c.name = J.first(J.str(o, "channel_name"), c.id);
            c.avatar = J.str(o, "thumbnail_url");
            c.bio = J.html(J.str(o, "description")).replaceAll("\\s+", " ").trim();
            c.followers = J.parseLong(o.opt("subscriber_count"));
            Channel l = live.get(c.id);
            if (l != null) {
                c.live = true;
                c.liveTitle = l.liveTitle;
                c.liveVideoId = l.liveVideoId;
                c.liveThumb = l.liveThumb;
                c.viewers = l.viewers;
            }
            out.add(c);
        }
        return out;
    }

    // ---------------- past videos ----------------

    /** The channel's videos, newest first. Each one's file is looked up when it's played ({@link #mediaUrl}). */
    @Override
    List<Video> videos(Channel ch) throws IOException {
        List<Video> out = new ArrayList<>();
        JSONArray vs;
        try {
            vs = post("/channel/videos", new JSONObject().put("channel_id", ch.id).put("offset", 0).put("limit", 40))
                    .optJSONArray("videos");
        } catch (JSONException e) {
            throw new IOException(e);
        }
        for (int i = 0; vs != null && i < vs.length(); i++) {
            JSONObject o = vs.optJSONObject(i);
            if (o == null || !forEveryone(o) || !"published".equals(J.str(o, "state_id"))) continue;
            Video v = new Video();
            v.service = Service.BITCHUTE;
            v.id = J.str(o, "video_id");
            if (!ID.matcher(v.id).matches()) continue;
            v.title = J.html(J.str(o, "video_name")).trim();
            v.startedAt = J.utc(J.str(o, "date_published"));
            v.durationMs = clock(J.str(o, "duration"));
            v.thumb = J.str(o, "thumbnail_url");
            v.channelId = ch.id;
            v.channelLogin = J.first(ch.login, ch.id);
            v.channelName = ch.name;
            v.avatar = ch.avatar;
            out.add(v);
        }
        return out;
    }

    /** "1:02:03" or "14:49" → ms. */
    static long clock(String s) {
        if (s == null || !s.matches("\\d{1,4}(:\\d{1,2}){1,2}")) return 0;
        long ms = 0;
        for (String p : s.split(":")) ms = ms * 60 + Long.parseLong(p);
        return ms * 1000;
    }

    /** A past video's file. */
    static String mediaUrl(String videoId) throws IOException {
        if (!ID.matcher(videoId).matches()) throw new IOException("Not a BitChute video");
        String u;
        try {
            u = J.str(post("/video/media", new JSONObject().put("video_id", videoId)), "media_url");
        } catch (JSONException e) {
            throw new IOException(e);
        }
        if (!u.startsWith("https://")) throw new IOException("BitChute didn't give the video's address");
        return u;
    }

    /** What a bitchute.com/video/ID link is: the channel if that video is on live now, else the video. */
    Object open(String videoId) throws IOException {
        if (!ID.matcher(videoId).matches()) throw new IOException("Not a BitChute video");
        JSONObject o;
        try {
            o = post("/video", new JSONObject().put("video_id", videoId));
        } catch (JSONException e) {
            throw new IOException(e);
        }
        JSONObject ch = o.optJSONObject("channel");
        if (ch == null || J.str(o, "video_id").isEmpty()) throw new IOException("Video not found on BitChute");
        if (!forEveryone(o)) throw new IOException("BitChute marks that video as not for everyone");
        if ("live".equals(J.str(o, "state_id"))) return channel(J.str(ch, "channel_id"));
        Video v = new Video();
        v.service = Service.BITCHUTE;
        v.id = J.str(o, "video_id");
        v.title = J.html(J.str(o, "video_name")).trim();
        v.startedAt = J.utc(J.str(o, "date_published"));
        v.durationMs = clock(J.str(o, "duration"));
        v.thumb = J.str(o, "thumbnail_url");
        v.channelId = J.str(ch, "channel_id");
        v.channelLogin = v.channelId;
        v.channelName = J.first(J.str(ch, "channel_name"), v.channelId);
        v.avatar = J.str(ch, "thumbnail_url");
        return v;
    }

    /** A video's page, for links ("/video/ID/"). */
    static String videoLink(String id) {
        return SITE + "/video/" + id + "/";
    }
}
