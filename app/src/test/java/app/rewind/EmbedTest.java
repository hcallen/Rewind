package app.rewind;

import org.junit.Test;

import java.io.InputStream;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Run the actual player wrapper offline with a deterministic Twitch player in Node.js. */
public class EmbedTest {
    @Test
    public void twitchSwitching() throws Exception {
        String html = Embed.twitch("first", null, 0, false);
        String script = html.substring(html.indexOf("<script>") + "<script>".length(), html.lastIndexOf("</script>"));
        runScript("/twitch-switch.js", script);
    }

    @Test
    public void youtubeSupport() throws Exception {
        runScript("/youtube-chat.js", LiveChat.YT_READ);
    }

    @Test
    public void twitchAudioClock() throws Exception {
        runScript("/twitch-volume.js", EvenVolume.script(true));
    }

    private void runScript(String path, String script) throws Exception {
        try (InputStream test = getClass().getResourceAsStream(path)) {
            assertNotNull(test);
            Process node = new ProcessBuilder("node", "-", script).redirectErrorStream(true).start();
            try {
                try (java.io.OutputStream input = node.getOutputStream()) {
                    test.transferTo(input);
                }
                assertTrue("Player test timed out", node.waitFor(10, TimeUnit.SECONDS));
                assertEquals(new String(node.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8),
                        0, node.exitValue());
            } finally {
                node.destroyForcibly();
            }
        }
    }
}
