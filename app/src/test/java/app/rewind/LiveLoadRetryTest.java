package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import java.util.HashSet;
import org.junit.Test;

/**
 * Watch together starts several streams at once: a live stream whose service is slow to answer is asked again,
 * after a moment and then a little longer, before the screen says it couldn't be loaded.
 */
public class LiveLoadRetryTest {
    @Test
    public void askedAgainTwiceBeforeSayingSo() {
        assertEquals(1000, NativeStream.loadRetryDelay(0)); // after the first try
        assertEquals(2500, NativeStream.loadRetryDelay(1)); // after the second
        assertEquals(-1, NativeStream.loadRetryDelay(2)); // the third failed too: say so
        assertEquals(-1, NativeStream.loadRetryDelay(5));
    }

    /**
     * A failure asks again after the wait, from the main thread's clock (the stream's own thread, shared with chat and
     * Chat stats, never sleeps), and only says it couldn't be loaded once the retries are spent; OK pressed again
     * (a newer load) ends the older one's retries.
     */
    @Test
    public void loadLiveRetriesBeforeTheMessage() throws Exception {
        String s = DriftTest.src("NativeStream.java");
        int load = s.indexOf("    private void loadLive(int load, int attempt) {");
        String body = s.substring(load, s.indexOf("\n    }\n", load));
        assertFalse("the stream's thread mustn't sleep", body.contains("Thread.sleep"));
        int wait = body.indexOf("long wait = loadRetryDelay(attempt);"), again = body.indexOf("main.postDelayed(liveRetry, wait);"),
                say = body.indexOf("I18n.t(\"Couldn't load the stream.\")");
        assertTrue(wait > 0 && again > wait && say > again);
        assertTrue(body.contains("if (!isFinishing() && load == liveLoads) loadLive(load, attempt + 1);"));
        assertTrue(body.contains("if (isFinishing() || load != liveLoads) return;"));
        assertTrue(s.contains("        loadLive(++liveLoads, 0);"));
    }

    /** Every message over the native player is translated (a template where it has a name or code in it). */
    @Test
    public void messagesAreTranslated() throws Exception {
        String s = DriftTest.src("NativeStream.java");
        assertFalse("a message in English only", java.util.regex.Pattern.compile("showMessage\\(\"").matcher(s).find());
        Set<String> keys = new HashSet<>();
        java.io.File f = new java.io.File("src/main/assets/i18n.tsv");
        if (!f.exists()) f = new java.io.File("app/src/main/assets/i18n.tsv");
        for (String row : new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).split("\n"))
            keys.add(row.split("\t", -1)[0]);
        for (String k : new String[]{"Couldn't load the stream (%s).", "%s is offline.", "Playback stopped: %s", "Playback stopped",
                "Press OK to try again.", "The stream has ended.", "This video can't be played.", "Couldn't load the stream."})
            assertTrue(k, keys.contains(k));
    }
}
