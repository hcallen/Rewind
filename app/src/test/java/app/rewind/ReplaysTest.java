package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Streams that don't save replays (Kick recordings off, YouTube rewinding off, or further back than YouTube keeps):
 * your place and the start are greyed out and say "Replay not available"; watching live still works.
 */
public class ReplaysTest {
    private static final long H = 3_600_000L;
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void notSavedMeansNoReplay() {
        assertFalse(Replays.reachable(Service.KICK, false, NOW - 2 * H, 30 * 60_000L, NOW));
        assertTrue(Replays.reachable(Service.KICK, true, NOW - 2 * H, 30 * 60_000L, NOW));
        assertTrue(Replays.reachable(Service.KICK, null, NOW - 2 * H, 0, NOW)); // can't tell: tried
        assertFalse(Replays.reachable(Service.YOUTUBE, false, NOW - H, 0, NOW)); // rewinding off, even for a short one
    }

    /** YouTube keeps only the last 12 hours of a longer stream (real case: Lofi Girl, live since 3 Nov, ~1,004 h). */
    @Test
    public void youTubeKeepsTheLastTwelveHours() {
        long started = NOW - 1004 * H;
        assertTrue(Replays.reachable(Service.YOUTUBE, true, started, 998 * H, NOW)); // 6 h behind live: still there
        assertFalse(Replays.reachable(Service.YOUTUBE, true, started, 0, NOW)); // the start, 1,004 h back: gone
        assertFalse(Replays.reachable(Service.YOUTUBE, true, started, 990 * H, NOW)); // 14 h back
        assertTrue(Replays.reachable(Service.YOUTUBE, true, NOW - 11 * H, 0, NOW)); // a stream under 12 h: from the start
        assertTrue(Replays.reachable(Service.YOUTUBE, null, 0, 0, NOW)); // start unknown: tried
        assertTrue(Replays.reachable(Service.YOUTUBE, null, started, 0, NOW)); // not live now (ended since): its recording plays whole
        // Other sites keep the whole stream
        assertTrue(Replays.reachable(Service.TWITCH, true, started, 0, NOW));
        assertTrue(Replays.reachable(Service.RUMBLE, null, started, 0, NOW));
    }

    /** Read off the live watch page (real pages, 2026-12-15: Lofi Girl's on, NASA's off). */
    @Test
    public void youTubeSaysWhetherItRewinds() {
        assertEquals(Boolean.TRUE, YouTubeWeb.dvrIn("{\"isLiveContent\":true,\"isLiveDvrEnabled\":true,\"liveChunkReadahead\":3,\"isLiveNow\":true}"));
        assertEquals(Boolean.FALSE, YouTubeWeb.dvrIn("{\"isLiveDvrEnabled\":false,\"isLowLatencyLiveStream\":false,\"isLiveNow\":true}"));
        assertNull(YouTubeWeb.dvrIn("{\"isLiveDvrEnabled\":false,\"isLiveNow\":false}")); // ended since: not a live stream's limit
        assertNull(YouTubeWeb.dvrIn("{\"isLiveContent\":true}")); // a page that doesn't say
    }

    /** Greyed out where you choose your place or the start; watching live untouched; the same message everywhere. */
    @Test
    public void choicesGreyOutAndSaySo() throws Exception {
        String ui = DriftTest.src("Ui.java");
        assertTrue(ui.contains("rows.add(new Sheet.Row(\"🔴  Watch live\", \"Where the stream is now\", live, false));"));
        assertTrue(ui.contains("rows.add(replayRow(resumeRow(a, v, p, null), off[0]));"));
        assertTrue(ui.contains("rows.add(replayRow(startOverRow(a, v, null), off[1]));"));
        assertTrue(ui.contains("if (p != null && p.resumable()) rows.add(replayRow(resumeRow(a, v, p, null), off[0]));")); // a card's options too
        assertEquals(2, ui.split("checkReplay\\(s, v, ", -1).length - 1);
        assertTrue(ui.contains("final Video v = Replays.recording(c, 0);"));
        assertTrue(DriftTest.src("LiveScrub.java").contains("final Video v = Replays.recording(ch, at);"));
        String sheet = DriftTest.src("Sheet.java");
        assertTrue(sheet.contains("if (r.off != null) {\n            Ui.notice(a, I18n.t(r.off));\n            return;\n        }"));
        assertTrue(sheet.contains("if (r.off != null) for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).setAlpha(0.4f);"));
        assertEquals("Replay not available", Replays.NOT_AVAILABLE);
        assertFalse(ui.contains("recording isn't available") || DriftTest.src("LiveScrub.java").contains("recording isn't available"));
    }
}
