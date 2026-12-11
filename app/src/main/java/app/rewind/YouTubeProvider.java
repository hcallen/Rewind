package app.rewind;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * YouTube: reads public mobile pages and channel feeds ({@link YouTubeWeb}), so it works with no
 * setup or API key. Channel id = "UC…" id; video id = YouTube video id.
 */
final class YouTubeProvider extends Provider {
    private List<Channel> liveCache;
    private long liveCachedAt;

    @Override
    Service service() {
        return Service.YOUTUBE;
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
            if (pageCache.size() > 80) {
                pageCache.clear();
                pageCachedAt.clear();
            }
            pageCache.put(id, p);
            pageCachedAt.put(id, System.currentTimeMillis());
        }
        return p;
    }

    @Override
    List<Channel> liveInCategory(String category) throws IOException {
        if (category == null || category.trim().isEmpty()) return new ArrayList<>();
        List<Channel> out = YouTubeWeb.liveQuery(category.trim());
        for (Channel c : out) c.liveCategory = category.trim();
        return out;
    }

    @Override
    synchronized List<Channel> liveNow() throws IOException {
        if (liveCache != null && System.currentTimeMillis() - liveCachedAt < 20 * 60_000) return new ArrayList<>(liveCache);
        liveCache = YouTubeWeb.liveNow();
        liveCachedAt = System.currentTimeMillis();
        return new ArrayList<>(liveCache);
    }

    @Override
    Channel channel(String id) throws IOException {
        return page(id).channel.copy();
    }

    @Override
    List<Video> videos(Channel ch) throws IOException {
        return new ArrayList<>(page(ch.id).videos);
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
        return YouTubeWeb.search(q);
    }

    /**
     * Checks each channel's small public feed first; only channels with something new in
     * the last three days (or live last time) get their page read to see whether they are live.
     */
    @Override
    List<Channel> refresh(List<Store.Followed> list) {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            long recent = System.currentTimeMillis() - 3 * 86_400_000L;
            Map<String, Future<Long>> feeds = new LinkedHashMap<>();
            for (Store.Followed f : list) if (!seenLive.contains(f.id)) feeds.put(f.id, pool.submit(() -> newestInFeed(f.id)));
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
                        c = fu.get().channel.copy();
                    } catch (Exception ignored) {
                    }
                }
                if (c == null || !c.live) {
                    c = new Channel();
                    c.service = Service.YOUTUBE;
                    c.id = f.id;
                    c.login = f.id;
                }
                String resolvedName = c.name;
                String resolvedAvatar = c.avatar;
                c.name = isChannelId(f.name) && !isChannelId(resolvedName) ? resolvedName : J.first(f.name, resolvedName);
                c.avatar = J.first(f.avatar, resolvedAvatar);
                if ((isChannelId(f.name) && !isChannelId(c.name)) || (f.avatar.isEmpty() && !c.avatar.isEmpty())) {
                    Channel fixed = c;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> new Store(Provider.app).refreshFollowed(fixed));
                }
                out.add(c);
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    /** Feed checks, reused for 10 minutes: home, alerts, search and multi-view all ask every few minutes. */
    private static final Map<String, long[]> feedCache = new java.util.concurrent.ConcurrentHashMap<>();

    private static long newestInFeed(String id) throws IOException {
        long[] hit = feedCache.get(id);
        long now = System.currentTimeMillis();
        if (hit != null && now - hit[1] < 10 * 60_000) return hit[0];
        long newest = YouTubeWeb.newestInFeed(id);
        if (feedCache.size() > 200) {
            feedCache.entrySet().removeIf(e -> now - e.getValue()[1] >= 10 * 60_000);
            if (feedCache.size() > 200) feedCache.clear();
        }
        feedCache.put(id, new long[]{newest, now});
        return newest;
    }

    private static boolean isChannelId(String s) {
        return s == null || s.isEmpty() || s.matches("UC[\\w-]{22}");
    }

    /** Resolves "@handle", a channel link or a UC… id to a channel with its real name and picture. */
    Channel resolveChannel(String input) throws IOException {
        String s = input.trim().replaceFirst("^https?://(www\\.|m\\.)?youtube\\.com/", "");
        if (s.startsWith("channel/")) s = s.substring(8);
        s = s.replaceFirst("[/?].*$", "");
        if (s.matches("UC[\\w-]{22}")) return channel(s);
        if (!s.startsWith("@")) s = "@" + s;
        return YouTubeWeb.resolveChannel(s);
    }

    /** Resolves "@handle", a channel link or a UC… id to a channel id. */
    String resolve(String input) throws IOException {
        return resolveChannel(input).id;
    }
}
