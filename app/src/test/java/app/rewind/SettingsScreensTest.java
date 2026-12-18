package app.rewind;

import org.junit.After;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.AbstractMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import static org.junit.Assert.*;

/** Settings and Stats, on the TV and on the phone & computer page: what's offered, what's counted, what's kept. */
public class SettingsScreensTest {
    private final Locale deviceLocale = Locale.getDefault();

    /** Another class may have left it worked out: each test here starts from nothing. */
    @org.junit.Before public void fresh() {
        Stats.OldCategories.reset();
    }

    @After public void restore() {
        Locale.setDefault(deviceLocale);
        I18n.use(Collections.emptyMap(), "en");
        Stats.OldCategories.reset();
    }

    @Test public void heldVerticalKeysStopAtBothEndsOfTheSettingsMenu() {
        int row = 1;
        assertEquals(2, SideBar.nextEntry(row, 4, true));
        for (int i = 0; i < 20; i++) row = SideBar.nextEntry(row, 4, true);
        assertEquals(3, row);
        assertEquals(2, SideBar.nextEntry(row, 4, false));
        for (int i = 0; i < 20; i++) row = SideBar.nextEntry(row, 4, false);
        assertEquals(0, row);
        assertEquals(0, SideBar.nextEntry(0, 1, true));
    }

    @Test public void closingChoiceOrSelectingCheckedValueLeavesPaneAndSettingAlone() {
        StringBuilder calls = new StringBuilder();
        SettingsActivity.Choice choice = new SettingsActivity.Choice(2,
                index -> calls.append("set ").append(index), () -> calls.append(" refresh"));
        choice.close();
        assertEquals("", calls.toString());
        choice.select(2);
        choice.close();
        assertEquals("", calls.toString());
        choice.select(0);
        choice.close();
        assertEquals("set 0 refresh", calls.toString());
    }

    // ---------------- settings only where a shown service can use them ----------------

    private static boolean offered(String id, Service... shown) {
        Set<Service> on = shown.length == 0 ? EnumSet.noneOf(Service.class) : EnumSet.copyOf(Arrays.asList(shown));
        return SettingGates.offered(id, on::contains);
    }

    @Test public void streamLanguageOnlyWithAServiceThatSaysIt() {
        assertTrue(offered("streamLang", Service.KICK));
        assertTrue(offered("streamLang", Service.ODYSEE, Service.YOUTUBE));
        assertTrue(offered("streamLang", Service.TWITCH));
        assertFalse(offered("streamLang", Service.YOUTUBE, Service.RUMBLE, Service.BITCHUTE, Service.VAUGHN));
    }

    @Test public void captionsOnlyWithYouTube() {
        assertTrue(offered("captions", Service.YOUTUBE));
        assertFalse(offered("captions", Service.KICK, Service.TWITCH, Service.RUMBLE, Service.ODYSEE, Service.BITCHUTE, Service.VAUGHN));
    }

    @Test public void chatReplayOnlyWithKickTwitchOrYouTube() {
        assertTrue(offered("chatReplay", Service.KICK));
        assertTrue(offered("chatReplay", Service.TWITCH));
        assertTrue(offered("chatReplay", Service.YOUTUBE));
        assertFalse(offered("chatReplay", Service.RUMBLE, Service.ODYSEE, Service.BITCHUTE, Service.VAUGHN));
    }

    @Test public void addChannelsBoxOnlyForShownServices() {
        assertTrue(offered("add:RUMBLE", Service.RUMBLE));
        assertFalse(offered("add:RUMBLE", Service.KICK, Service.TWITCH));
        assertFalse(offered("add:NOSUCH", Service.values()));
    }

    @Test public void settingsForEveryServiceAreAlwaysOffered() {
        assertTrue(offered("lowMemory"));
        assertTrue(offered("liveChat", Service.VAUGHN));
    }

