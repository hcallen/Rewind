package app.rewind;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Chat stats in multi-view: every stream's chat is counted, highlighted or not, so each one's stats are ready when it's picked. */
public class MultiStatsTest {
    /** runs(lines, here, counts, several, collecting, panelShown): whether a live chat is read. */
    @Test
    public void everyStreamCountsWithSeveral() {
        // one stream: read for its lines, or for Chat stats while the panel shows
        assertTrue(LiveChat.runs(true, true, true, false, true, false));
        assertTrue(LiveChat.runs(false, true, true, false, true, true));
        assertFalse(LiveChat.runs(false, true, true, false, true, false)); // collecting, panel hidden: not read for it alone
        // several: a stream that isn't highlighted still counts while Chat stats collects, panel shown or not
        assertTrue(LiveChat.runs(false, false, true, true, true, false));
        assertTrue(LiveChat.runs(false, false, true, true, true, true));
        assertTrue(LiveChat.runs(false, true, true, true, true, false)); // the highlighted one too
        assertFalse(LiveChat.runs(false, false, true, true, false, true)); // collecting off: nothing counted
        assertFalse(LiveChat.runs(false, false, false, true, true, true)); // no counter (a stream without Chat stats)
    }

    /** Both players tell their live chat when there are several streams, and count a past stream's replay by the same rule. */
    @Test
    public void wiredInEveryPlayer() throws Exception {
        for (String player : new String[]{"NativeStream.java", "WebStream.java"})
            assertTrue(player, DriftTest.src(player).contains("liveChat.several = this::several;"));
        assertTrue(DriftTest.src("LiveChat.java").contains(
                "boolean on = runs(lines, here, stats != null, several != null && several.getAsBoolean(), store.chatStats(), store.chatStatsPanel());"));
        assertTrue(DriftTest.src("NativeStream.java").contains("|| (chatWanted(false) && chatHere()) || statsCount())) chat.update("));
        assertTrue(DriftTest.src("WebStream.java").contains("(replayRuns() || statsCount())) chat.update("));
        // back from the background: every stream's chat starts again by the same rule, not only the highlighted one's
        assertTrue(DriftTest.src("LiveChat.java").contains("else if (currentChannel != null && currentChannel.live) show(currentChannel, here);"));
        assertTrue(DriftTest.src("StreamView.java").contains(
                "return LiveChat.runs(false, chatHere(), true, several(), store.chatStats(), store.chatStatsPanel());"));
    }
}
