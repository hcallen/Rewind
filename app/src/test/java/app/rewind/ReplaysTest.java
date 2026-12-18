package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Streams that don't save replays (Kick recordings off, YouTube rewinding off, or further back than YouTube keeps):
 * only reachable positions are offered. Watching live still works.
 */
public class ReplaysTest {
    private static final long H = 3_600_000L;
    private static final long NOW = 1_800_000_000_000L;

    @Test public void kickRecordingUsesSingleMetadataLookupAndCacheWriter() throws Exception {
        String replay = Sources.main("Replays");
        String recording = Sources.method(replay, "    static Video recording(");
        assertTrue("Provider resolves the recording and channel together when the numeric id is missing",
                recording.contains("c.numericId != 0"));
        String check = Sources.method(replay, "    static Boolean saved(Service");
        assertFalse("Channel lookup already records the policy", check.contains("rememberKick("));
        String channel = Sources.method(Sources.main("KickProvider"), "    Channel channel(");
        assertTrue("Only cache a second alias when it differs", channel.contains("!c.login.equalsIgnoreCase(slug)"));
    }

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

    @Test
    public void liveMenusGreyOutUnreachableOptionsAndKeepPastPlayback() {
        Video v = new Video();
        v.live = true;
        v.service = Service.YOUTUBE;
        Store.Progress p = new Store.Progress();
        p.positionMs = 3 * H;
        p.durationMs = 4 * H;
        java.util.List<Sheet.Row> rows = new java.util.ArrayList<>();
        boolean[] watched = {false};
        Runnable live = () -> watched[0] = true;
        // DVR off even when the channel listing omitted the start time: popup stays with unavailable options greyed out.
        Ui.replayRows(rows, null, v, p, false, NOW, live);
        assertEquals(3, rows.size());
        assertNull(rows.get(0).off);
        rows.get(0).action.run();
        assertTrue(watched[0]);
        assertEquals("▶  Resume", rows.get(1).title);
        assertEquals(Replays.NOT_AVAILABLE, rows.get(1).off);
        assertEquals("⏮  Watch from the start", rows.get(2).title);
        assertEquals(Replays.NOT_AVAILABLE, rows.get(2).off);
        rows.clear();
        // 14 h YouTube live stream with DVR on: Resume (3 h in) enabled, Start (0) greyed out.
        v.startedAt = NOW - 14 * H;
        Ui.replayRows(rows, null, v, p, true, NOW, live);
        assertEquals(3, rows.size());
        assertNull(rows.get(0).off);
        assertEquals("▶  Resume", rows.get(1).title);
        assertNull(rows.get(1).off);
        assertEquals("⏮  Watch from the start", rows.get(2).title);
        assertEquals(Replays.NOT_AVAILABLE, rows.get(2).off);
        rows.clear();
        // Kick VOD off: Watch live enabled, Resume and Watch from the start greyed out.
        v.service = Service.KICK;
        Ui.replayRows(rows, null, v, p, false, NOW, live);
        assertEquals(3, rows.size());
        assertNull(rows.get(0).off);
        assertEquals(Replays.NOT_AVAILABLE, rows.get(1).off);
        assertEquals(Replays.NOT_AVAILABLE, rows.get(2).off);
        rows.clear();
        // Past recording: both enabled regardless of live replay flag.
        v.live = false;
        Ui.replayRows(rows, null, v, p, false, NOW, live);
        assertEquals(2, rows.size());
        assertEquals("▶  Resume", rows.get(0).title);
        assertNull(rows.get(0).off);
        assertEquals("⏮  Start from the beginning", rows.get(1).title);
        assertNull(rows.get(1).off);
    }

