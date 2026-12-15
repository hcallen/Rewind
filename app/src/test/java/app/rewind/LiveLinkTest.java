package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

/** A Rumble link to what's on now opens live (with chat), not as a recording. */
public class LiveLinkTest {
    @Test public void aRumbleLinkToTheCurrentStreamIsLive() {
        Channel ch = new Channel();
        ch.service = Service.RUMBLE;
        ch.live = true;
        ch.liveVideoId = "v7demo1-a-demo-stream";
        assertTrue(RumbleProvider.isOn(ch, "v7demo1-a-demo-stream.html"));
        assertTrue(RumbleProvider.isOn(ch, "v7demo1"));
        assertFalse(RumbleProvider.isOn(ch, "v7demo2-an-older-one"));
        ch.live = false;
        assertFalse(RumbleProvider.isOn(ch, "v7demo1"));
        ch.live = true;
        ch.liveVideoId = "";
        assertFalse(RumbleProvider.isOn(ch, ""));
    }

    /** A Twitch past stream's link (as the phone page gets it, without https:// and www.) names that video. */
    @Test public void aTwitchPastStreamLinkIsAVideo() {
        java.util.regex.Matcher m = TwitchProvider.VIDEO_LINK.matcher("twitch.tv/videos/2956848809?t=1h2m3s");
        assertTrue(m.find());
        assertEquals("2956848809", m.group(1));
        m = TwitchProvider.VIDEO_LINK.matcher("twitch.tv/demochannel/video/123456");
        assertTrue(m.find());
        assertEquals("123456", m.group(1));
        assertFalse(TwitchProvider.VIDEO_LINK.matcher("twitch.tv/demochannel").find());
        assertFalse(TwitchProvider.VIDEO_LINK.matcher("twitch.tv/videos").find());
    }
}
