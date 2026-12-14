package app.rewind;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/** What keeps Rewind light: memory a closed screen held, and work that isn't done twice. */
public class EfficiencyTest {
    // ---------------- web pages ----------------

    @Test public void onlyYouTubeChatGetsAWebPage() {
        for (Service s : Service.values()) assertEquals(s.name(), s == Service.YOUTUBE, LiveChat.needsPage(s));
    }

    @Test public void onlyTheUiModeServiceIsAskedForAsTheApp() {
        assertTrue(WebContext.asApp("uimode"));
        for (String other : new String[]{"window", "layout_inflater", "input_method", "audio", "accessibility", ""})
            assertFalse(other, WebContext.asApp(other));
    }

    /** A page made straight on a screen keeps that screen in memory for good on Android 14. */
    @Test public void noWebPageIsMadeStraightOnAScreen() throws Exception {
        File dir = new File("src/main/java/app/rewind");
        if (!dir.isDirectory()) dir = new File("app/src/main/java/app/rewind");
        Pattern made = Pattern.compile("new (?:android\\.webkit\\.)?WebView\\(([^;]*);");
        int found = 0;
        for (File f : dir.listFiles((d, n) -> n.endsWith(".java"))) {
            Matcher m = made.matcher(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            while (m.find()) {
                found++;
                assertTrue(f.getName() + ": " + m.group(), m.group(1).startsWith("new WebContext(") || m.group(1).startsWith("Provider.app)"));
            }
        }
        assertTrue("web pages found: " + found, found >= 5);
    }

    // ---------------- Kick chat ----------------

    @Test public void kickChatWaitsForTheNextListOnly() {
        String ten = "public, max-age=10";
        assertEquals(10_000, LiveChat.kickWait(ten, null, 0)); // just made
        assertEquals(10_000, LiveChat.kickWait(ten, "0", 0));
        assertEquals(6_000, LiveChat.kickWait(ten, "4", 0));
        assertEquals(1_000, LiveChat.kickWait(ten, "9", 0));
        assertEquals(1_000, LiveChat.kickWait(ten, "10", 0)); // due, or late: never sooner than a second
        assertEquals(1_000, LiveChat.kickWait(ten, "500", 0));
        assertEquals(6_000, LiveChat.kickWait(ten, "4", 100)); // quiet chats too
    }

    @Test public void kickChatNeverWaitsLongOnOddAnswers() {
        assertEquals(1_000, LiveChat.kickWait(null, null, 0)); // as before
        assertEquals(1_000, LiveChat.kickWait("no-store", "3", 29));
        assertEquals(2_000, LiveChat.kickWait("no-store", null, 30));
        assertEquals(1_000, LiveChat.kickWait("max-age=0", null, 0));
        assertEquals(10_000, LiveChat.kickWait("max-age=86400", null, 0)); // chat can't stop for a day
        assertEquals(10_000, LiveChat.kickWait("max-age=10", "soon", 0));
        assertEquals(10_000, LiveChat.kickWait("max-age=10", "-5", 0));
        assertEquals(10_000, LiveChat.kickWait("s-maxage=60, max-age=10", null, 0));
        assertEquals(1_000, LiveChat.kickWait("s-maxage=60", null, 0));
    }

    // ---------------- home ----------------

    @Test public void longTitlesScrollToTheEndButNotForGood() {
        assertTrue(Ui.SCROLL_TIMES >= 2 && Ui.SCROLL_TIMES <= 5);
    }

    private static Channel channel(String id) {
        Channel c = new Channel();
        c.id = id;
        return c;
    }

    @Test public void aRowIsRedrawnWhenAnythingItShowsChanges() {
        RowKeys<String> rows = new RowKeys<>();
        Channel a = channel("a"), b = channel("b");
        assertFalse(rows.same("following", Arrays.asList(a, "A", "LIVE · 10")));
        assertTrue(rows.same("following", Arrays.asList(a, new String("A"), new String("LIVE · 10"))));
        assertFalse(rows.same("following", Arrays.asList(a, "A", "LIVE · 11")));
        assertFalse(rows.same("following", Arrays.asList(a, "A", "LIVE · 11", b, "B", "")));
        assertFalse(rows.same("following", Arrays.asList(b, "B", "", a, "A", "LIVE · 11"))); // another order
        assertFalse(rows.same("following", Collections.emptyList()));
        assertTrue(rows.same("following", Collections.emptyList()));
    }

    /** Tiles act on the channel they were made with, so a newer one (each live check) must replace them. */
    @Test public void aNewLiveCheckRedrawsTheRow() {
        RowKeys<String> rows = new RowKeys<>();
        Channel a = channel("a");
        assertFalse(rows.same("following", Arrays.asList(a, "A")));
        assertFalse(rows.same("following", Arrays.asList(a.copy(), "A")));
    }

    @Test public void rowsAreRememberedApartAndCanBeForgotten() {
        RowKeys<String> rows = new RowKeys<>();
        List<Object> now = Arrays.asList("A", "");
        assertFalse(rows.same("following", now));
        assertFalse(rows.same("recent", now));
        rows.forget("following");
        assertFalse(rows.same("following", now));
        assertTrue(rows.same("recent", now));
    }

    @Test public void picturesThatFailedAreRetriedOnlyWhereStillWanted() {
        assertTrue(ImageLoader.belongs("https://example.com/a.jpg@240", "https://example.com/a.jpg"));
        assertTrue(ImageLoader.belongs("https://example.com/a.jpg@240s", "https://example.com/a.jpg")); // low memory
        assertFalse(ImageLoader.belongs("https://example.com/b.jpg@240", "https://example.com/a.jpg")); // another picture by now
        assertFalse(ImageLoader.belongs(null, "https://example.com/a.jpg"));
    }

    @Test public void theHighlightIsScrolledBackIntoView() {
        assertEquals(0, MainActivity.scrollToShow(100, 300, 1080));
        assertEquals(0, MainActivity.scrollToShow(780, 300, 1080));
        assertEquals(20, MainActivity.scrollToShow(800, 300, 1080)); // cut off at the bottom
        assertEquals(420, MainActivity.scrollToShow(1200, 300, 1080)); // below
        assertEquals(-50, MainActivity.scrollToShow(-50, 300, 1080)); // above
    }

    @Test public void aGroupIsFilteredOnlyWhenItHasPills() {
        Map<Service, Integer> one = Collections.singletonMap(Service.KICK, 3), two = new HashMap<>(one);
        two.put(Service.RUMBLE, 1);
        assertNull(MainActivity.groupFilter(two, null));
        assertEquals(Service.KICK, MainActivity.groupFilter(two, Service.KICK));
        assertNull(MainActivity.groupFilter(two, Service.YOUTUBE));
        assertNull(MainActivity.groupFilter(one, Service.KICK));
        assertNull(MainActivity.groupFilter(Collections.emptyMap(), Service.KICK));
    }

    private static String saved(long pos, long at, String title) throws Exception {
        return new JSONObject().put("pos", pos).put("dur", 7_200_000).put("at", at).put("title", title).toString();
    }

    @Test public void continueWatchingFollowsEverySave() throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("KICK:one", saved(600_000, 1, "One"));
        m.put("TWITCH:two", saved(600_000, 2, "Two"));
        m.put("KICK:done", saved(7_199_000, 3, "Watched"));
        m.put("KICK:bad", "{");
        m.put("other", 5);
        List<Store.Progress> l = Store.resumable(new HashMap<>(m));
        assertEquals(2, l.size());
        assertEquals("Two", l.get(0).video.title);
        assertEquals("KICK:one", l.get(1).video.key());

        m.put("KICK:one", saved(900_000, 4, "One")); // watched on: first now, at its new place
        l = Store.resumable(new HashMap<>(m));
        assertEquals("One", l.get(0).video.title);
        assertEquals(900_000, l.get(0).positionMs);

        m.remove("TWITCH:two"); // cleared
        assertEquals(1, Store.resumable(new HashMap<>(m)).size());
        assertEquals(0, Store.resumable(new HashMap<>()).size());
    }

