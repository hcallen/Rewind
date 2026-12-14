package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

/** A YouTube link's watch page: live ones have to open live. */
public class YouTubePageTest {
    private static final long NOW = 1_800_000_000_000L;

    private static String page(String details, String more) {
        return "<script>var ytInitialPlayerResponse = {\"playabilityStatus\":{\"status\":\"OK\"},\"videoDetails\":{\"videoId\":\"demo\",\"title\":\"A \\\"demo\\\" {stream}\","
                + "\"channelId\":\"UCdemo\",\"author\":\"Demo\"" + details + "},\"microformat\":{" + more + "}};</script>"
                + "{\"videoOwnerRenderer\":{\"thumbnail\":{\"thumbnails\":[{\"url\":\"https://yt3.ggpht.com/demo=s48-c-k\",\"width\":48},{\"url\":\"https://yt3.ggpht.com/demo=s88-c-k\"}]}}}";
    }

    @Test public void aLiveStreamIsLiveFromWhenItStarted() {
        Video v = YouTubeWeb.videoOn(page(",\"lengthSeconds\":\"0\",\"isLive\":true,\"isLiveContent\":true",
                "\"publishDate\":\"2020-01-01\",\"liveBroadcastDetails\":{\"isLiveNow\":true,\"startTimestamp\":\"2027-01-15T07:00:00+00:00\"}"), "demo", NOW);
        assertTrue(v.live);
        assertEquals(1_799_996_400_000L, v.startedAt);
        assertEquals(3_600_000L, v.durationMs);
        assertEquals("A \"demo\" {stream}", v.title);
        assertEquals("UCdemo", v.channelId);
        assertEquals("YOUTUBE:demo", v.key());
        assertEquals("https://yt3.ggpht.com/demo=s176-c-k", v.avatar);
    }

    @Test public void aStreamThatEndedIsAPastVideo() {
        Video v = YouTubeWeb.videoOn(page(",\"lengthSeconds\":\"635\",\"isLiveContent\":true",
                "\"liveBroadcastDetails\":{\"isLiveNow\":false,\"startTimestamp\":\"2027-01-15T07:00:00+00:00\",\"endTimestamp\":\"2027-01-15T07:10:35+00:00\"}"), "demo", NOW);
        assertFalse(v.live);
        assertEquals(635_000L, v.durationMs);
    }

    @Test public void anOrdinaryVideoUsesItsPublishDate() {
        Video v = YouTubeWeb.videoOn(page(",\"lengthSeconds\":\"635\",\"isLiveContent\":false", "\"publishDate\":\"2014-11-10T06:05:55-08:00\""), "demo", NOW);
        assertFalse(v.live);
        assertEquals(1_415_628_355_000L, v.startedAt);
        assertEquals(635_000L, v.durationMs);
    }

    /** What YouTube's mobile site answers now; the caller then asks elsewhere. */
    @Test public void aPageThatSaysNothingIsNoVideo() {
        assertNull(YouTubeWeb.videoOn("", "demo", NOW));
        assertNull(YouTubeWeb.videoOn("<title>Supported browsers</title>", "demo", NOW));
        assertNull(YouTubeWeb.videoOn("\"videoDetails\":{\"title\":", "demo", NOW));
    }
}
