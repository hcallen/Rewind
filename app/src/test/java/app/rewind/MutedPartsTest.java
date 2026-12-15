package app.rewind;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** Twitch past streams' parts muted for copyright: read from Twitch, then placed on the seek bar in Twitch's red. */
public class MutedPartsTest {
    /** Twitch's answer for a video gives muted_segments in seconds: {duration, offset}. */
    @Test
    public void readsTwitchsMutedSegments() throws Exception {
        JSONObject v = new JSONObject("{\"id\":\"1\",\"muted_segments\":[{\"duration\":180,\"offset\":0},"
                + "{\"duration\":30,\"offset\":7200},{\"duration\":0,\"offset\":9000}]}");
        // 0:00 for 3 minutes, 2:00:00 for 30 s; a part with no length is left out
        assertArrayEquals(new long[]{0, 180_000, 7_200_000, 30_000}, TwitchProvider.muted(v));
        // Nothing muted: Twitch sends null (or leaves it out), which is known and empty, not unknown
        assertEquals(0, TwitchProvider.muted(new JSONObject("{\"id\":\"1\",\"muted_segments\":null}")).length);
        assertEquals(0, TwitchProvider.muted(new JSONObject("{\"id\":\"1\"}")).length);
    }

    @Test
    public void placesThemAlongTheBar() {
        long hour = 3_600_000;
        // A 10-hour stream: 0:00 for 3 minutes, 5:00:00 for 6 minutes, one running past the end, one after it
        float[] s = SeekBar.spans(new long[]{0, 180_000, 5 * hour, 360_000, 10 * hour - 60_000, 120_000, 11 * hour, 1000}, 10 * hour);
        assertArrayEquals(new float[]{0f, 0.005f, 0.5f, 0.51f, 59f / 60 / 10 + 0.9f, 1f}, s, 1e-5f);
        assertEquals(0, SeekBar.spans(null, hour).length);
        assertEquals(0, SeekBar.spans(new long[]{0, 1000}, 0).length); // length not known yet
    }

    /** Twitch draws them as rgba(212, 73, 73, 0.5) on its own bar. */
    @Test
    public void inTwitchsRed() {
        int c = SeekBar.MUTED_RED;
        assertEquals(212, (c >> 16) & 0xFF);
        assertEquals(73, (c >> 8) & 0xFF);
        assertEquals(73, c & 0xFF);
        assertEquals(128, (c >>> 24)); // 0.5
    }

    /** Asked of Twitch for past streams that came without them, drawn on the bar, and told once in a toast. */
    @Test
    public void shownOnTheBarWithOneToast() throws Exception {
        String maps = DriftTest.src("SeekMaps.java");
        assertTrue(maps.contains("withMuted();\n        apply();"));
        assertTrue(maps.contains("b.setMuted(video.muted);"));
        assertTrue(maps.contains("if (!mutedTold && video.muted != null && video.muted.length > 0) {\n            mutedTold = true;"));
        assertTrue(maps.contains("I18n.t(\"Portions are muted due to copyright\")"));
        assertTrue(DriftTest.src("TwitchProvider.java").contains("v.muted = muted(o);")); // lists bring them along
        assertTrue(DriftTest.src("Video.java").contains("v.muted = muted;")); // and copies keep them
    }
}