    @Test public void changingWhatHomeGotNeverChangesTheNextRead() throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("KICK:one", saved(600_000, 1, "One"));
        List<Store.Progress> l = Store.resumable(new HashMap<>(m));
        l.get(0).positionMs = 5;
        l.get(0).video.title = "Changed";
        l.get(0).video.live = true;
        l.clear();
        Store.Progress again = Store.resumable(new HashMap<>(m)).get(0);
        assertEquals(600_000, again.positionMs);
        assertEquals("One", again.video.title);
        assertFalse(again.video.live);
    }

    /** A field added later must be copied too. */
    @Test public void copiesCarryEveryField() throws Exception {
        for (Object o : new Object[]{new Video(), new Store.Progress()}) {
            for (java.lang.reflect.Field f : o.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                f.setAccessible(true);
                if (f.getType() == long.class) f.setLong(o, 42);
                else if (f.getType() == boolean.class) f.setBoolean(o, true);
                else if (f.getType() == String.class) f.set(o, f.getName());
                else if (f.getType() == Service.class) f.set(o, Service.RUMBLE);
                else if (f.getType() == Video.class) f.set(o, new Video());
                else fail("how is " + f + " copied?");
            }
            Object c = o instanceof Video ? ((Video) o).copy() : ((Store.Progress) o).copy();
            for (java.lang.reflect.Field f : o.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                f.setAccessible(true);
                if (f.getType() == Video.class) assertNotSame(f.get(o), f.get(c));
                else assertEquals(f.getName(), f.get(o), f.get(c));
            }
        }
    }
}
