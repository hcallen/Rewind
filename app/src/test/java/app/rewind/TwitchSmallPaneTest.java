package app.rewind;

import org.junit.Test;

/**
 * Twitch's embedded player doesn't start in a frame under 400x300 CSS px, and a small multi-view pane on a 2x TV is
 * about 200x180: the page is laid out at least that big (scaled down to fit) before the player is made (the real
 * script, run in node).
 */
public class TwitchSmallPaneTest {

    @Test
    public void laidOutBigEnoughBeforeThePlayerStarts() throws Exception {
        for (String html : new String[]{Embed.twitch("somechannel", null, 0, true, 0), Embed.twitch("somechannel", "123", 5000, false, 720)}) {
            String script = html.substring(html.indexOf("<script>") + "<script>".length(), html.lastIndexOf("</script>"));
            EmbedTest.runScript("/twitch-small-pane.js", script);
        }
    }
}