    /** The TV's Settings and the page's ask the same question, so neither lists a row the other leaves out. */
    @Test public void tvAndPageGateTheSameSettings() throws Exception {
        String tv = Sources.main("SettingsActivity"), page = Sources.main("WebSettings");
        for (String id : new String[]{"streamLang", "captions", "chatReplay", "hypeMap", "clipsShown", "replaysShown", "showRemoved", "seekBar"}) {
            assertTrue("TV " + id, tv.contains("SettingGates.offered(\"" + id + "\")"));
            assertTrue("page " + id, page.contains("SettingGates.offered(\"" + id + "\")"));
        }
        assertTrue(tv.contains("if (SettingGates.offered(\"add:\" + s.name())) namesRow(s)"));
    }

    // ---------------- the last two weeks, by the calendar ----------------

    private static List<String> days(String now, int n) throws Exception {
        TimeZone tz = TimeZone.getTimeZone("America/New_York");
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        in.setTimeZone(tz);
        long[] t = Stats.Days.last(n, in.parse(now).getTime(), tz);
        String[] out = new String[t.length];
        for (int i = 0; i < t.length; i++) out[i] = Stats.Days.key(t[i], tz);
        return Arrays.asList(out);
    }

    /** 8 March 2026 was 23 hours long in New York: counting back in 24-hour steps from just after midnight skips it. */
    @Test public void noDayIsSkippedWhenClocksGoForward() throws Exception {
        assertEquals(Arrays.asList("2026-03-02", "2026-03-03", "2026-03-04", "2026-03-05", "2026-03-06", "2026-03-07", "2026-03-08",
                "2026-03-09", "2026-03-10", "2026-03-11", "2026-03-12", "2026-03-13", "2026-03-14", "2026-03-15"), days("2026-03-15 00:30", 14));
    }

    /** 1 November 2026 was 25 hours long there: 24-hour steps from late evening land on it twice. */
    @Test public void noDayComesTwiceWhenClocksGoBack() throws Exception {
        assertEquals(Arrays.asList("2026-10-26", "2026-10-27", "2026-10-28", "2026-10-29", "2026-10-30", "2026-10-31", "2026-11-01",
                "2026-11-02", "2026-11-03", "2026-11-04", "2026-11-05", "2026-11-06", "2026-11-07", "2026-11-08"), days("2026-11-08 23:30", 14));
    }

    @Test public void theTvAndThePageTakeTheirDaysFromOnePlace() throws Exception {
        String stats = Sources.main("Stats"), tv = Sources.main("StatsActivity");
        assertFalse(stats.contains("(13 - i) * 86_400_000L"));
        assertFalse(tv.contains("86_400_000L"));
        assertTrue(tv.contains("Stats.blocks()"));
        assertTrue(Sources.method(stats, "    static String pageHtml() {").contains("blocks()"));
    }

    @Test public void statsRefreshSamplesBeforeCheckingIfRedrawIsNeeded() throws Exception {
        String tv = Sources.method(Sources.main("StatsActivity"), "private void build() {");
        int sample = tv.indexOf("Stats.sampleData()");
        assertTrue(sample >= 0 && sample < tv.indexOf("Stats.get(\"net:total\")"));
        String stats = Sources.main("Stats");
        assertFalse(Sources.method(stats, "static List<Block> blocks()").contains("sampleData()"));
        assertTrue(Sources.method(stats, "static String pageHtml()").contains("sampleData()"));
    }

    // ---------------- stats ----------------

    /** A total kept under a name that isn't a service (one since removed) used to be drawn as a Kick bar on the TV. */
    @Test public void aTotalOfNoServiceGetsNoBar() {
        List<Map.Entry<String, Long>> totals = Arrays.asList(new AbstractMap.SimpleEntry<>("TWITCH", 600_000L),
                new AbstractMap.SimpleEntry<>("GONE", 300_000L));
        List<Stats.Block> bars = Stats.serviceBars(totals, 600_000L, 1_200_000L, false);
        assertEquals(1, bars.size());
        assertEquals("Twitch", bars.get(0).text);
        assertEquals(600_000L, bars.get(0).value);
        assertEquals("10 m · 50%", bars.get(0).shown);
    }

