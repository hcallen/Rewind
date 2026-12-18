package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

public class WebPollTest {
    @Test public void panesStartingTogetherSpreadOutAndRecoverFromLateTicks() {
        assertEquals(1000, WebStream.pollDelay(178, 0, 1));
        java.util.Set<Long> ticks = new java.util.TreeSet<>();
        for (int pane = 0; pane < 4; pane++) {
            long delay = WebStream.pollDelay(100, pane, 4);
            assertTrue(delay >= 500 && delay < 1500);
            assertTrue(ticks.add(delay));
            long scheduled = 100 + delay;
            assertEquals(1000, WebStream.pollDelay(scheduled, pane, 4));
            assertEquals(920, WebStream.pollDelay(scheduled + 80, pane, 4));
        }
        assertEquals(java.util.Arrays.asList(650L, 900L, 1150L, 1400L), new java.util.ArrayList<>(ticks));
    }

    @Test public void unchangedVolumeIsSentOnlyOncePerPageAndPhoneChangesReachTheNextPoll() {
        EvenVolume.Page page = new EvenVolume.Page();
        assertTrue(page.syncJs(false).contains("sync(false)"));
        assertEquals("", page.syncJs(false));
        assertTrue(page.syncJs(true).contains("sync(true)"));
        assertEquals("", page.syncJs(true));
        page.reset();
        assertTrue(page.syncJs(true).contains("sync(true)"));
        assertTrue(page.syncJs(false).contains("sync(false)"));
    }

    @Test public void restoredSettingsAndReplacementPagesInvalidateTheRightState() throws Exception {
        String mv = Sources.main("MultiView.java");
        assertTrue(mv.contains("if (key == null || \"evenVolume\".equals(key)) store.evenVolume();"));
        String player = Sources.main("WebStream.java");
        String finish = Sources.method(player, "public void onPageFinished(WebView view, String url)");
        assertTrue(finish.contains("volumePage.reset();"));
        assertTrue(player.contains("volumePage.syncJs(EvenVolume.on)"));
        assertTrue(Sources.method(Sources.main("Store.java"), "void setEvenVolume(boolean on)").contains("EvenVolume.on = on;"));
    }
}