    @Test
    public void nonContinuableLiveStreamsHideTileProgressBarAndBadge() {
        Video v = new Video();
        v.service = Service.YOUTUBE;
        v.live = true;
        v.startedAt = NOW - 14 * H;
        Store.Progress p = new Store.Progress();
        p.live = true;
        p.positionMs = H; // 13 h behind live -> outside 12 h window
        p.durationMs = 14 * H;
        // DVR off -> no progress bar
        assertEquals(0f, Ui.tileProgress(v, p, false, NOW), 0f);
        // DVR on, spot > 12 h behind -> no progress bar
        assertEquals(0f, Ui.tileProgress(v, p, true, NOW), 0f);
        // DVR on, spot 3 h in (11 h behind) -> shows progress bar
        p.positionMs = 3 * H;
        assertTrue(Ui.tileProgress(v, p, true, NOW) > 0f);
        // Service without live recordings (Odysee) -> no progress bar or badge
        v.service = Service.ODYSEE;
        assertEquals(0f, Ui.tileProgress(v, p), 0f);
        assertFalse(Ui.tileStarted(v, p));
        // Past stream keeps its progress bar and badge
        v.live = false;
        p.live = false;
        assertTrue(Ui.tileProgress(v, p) > 0f);
        assertTrue(Ui.tileStarted(v, p));
    }

    @Test
    public void nonRewindableLiveChannelsCannotRewindAndMissingStartOpensAsLive() {
        Channel kick = new Channel();
        kick.service = Service.KICK;
        kick.live = true;
        kick.hasPastStreams = false;
        assertFalse(Replays.canRewind(kick));
        kick.hasPastStreams = true;
        assertTrue(Replays.canRewind(kick));
        kick.live = false;
        assertFalse(Replays.canRewind(kick));
        Channel odysee = new Channel();
        odysee.service = Service.ODYSEE;
        odysee.live = true;
        assertFalse(Replays.canRewind(odysee));

        Video yt = new Video();
        yt.service = Service.YOUTUBE;
        yt.live = true;
        yt.startedAt = 0;
        assertTrue(Ui.openAsLiveChannel(yt, true));
        yt.startedAt = NOW - 2 * H;
        assertTrue(Ui.openAsLiveChannel(yt, false));
        assertFalse(Ui.openAsLiveChannel(yt, true));
        assertFalse(Ui.openAsLiveChannel(yt, null));

        // 14 h YouTube live stream with DVR on: start (0) is outside the 12 h window, 3 h in is reachable.
        yt.startedAt = NOW - 14 * H;
        assertFalse(Replays.canPlay(yt, true, 0, NOW));
        assertTrue(Replays.canPlay(yt, true, 3 * H, NOW));

        // YouTube live options wait for a confirmed DVR recording before offering "Watch from the start".
        Channel ytCh = new Channel();
        ytCh.service = Service.YOUTUBE;
        ytCh.live = true;
        ytCh.liveVideoId = "testLiveId";
        assertFalse(Replays.canStart(ytCh, null));
        Video ytRec = new Video();
        ytRec.service = Service.YOUTUBE;
        ytRec.id = "testLiveId";
        ytRec.live = true;
        ytRec.startedAt = System.currentTimeMillis() - H;
        assertTrue(Replays.canStart(ytCh, ytRec));
    }

    @Test
    public void bothMenusCheckBeforeOfferingActions() throws Exception {
        String ui = DriftTest.src("Ui.java");
        for (String method : new String[]{"    static void videoOptions(", "    private static void liveChoices("}) {
            String code = Sources.method(ui, method);
            assertTrue(code.contains("withReplay("));
            assertTrue(code.indexOf("withReplay(") < code.indexOf("replayRows("));
        }
        assertTrue(ui.contains("final Video v = Replays.recording(c, 0);"));
        assertTrue(DriftTest.src("LiveScrub.java").contains("final Video v = Replays.recording(ch, at);"));
        String sheet = DriftTest.src("Sheet.java");
        assertTrue(sheet.contains("if (r.off != null) {\n            Ui.notice(a, I18n.t(r.off));\n            return;\n        }"));
        assertTrue(sheet.contains("if (r.off != null) for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).setAlpha(0.4f);"));
        assertEquals("Replay not available", Replays.NOT_AVAILABLE);
        assertFalse(ui.contains("recording isn't available") || DriftTest.src("LiveScrub.java").contains("recording isn't available"));
    }
}
