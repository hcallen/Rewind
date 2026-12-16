package app.rewind;

import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vaughn Live, read from VaughnSoft's public stream API (api.vaughnsoft.net, documented at
 * developer.vaughnsoft.com). It looks channels up by name: there is no directory or search, and no past
 * streams. Live streams play in vaughn.live's own page; chat comes from Vaughn's chat server as a guest.
 * Channel id = login = the channel name in lower case.
 */
final class VaughnProvider extends Provider {
    static final String SITE = "https://vaughn.live";
    private static final String API = "https://api.vaughnsoft.net/v1/stream/vl/";
    private static final Pattern ENTITY = Pattern.compile(" ?#(\\d{2,3}) ?");

    @Override
    Service service() {
        return Service.VAUGHN;
    }

    /** Who's live, kept for a minute; one fetch at a time (it opens Vaughn's page and asks about every channel on it). */
    private static final Cached<List<Channel>> LIVE = new Cached<>(60_000);

    /** Live streams about what was typed: its name or title mentions it (and the channel of that exact name). */
    @Override
    List<Channel> liveInCategory(String q) throws IOException {
        String want = q.trim().toLowerCase(java.util.Locale.ROOT);
        List<Channel> out = new ArrayList<>();
        if (want.isEmpty()) return out;
        for (Channel c : liveNow()) {
            if (c.id.toLowerCase(java.util.Locale.ROOT).contains(want) || c.liveTitle.toLowerCase(java.util.Locale.ROOT).contains(want)) out.add(c);
        }
        if (want.matches("\\w{2,40}")) {
            boolean have = false;
            for (Channel c : out) have |= c.id.equalsIgnoreCase(want);
            if (!have) {
                try {
                    Channel c = channel(want);
                    if (c.live) out.add(0, c);
                } catch (IOException ignored) { // no such channel
                }
            }
        }
        return out;
    }

    /** Who's live: the channels Vaughn's own pages list, each checked with the API; the most watched first. */
    @Override
    List<Channel> liveNow() throws IOException {
        return new ArrayList<>(LIVE.get(this::fetchLive));
    }

    private List<Channel> fetchLive() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>(VaughnWeb.channelNames(SITE + "/", 20_000));
        List<Channel> out = new ArrayList<>();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            List<java.util.concurrent.Future<Channel>> fs = new ArrayList<>();
            int n = 0;
            for (String name : names) {
                if (n++ >= 120) break;
                fs.add(pool.submit(() -> load(name, true)));
            }
            for (java.util.concurrent.Future<Channel> f : fs) {
                try {
                    Channel c = f.get(20, java.util.concurrent.TimeUnit.SECONDS);
                    if (c != null && c.live) out.add(c);
                } catch (Exception ignored) {
                }
            }
        } finally {
            pool.shutdownNow();
        }
        java.util.Collections.sort(out, (x, y) -> Long.compare(y.viewers, x.viewers));
        return out;
    }

    /** Vaughn's live playlists (the same ones its site plays). */
    private static final String HLS = "https://gateway33.vaughnsoft.net/vl/";

    private static final Pattern SITE_LINK = Pattern.compile("(?i)^(https?://)?(www\\.)?(vaughn\\.live|vaughnlive\\.tv)/");

    /** A name Vaughn accepts, from a name, "@name" or a vaughn.live link: in lower case. */
    static String clean(String name) {
        String n = J.linkName(name, SITE_LINK, "/?#");
        return (n.startsWith("@") ? n.substring(1) : n).toLowerCase(Locale.ROOT);
    }

    @Override
    Channel channel(String id) throws IOException {
        return load(id, false);
    }

    /** The channel; with {@code skipMature}, null for one Vaughn marks as for adults. */
    private Channel load(String id, boolean skipMature) throws IOException {
        String name = clean(id);
        if (!name.matches("\\w{1,40}")) throw new IOException("Not a Vaughn channel name");
        JSONObject o = Http.getJsonObject(API + name);
        // An unknown name still answers, with nothing filled in.
        if (o.optInt("status") != 200 || o.isNull("pageviews")) throw new IOException("Channel not found on Vaughn");
        if (skipMature && o.optBoolean("is_mature")) return null;
        Channel c = new Channel();
        c.service = Service.VAUGHN;
        c.id = name;
        c.login = name;
        c.name = name;
        c.avatar = J.str(o, "profile_img");
        c.followers = J.parseLong(o.opt("followers"));
        c.bio = text(J.str(o, "about_msg"));
        c.hasPastStreams = false;
        c.live = o.optBoolean("live");
        if (c.live) {
            c.viewers = J.parseLong(o.opt("viewers"));
            c.liveTitle = text(J.str(o, "status_msg"));
            long since = J.parseLong(o.opt("lastlive"));
            if (since > 0) c.liveStartedAt = since * 1000;
            c.liveVideoId = name;
            c.liveThumb = c.avatar; // Vaughn's own previews aren't public: the channel's picture stands in
            c.playUrl = HLS + name + ".m3u8"; // played in the app's own player
        }
        return c;
    }

    /**
     * Vaughn's titles and about text: base64, with some characters written as " #039 " (an apostrophe).
     * "0" means none.
     */
    static String text(String b64) {
        if (b64 == null || b64.isEmpty() || b64.equals("0")) return "";
        String s;
        try {
            s = new String(android.util.Base64.decode(b64.replace("\\/", "/"), android.util.Base64.DEFAULT), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
        if (s.equals("0")) return "";
        Matcher m = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            int code = m.group(1).length() > 6 ? -1 : Integer.parseInt(m.group(1));
            String ch = code >= 32 && code < 127 ? String.valueOf((char) code) : m.group();
            m.appendReplacement(out, Matcher.quoteReplacement(ch));
        }
        m.appendTail(out);
        return J.html(out.toString()).replaceAll("\\s+", " ").trim();
    }

    @Override
    List<Video> videos(Channel c) {
        return new ArrayList<>(); // Vaughn keeps no past streams
    }

    /** The channel of that exact name, then live channels whose names contain it. */
    @Override
    List<Channel> search(String q) throws IOException {
        List<Channel> out = new ArrayList<>();
        String name = clean(q);
        if (!name.matches("[\\w ]{2,40}")) return out;
        if (name.matches("\\w{2,40}")) {
            try {
                out.add(channel(name));
            } catch (IOException ignored) {
            }
        }
        String want = name.replace(" ", "");
        for (Channel c : liveNow()) {
            if (out.size() >= 20) break;
            if (c.id.contains(want) && !c.id.equals(name)) out.add(c);
        }
        return out;
    }

    /** Where this channel's chat server is (chat-ws-….vaughnsoft.net). */
    static String chatServer(String name) throws IOException {
        String s = J.str(Http.getJsonObject(API + clean(name)), "chat_server");
        if (!s.matches("[\\w.-]+\\.vaughnsoft\\.net")) throw new IOException("No chat server");
        return s;
    }
}
