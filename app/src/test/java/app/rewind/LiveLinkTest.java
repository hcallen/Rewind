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
}
