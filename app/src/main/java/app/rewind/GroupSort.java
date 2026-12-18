package app.rewind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A group's display order is independent of the order in which members were added. */
final class GroupSort {
    static final String DEFAULT = "default", OWN = "own", A_TO_Z = "az", OFTEN = "often", LONGEST = "longest";
    static final String RECENT = "recent", DURATION = "duration", VIEWERS = "viewers";
    static final List<String> ALL = Arrays.asList(DEFAULT, OWN, A_TO_Z, RECENT, DURATION, VIEWERS, OFTEN, LONGEST);

    private GroupSort() {
    }

    static String label(String sort) {
        switch (sort) {
            case OWN: return "Custom";
            case A_TO_Z: return "A to Z";
            case RECENT: return "Most recently live";
            case DURATION: return "Longest live";
            case VIEWERS: return "Most viewers";
            case OFTEN: return "Watched most often";
            case LONGEST: return "Watched longest";
            default: return "Live first, then newest";
        }
    }

    static boolean byLive(String sort) {
        return RECENT.equals(sort) || DURATION.equals(sort) || VIEWERS.equals(sort);
    }

    /** Fills a YouTube live channel's start time from cache when available. */
    static void fillStartedAt(Channel c) {
        if (c != null && c.live && c.service == Service.YOUTUBE && c.liveStartedAt <= 0 && !c.liveVideoId.isEmpty()) {
            long started = YouTubeWeb.knownStartedAt(c.liveVideoId);
            if (started > 0) c.liveStartedAt = started;
        }
    }

    /** YouTube channel listings omit the live start. Only fetch it for a time comparison. */
    static boolean needsStart(Channel c, String sort) {
        return (RECENT.equals(sort) || DURATION.equals(sort)) && c.live && c.service == Service.YOUTUBE
                && c.liveStartedAt <= 0 && !c.liveVideoId.isEmpty();
    }

    /** Fetches missing YouTube live start times in parallel, updating the channels in place. */
    static void fetchStarts(java.util.concurrent.Executor io, List<Channel> missing, Runnable onChanged) {
        if (missing.isEmpty()) return;
        io.execute(() -> {
            List<java.util.concurrent.Callable<Long>> tasks = new ArrayList<>();
            for (Channel c : missing) tasks.add(() -> YouTubeWeb.liveStartedAt(c.liveVideoId));
            try {
                List<Long> times = Workers.atOnce(3, tasks);
                App.MAIN.post(() -> {
                    boolean changed = false;
                    for (int i = 0; i < times.size(); i++) {
                        Channel c = missing.get(i);
                        Long time = times.get(i);
                        if (time != null && time > 0 && c.liveStartedAt <= 0) {
                            c.liveStartedAt = time;
                            changed = true;
                        }
                    }
                    if (changed) onChanged.run();
                });
            } catch (java.io.InterruptedIOException cancelled) {
                // Screen closed.
            }
        });
    }

    private static long liveScore(Channel c, String sort, Map<String, List<Video>> videos) {
        if (!c.live) {
            if (!RECENT.equals(sort)) return 0;
            Video past = latest(c, videos);
            return past == null ? 0 : past.startedAt;
        }
        if (VIEWERS.equals(sort)) return c.viewers;
        if (c.liveStartedAt <= 0) return Long.MIN_VALUE;
        return DURATION.equals(sort) ? -c.liveStartedAt : c.liveStartedAt;
    }

    /** A channel's newest past stream that has loaded, or null. */
    static Video latest(Channel c, Map<String, List<Video>> videos) {
        List<Video> past = videos.get(LiveState.key(c));
        return past == null || past.isEmpty() ? null : past.get(0);
    }

    private static java.util.Comparator<Channel> liveOrder(Store store) {
        switch (store.liveSort()) {
            case "newest": return (a, b) -> Long.compare(b.liveStartedAt, a.liveStartedAt);
            case "name": return (a, b) -> a.name.compareToIgnoreCase(b.name);
            default: return (a, b) -> Long.compare(b.viewers, a.viewers);
        }
    }

    static void sortLive(Store store, List<Channel> live) {
        live.sort(liveOrder(store));
    }

    static void order(Store store, List<Channel> members, String sort, Map<String, List<Video>> groupVideos) {
        if (!DEFAULT.equals(sort)) {
            sort(members, sort, groupVideos);
            return;
        }
        if (members.size() < 2) return;
        java.util.Comparator<Channel> live = liveOrder(store);
        // Snapshot recording times once while other channels may still be loading.
        Map<Channel, Long> latest = new HashMap<>();
        for (Channel c : members) if (!c.live) latest.put(c, liveScore(c, RECENT, groupVideos));
        members.sort((a, b) -> {
            if (a.live != b.live) return a.live ? -1 : 1;
            return a.live ? live.compare(a, b) : Long.compare(latest.get(b), latest.get(a));
        });
    }

    /** Input is in membership order. Read each channel's totals once, outside the comparator. */
    static void sort(List<Channel> members, String sort, Map<String, List<Video>> videos) {
        if (members.size() < 2 || DEFAULT.equals(sort) || OWN.equals(sort)) return;
        boolean often = OFTEN.equals(sort);
        Map<Channel, long[]> scores = new HashMap<>();
        if (byLive(sort)) {
            for (Channel c : members) scores.put(c, new long[]{c.live ? 1 : 0, liveScore(c, sort, videos)});
        } else if (often || LONGEST.equals(sort)) {
            for (Channel c : members) scores.put(c, new long[]{often ? Stats.timesWatched(c) : 0, Stats.channel(c)});
        }
        members.sort((a, b) -> {
            if (!scores.isEmpty()) {
                long[] x = scores.get(a), y = scores.get(b);
                int cmp = Long.compare(y[0], x[0]);
                if (cmp == 0) cmp = Long.compare(y[1], x[1]);
                if (cmp != 0) return cmp;
            }
            return a.name.compareToIgnoreCase(b.name);
        });
    }
}