    private static Map<String, Object> progress() {
        Map<String, Object> p = new HashMap<>();
        p.put("KICK:1", "{\"category\":\"Chess\"}");
        p.put("TWITCH:2", "{\"category\":\"Just Chatting\"}");
        p.put("KICK:3", "{\"category\":\"Just Chatting\"}");
        return p;
    }

    @Test public void oldCategoriesMoveToTheOnlyServiceTheyWereSeenOn() {
        Map<String, String> moves = Stats.OldCategories.moves(Arrays.asList("cat:Chess", "cat:Just Chatting", "cat:Unknown", "total"), SettingsScreensTest::progress);
        assertEquals(Collections.singletonMap("cat:Chess", "cats:KICK|Chess"), moves);
    }

    /** "Just Chatting" stays an old entry for good: the saved positions aren't all read again for it on every visit. */
    /** The positions they're looked up in include the playing streams' newest, not yet moved into the big file. */
    @Test public void oldCategoriesSeeTheNewestPositions() {
        android.content.Context before = Provider.app;
        FakePrefs.App app = new FakePrefs.App();
        Provider.app = app;
        try {
            app.file("progress").edit().putString("twitch:1", "old").putString("kick:2", "kept").commit();
            app.file("playing").edit().putString("twitch:1", "newer").putString("youtube:3", "new").commit();
            Map<String, ?> all = Stats.positions();
            assertEquals(3, all.size());
            assertEquals("newer", all.get("twitch:1"));
            assertEquals("kept", all.get("kick:2"));
            assertEquals("new", all.get("youtube:3"));
        } finally {
            Provider.app = before;
        }
    }

    @Test public void savedPositionsAreReadOncePerRunForOldCategories() {
        int[] reads = {0};
        java.util.function.Supplier<Map<String, ?>> counting = () -> {
            reads[0]++;
            return progress();
        };
        List<String> keys = Arrays.asList("cat:Just Chatting", "total");
        Stats.OldCategories.moves(keys, counting);
        Stats.OldCategories.moves(keys, counting);
        Stats.OldCategories.moves(keys, counting);
        assertEquals(1, reads[0]);
        Stats.OldCategories.reset(); // a backup was restored
        Stats.OldCategories.moves(keys, counting);
        assertEquals(2, reads[0]);
    }

    @Test public void noOldCategoriesNoRead() {
        int[] reads = {0};
        Stats.OldCategories.moves(Arrays.asList("cats:KICK|Chess", "total"), () -> {
            reads[0]++;
            return progress();
        });
        assertEquals(0, reads[0]);
    }

    // ---------------- typed text ----------------

    /** Flipping a switch draws the settings again: a name typed under Hidden chatters and not saved yet is still there. */
    @Test public void typedTextOutlivesARebuild() {
        SettingsActivity.Drafts d = new SettingsActivity.Drafts();
        assertEquals("alice", d.show("hiddenChatters", "alice")); // as saved
        d.keep("hiddenChatters", "alice, bo");                    // typed, then a switch is flipped
        assertEquals("alice, bo", d.show("hiddenChatters", "alice"));
        assertEquals("", d.show("add:KICK", ""));                 // other boxes are their own
    }

    @Test public void savedTextIsNoDraft() {
        SettingsActivity.Drafts d = new SettingsActivity.Drafts();
        d.show("hiddenChatters", "alice");
        d.keep("hiddenChatters", "alice"); // nothing typed
        assertEquals("alice, carol", d.show("hiddenChatters", "alice, carol")); // changed from the phone meanwhile
        d.keep("hiddenChatters", "x");
        d.done("hiddenChatters"); // Save pressed
        assertEquals("alice, carol", d.show("hiddenChatters", "alice, carol"));
    }

    // ---------------- background work ----------------

