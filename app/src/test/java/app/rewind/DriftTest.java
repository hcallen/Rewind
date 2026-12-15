package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import org.junit.Test;

/**
 * Things that were written more than once and had drifted apart: each is now built once and shared, and these keep
 * it that way (a second copy coming back fails here).
 */
public class DriftTest {
    /** An app source file (e.g. "Ui.java"), from the module or the project folder: shared by the tests that read the code. */
    static String src(String name) throws Exception {
        File f = new File("src/main/java/app/rewind/" + name);
        if (!f.exists()) f = new File("app/src/main/java/app/rewind/" + name);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) n++;
        return n;
    }

    private static String allMain() throws Exception {
        StringBuilder b = new StringBuilder();
        File dir = new File("src/main/java/app/rewind");
        if (!dir.isDirectory()) dir = new File("app/src/main/java/app/rewind");
        for (File f : dir.listFiles()) if (f.getName().endsWith(".java")) b.append(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        return b.toString();
    }

    // ---- Kick chat: one reader for live and replay

    @Test
    public void kickChatLineIsReadOnceForLiveAndReplay() throws Exception {
        JSONObject sender = new JSONObject().put("username", "RiverAtlas").put("identity", new JSONObject().put("color", ""));
        ChatSource.Message m = KickProvider.chatLine(new JSONObject().put("id", "a1").put("type", "message")
                .put("created_at", "2027-01-15T08:00:00Z").put("content", "hello [emote:37226:KEKW]").put("sender", sender));
        assertNotNull(m);
        assertEquals("RiverAtlas", m.user);
        assertEquals("hello KEKW", m.text);
        // No colour of their own: one picked from the name, the same one live chat gives them (not plain grey).
        assertEquals(LiveChat.nameColor("", "RiverAtlas"), m.color);
        assertTrue(m.color != 0xFFB0B8BD);
        // What isn't a chat line is left out, in replays as live.
        assertNull(KickProvider.chatLine(new JSONObject().put("id", "a2").put("type", "celebration").put("sender", sender)));
        assertNull(KickProvider.chatLine(new JSONObject().put("id", "a3").put("type", "message").put("content", "x")));
        assertNotNull(KickProvider.chatLine(new JSONObject().put("id", "a4").put("type", "reply").put("content", "x").put("sender", sender)));
        ChatSource.Message noType = KickProvider.chatLine(new JSONObject().put("id", "a5").put("content", "[emote:37226:KEKW]")
                .put("created_at", "2027-01-15T08:00:00Z").put("sender", sender));
        assertNotNull("no type said: a chat line", noType);
        assertTrue(noType.emoteOnly);
        assertFalse(m.emoteOnly);
        assertEquals(J.utc("2027-01-15T08:00:00Z"), m.at);
        assertTrue(m.at > 0);
        String live = src("LiveChat.java");
        assertTrue(live.contains("KickProvider.chatLine(m)"));
        assertFalse("live chat reads Kick lines itself again", live.contains("J.str(s, \"username\")"));
    }

    // ---- One channel menu (hold OK) everywhere

    @Test
    public void oneChannelMenuEverywhere() throws Exception {
        String main = src("MainActivity.java"), search = src("SearchActivity.java"), ui = src("Ui.java");
        assertTrue(main.contains("Ui.channelSheet(this, store, c, this::refreshAfterHide)"));
        assertEquals(2, count(main, "Ui.channelSheet("));
        assertTrue(search.contains("Ui.channelSheet(this, store, c,"));
        for (String s : new String[]{main, search})
            assertFalse("a channel menu of its own", s.contains("\"▶  Watch live\"") || s.contains("\"➕  Multi-view\""));
        // Watch live from the menu asks Resume / Watch from the start, like a click on the card.
        String sheet = ui.substring(ui.indexOf("static void channelSheet("), ui.indexOf("static Sheet.Row hideRow("));
        assertTrue(sheet.contains("openLive(a, c, store)"));
        assertTrue(src("ChannelActivity.java").contains("Ui.openLive(this, c, store)"));
    }

    // ---- Players: the same behaviour in both

    @Test
    public void bothPlayersBehaveTheSame() throws Exception {
        String nat = src("NativeStream.java"), web = src("WebStream.java");
        // Start from the beginning plays in both.
        Matcher start = Pattern.compile("\"⏮  Start from the beginning\", null, \\(\\) -> \\{(.*?)\\}, false\\)", Pattern.DOTALL).matcher(web);
        assertTrue(start.find());
        assertTrue(start.group(1).contains("play();"));
        // Back hides the live bar first in both, live or not.
        assertTrue(nat.contains("if (k == KeyEvent.KEYCODE_BACK && visible) {"));
        assertTrue(web.contains("if (k == KeyEvent.KEYCODE_BACK && visible) {"));
        // A past stream's own chat replay is set up once, and seek maps get its source in both.
        for (String s : new String[]{nat, web}) {
            assertTrue(s.contains("replayChat(video, p -> {"));
            assertFalse(s.contains("new ChatPanel(a, src, store)"));
            assertTrue(s.contains("rows.add(phoneRow("));
        }
        assertTrue(web.contains("new SeekMaps(a, store, video, chat == null ? null : chat.source(),"));
        // Constants they share live in StreamView only.
        for (String c : new String[]{"LIVE_OVERLAY_MS =", "SEEK_HINT =", "JUMP_PILL_AFTER_MS =", "CHAT_W ="}) {
            assertFalse(c, nat.contains(c));
            assertFalse(c, web.contains(c));
            assertTrue(c, src("StreamView.java").contains(c));
        }
    }

    // ---- Every QR code shows the same way

    @Test
    public void everyQrCodeIsTheSameSheet() throws Exception {
        String all = allMain();
        assertFalse(all.contains("QrActivity"));
        assertFalse(all.contains("startActivity(new Intent(c, Qr"));
        assertTrue(src("StreamView.java").contains("Sheet.qr(a, \"Open on your phone\""));
    }

    // ---- Resume / start over: one pair of rows

    @Test
    public void oneResumeAndStartOverRow() throws Exception {
        String ui = src("Ui.java");
        assertEquals(1, count(ui, "new Sheet.Row(\"▶  Resume\""));
        assertEquals(1, count(ui, "\"⏮  Start from the beginning\""));
        assertFalse(ui.contains("Play from the beginning"));
        // Resume always comes first.
        String video = ui.substring(ui.indexOf("static void videoOptions("));
        assertTrue(video.indexOf("resumeRow(") < video.indexOf("startOverRow("));
    }

    // ---- Option lists and their names: declared once

    @Test
    public void optionListsAreDeclaredOnce() throws Exception {
        assertEquals("Best available", Options.qualityName(0));
        assertEquals("720p", Options.qualityName(720));
        assertEquals("Off", Options.reminderName(0));
        assertEquals("After 1 hour", Options.reminderName(1));
        assertEquals("After 3 hours", Options.reminderName(3));
        assertEquals("Small", Options.chatSizeName(11));
        assertEquals("Extra large", Options.chatSizeName(19));
        assertEquals("15 s", Options.seekName(15));
        String all = allMain();
        for (String copy : new String[]{"{11, 13, 16, 19}", "{0, 1080, 720, 480, 360}", "{10, 15, 30}", "{1.25f, 1.5f, 1.75f, 2f}", "\"Best\"", "chatSizeLabel("})
            assertEquals(copy, all.contains("static final") && copy.startsWith("{") ? 1 : 0, count(all, copy));
    }

    // ---- Chat lines: one way to add them, live and replay

    @Test
    public void chatLinesAreAddedOneWay() throws Exception {
        assertTrue(src("LiveChat.java").contains("nativePanel.addLine(t);"));
        assertTrue(src("ChatPanel.java").contains("addLine(t);"));
        for (String f : new String[]{"LiveChat.java", "ChatPanel.java"}) {
            assertFalse(f, src(f).contains("MAX_LINES ="));
            assertFalse(f, src(f).contains("static int readable("));
        }
        assertEquals(0xFFB0B8BD, ChatLines.readable(0xFF000010)); // too dark: grey
        assertEquals(0xFF5EE37A, ChatLines.readable(0x005EE37A)); // bright: kept, made opaque
    }

    // ---- One HTML escaper, one count parser, one length parser

    @Test
    public void sharedTextHelpers() throws Exception {
        assertEquals("", J.escHtml(null)); // used to crash the stats page
        assertEquals("&lt;b&gt; &amp; &quot;x&quot; &#39;y&#39; ★", J.escHtml("<b> & \"x\" 'y' ★"));
        assertEquals(1234, J.count("1,234"));
        assertEquals(1500, J.count("1.5K"));
        assertEquals(17000, J.count("17K watching"));
        assertEquals(3400000, J.count("3,4 M"));
        assertEquals(0, J.count(null));
        assertEquals(0, J.count("no number"));
        assertEquals(3723000, J.clock("1:02:03"));
        assertEquals(889000, J.clock("14:49"));
        assertEquals(0, J.clock("soon"));
        assertEquals(0, J.clock(null));
        String all = allMain();
        assertEquals(1, count(all, "static String escHtml("));
        assertEquals(0, count(all, "String esc(String s)"));
        assertEquals(1, count(all, "static long count(String s)"));
        assertEquals(1, count(all, "static long clock(String s)"));
    }

    /** Every bar at a player's foot uses the one shared shade: no file draws its own bottom-up fade. */
    @Test
    public void oneBottomShade() throws Exception {
        for (String f : new String[]{"SeekBar.java", "LiveBar.java", "MultiView.java"}) {
            assertTrue(f, src(f).contains("Ui.bottomShade()"));
            assertFalse(f, src(f).contains("Orientation.BOTTOM_TOP"));
        }
    }

    /** The shade is solid where the hints sit (the lowest third), so a site player's own strip there can't show. */
    @Test
    public void shadeCoversTheHintRow() {
        int[] c = Ui.BOTTOM_SHADE;
        assertEquals(3, c.length);
        for (double up = 0; up <= 1.0 / 3; up += 0.05) {
            double seg = up * 2; // the first half of the shade runs from its first colour to its second
            int alpha = (int) Math.round(((c[0] >>> 24) * (1 - seg)) + ((c[1] >>> 24) * seg));
            assertTrue("alpha " + alpha + " at " + up, alpha >= 0xF0);
        }
        assertEquals(0, c[2] >>> 24); // and clear at the top, so the picture shows above the bar
    }
}
