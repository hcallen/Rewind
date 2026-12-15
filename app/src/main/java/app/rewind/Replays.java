package app.rewind;

/**
 * Whether the part of a live stream already gone by can still be watched: your place in it, or its start. Some
 * streamers don't save their streams (Kick's recordings off, YouTube's rewinding off), and YouTube keeps only the
 * last 12 hours of a longer one. Watching live is never affected.
 */
final class Replays {
    /** How far back YouTube lets you go in a stream longer than this. */
    static final long YOUTUBE_WINDOW_MS = 12 * 3_600_000L;
    /** What a choice that can't work says. */
    static final String NOT_AVAILABLE = "Replay not available";

    private Replays() {
    }

    /**
     * {@code saved}: whether the site keeps this stream to watch back (null: it can't tell, so it's tried). {@code fromMs}
     * into a stream that began at {@code startedAt}, at {@code now}.
     */
    static boolean reachable(Service s, Boolean saved, long startedAt, long fromMs, long now) {
        if (Boolean.FALSE.equals(saved)) return false;
        // YouTube's window only while it's known to be live and rewinding (a stream that has ended plays whole)
        return s != Service.YOUTUBE || saved == null || startedAt <= 0 || now - startedAt - Math.max(0, fromMs) <= YOUTUBE_WINDOW_MS;
    }

    /** Whether the site keeps this live stream to watch back; null when it can't tell (network: not on the main thread). */
    static Boolean saved(Service s, String channel, String videoId) {
        try {
            switch (s) {
                case KICK:
                    return Provider.of(Service.KICK).channel(channel).hasPastStreams;
                case YOUTUBE:
                    return videoId == null || videoId.isEmpty() ? null : YouTubeWeb.liveDvr(videoId);
                default:
                    return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** This live stream's recording to watch from {@code fromMs}, or null when there's none to watch there (network). */
    static Video recording(Channel c, long fromMs) {
        Video v;
        try {
            v = Provider.of(c.service).liveRecording(c);
        } catch (Exception e) {
            return null;
        }
        if (v == null) return null;
        Boolean saved = saved(c.service, J.first(c.login, c.id), v.id);
        return reachable(c.service, saved, v.startedAt, fromMs, System.currentTimeMillis()) ? v : null;
    }
}