    /** Imports wait on the services: on the screen's single thread they held up History & storage's "Loading…". */
    @Test public void importsDoNotQueueOnTheSettingsThread() throws Exception {
        String tv = Sources.main("SettingsActivity");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\w+(?:\\.\\w+)?)\\(\\(\\) -> \\{[^\\n]*\\n\\s*(?:String msg|Outcome done) = Importer\\.").matcher(tv);
        int found = 0;
        while (m.find()) {
            found++;
            assertEquals("Workers.run", m.group(1));
        }
        assertEquals(2, found); // names typed in, and the Twitch account's follows
    }

    // ---------------- translations ----------------

    private static byte[] tsv(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test public void oneLanguageIsReadFromTheFile() {
        byte[] file = tsv("# English, then es fr de\nHome\tInicio\tAccueil\tStart\n\nSearch & browse\tBuscar\t\tSuchen & entdecken\r\n"
                + "Stats\tEstadísticas\nMulti-view · 字\tMulti-vista · 字\tMulti-vue\tMulti-View · 字");
        Map<String, String> es = new HashMap<>();
        es.put("Home", "Inicio");
        es.put("Search & browse", "Buscar");
        es.put("Stats", "Estadísticas");
        es.put("Multi-view · 字", "Multi-vista · 字");
        assertEquals(es, I18n.parse(file, 0));
        Map<String, String> fr = new HashMap<>();
        fr.put("Home", "Accueil"); // an empty cell and a short line keep the English
        fr.put("Multi-view · 字", "Multi-vue");
        assertEquals(fr, I18n.parse(file, 1));
        Map<String, String> de = new HashMap<>();
        de.put("Home", "Start");
        de.put("Search & browse", "Suchen & entdecken"); // without the line's \r
        de.put("Multi-view · 字", "Multi-View · 字");
        assertEquals(de, I18n.parse(file, 2));
        assertTrue(I18n.parse(file, 3).isEmpty());
        assertTrue(I18n.parse(new byte[0], 0).isEmpty());
    }

    /** The real file: every row has all 12 languages, so each column gives as many entries as there are rows. */
    @Test public void everyColumnOfTheRealFileIsRead() throws Exception {
        String text = Sources.i18n();
        int rows = 0;
        String thai = null;
        for (String line : text.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            rows++;
            if (line.startsWith("Home\t")) thai = line.split("\t", -1)[11];
        }
        assertTrue(rows > 500);
        for (int col = 0; col < 12; col++) assertEquals("column " + col, rows, I18n.parse(tsv(text), col).size());
        assertEquals(thai, I18n.parse(tsv(text), 10).get("Home"));
    }

    /** A heading in capitals: translated first (the table has "Streams", not "STREAMS"), then by the menu language's rules, not the TV's. */
    @Test public void headingsAreTranslatedThenCapitalised() throws Exception {
        Locale.setDefault(new Locale("tr")); // a TV set to Turkish, where i becomes İ
        I18n.use(Collections.singletonMap("Streams", "Flux directs"), "fr");
        assertEquals("FLUX DIRECTS", I18n.upper("Streams"));
        assertEquals("THIS STREAM · DEMO", I18n.upper("This stream · Demo")); // no row: English, in capitals all the same
        String sheet = Sources.main("Sheet");
        assertFalse(sheet.contains("toUpperCase(java.util.Locale.getDefault())"));
        assertTrue(sheet.contains("Ui.caps(a, r.title)")); // menu headings go through the shared label…
        assertTrue(Sources.main("Ui").contains("TextView t = rawText(c, I18n.upper(en), 13, MUTED, true);")); // …which capitalises this way
    }

    // ---------------- the menu ----------------

    /** Every D-pad step on Home reports the focus to the menu: closed and staying closed, it has nothing to lay out. */
    @Test public void theMenuIsOnlyLaidOutWhenItOpensOrCloses() throws Exception {
        String body = Sources.method(Sources.main("SideBar"), "    void focusChanged(View now) {");
        assertTrue(body.contains("if (on != open) setOpen(on);"));
        assertEquals(1, Sources.count(body, "setOpen("));
    }
}
