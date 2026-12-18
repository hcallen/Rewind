package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/** Every player's options menu lists the stream's own rows most used first, in one order kept in StreamView. */
public class MenuOrderTest {
    private static List<String> titles(List<Sheet.Row> rows) {
        List<String> out = new ArrayList<>();
        for (Sheet.Row r : rows) out.add(r.title);
        return out;
    }

    /** A past stream's rows, added in the players' old order, come out most used first. */
    @Test
    public void pastStreamRowsMostUsedFirst() {
        List<Sheet.Row> rows = new ArrayList<>();
        for (String t : new String[]{"⏩  Speed", "🎚  Quality", "🔤  Closed captions", "🎧  Audio only", "🔴  Jump to live",
                "🏃  Catch up to live", "⏮  Start from the beginning", "🎬  Clips", "🔥  Hype moments", "📑  Bookmarks (2)", "💬  Chat",
                "👤  SomeChannel", "📱  Open on your phone", "📊  Stream health", "🌙  Sleep timer", "✓  Mark as watched and close"})
            rows.add(new Sheet.Row(t, null, null, false));
        StreamView.mostUsedFirst(rows);
        assertEquals(Arrays.asList("🔴  Jump to live", "💬  Chat", "🎚  Quality", "⏩  Speed", "🏃  Catch up to live",
                "⏮  Start from the beginning", "📑  Bookmarks (2)", "🎬  Clips", "🔥  Hype moments", "👤  SomeChannel", "🎧  Audio only",
                "🔤  Closed captions", "🌙  Sleep timer", "📱  Open on your phone", "📊  Stream health", "✓  Mark as watched and close"), titles(rows));
    }

    @Test
    public void unfollowImmediatelyFollowsGroupsInPlayerOptions() {
        List<Sheet.Row> rows = new ArrayList<>();
        for (String title : Arrays.asList("★  Unfollow", "🎞  Past streams", "📁  Groups", "💬  Chat"))
            rows.add(new Sheet.Row(title, null, null, false));
        StreamView.mostUsedFirst(rows);
        assertEquals(Arrays.asList("💬  Chat", "📁  Groups", "★  Unfollow", "🎞  Past streams"), titles(rows));
    }

    /** A live stream's rows, added in the players' old order, come out most used first; a row the order doesn't name goes last. */
    @Test
    public void liveRowsMostUsedFirst() {
        List<Sheet.Row> rows = new ArrayList<>();
        for (String t : new String[]{"🎚  Quality", "🎧  Audio only", "🔴  Jump to live", "⏮  Watch from the start", "🧪  Something new",
                "💬  Chat", "☆  Follow", "🎞  Past streams", "📱  Open on your phone", "📊  Stream health", "🌙  Sleep timer"})
            rows.add(new Sheet.Row(t, null, null, false));
        StreamView.mostUsedFirst(rows);
        assertEquals(Arrays.asList("🔴  Jump to live", "💬  Chat", "🎚  Quality", "⏮  Watch from the start", "☆  Follow", "🎞  Past streams",
                "🎧  Audio only", "🌙  Sleep timer", "📱  Open on your phone", "📊  Stream health", "🧪  Something new"), titles(rows));
    }

    /** Each menu (the live one all players share, and each player's past one) goes through the shared order, and none adds the screen's rows itself. */
    @Test
    public void everyMenuUsesTheSharedOrder() throws Exception {
        for (String player : new String[]{"StreamView.java", "NativeStream.java", "WebStream.java"}) {
            String s = DriftTest.src(player);
            assertEquals(player, 1, s.split("all -> menuRows\\(all, rows -> \\{", -1).length - 1);
            assertFalse(player, s.contains("topRows(rows)") || s.contains("bottomRows(rows)"));
        }
    }

    /** Every row the menus add is named in the order, so none drops to the end by mistake. */
    @Test
    public void everyRowIsInTheOrder() throws Exception {
        Pattern row = Pattern.compile("new Sheet\\.Row\\((?:[^\"]*\\? )?\"([^\"]+?)  ");
        int seen = 0;
        for (String player : new String[]{"StreamView.java", "NativeStream.java", "WebStream.java"}) {
            String s = DriftTest.src(player);
            int from = 0;
            while ((from = s.indexOf("all -> menuRows(all, rows -> {", from)) >= 0) {
                String body = s.substring(from, s.indexOf("}))", from));
                Matcher m = row.matcher(body);
                while (m.find()) {
                    seen++;
                    assertTrue(player + ": " + m.group(1), StreamView.menuRank(m.group(1) + "  x") < StreamView.MENU_ORDER.length);
                }
                from += 10;
            }
        }
        assertTrue("rows checked: " + seen, seen >= 15);
        for (String helper : new String[]{"🎚  Quality", "🎧  Audio only", "🔤  Closed captions", "📱  Open on your phone",
                "📊  Stream health", "💬  Chat", "🎬  Clips", "🔥  Hype moments", "🔁  Most replayed", "☆  Follow", "★  Unfollow"})
            assertTrue(helper, StreamView.menuRank(helper) < StreamView.MENU_ORDER.length);
    }
}
