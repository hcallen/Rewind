package app.rewind;

/**
 * Watches a player's dropped-frame count while quality is Auto: frames dropped faster than {@link #TOO_MANY_PER_S}
 * over {@link #WINDOW_MS} of playing means the TV can't keep up, so it's time for a lower quality. After a change,
 * {@link #SETTLE_MS} pass before it's judged again (the new quality comes in with the next segments).
 */
final class FrameDrops {
    static final long EVERY_MS = 5000, WINDOW_MS = 15_000, SETTLE_MS = 20_000;
    static final double TOO_MANY_PER_S = 4;

    private long dueAt, startAt = -1, startTotal, lastAt, quietUntil;

    /** Time for another look (every {@link #EVERY_MS}). */
    boolean due(long now) {
        if (now < dueAt) return false;
        dueAt = now + EVERY_MS;
        return true;
    }

    /** A look at the count ({@code total} so far, -1 unknown): true when the quality should go down a step. */
    boolean sample(long total, boolean playing, long now) {
        boolean gap = startAt >= 0 && now - lastAt > 3 * EVERY_MS; // paused, hidden or asleep in between
        lastAt = now;
        if (total < 0 || !playing || now < quietUntil) {
            startAt = -1; // count again from the next look
            return false;
        }
        if (startAt < 0 || gap || total < startTotal) { // counting from here (a new player's count starts over)
            startAt = now;
            startTotal = total;
            return false;
        }
        long span = now - startAt;
        if (span < WINDOW_MS) return false;
        double perSecond = (total - startTotal) * 1000.0 / span;
        startAt = now;
        startTotal = total;
        if (perSecond < TOO_MANY_PER_S) return false;
        quietUntil = now + SETTLE_MS;
        startAt = -1;
        return true;
    }

    void reset() {
        startAt = -1;
    }
}
