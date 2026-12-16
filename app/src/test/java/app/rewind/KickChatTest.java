package app.rewind;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

/** Kick's chat list holds 25 lines: a busy chat needs older lists too, or lines go missing. */
public class KickChatTest {
    /** A chat with lines 1..newest, served 25 at a time, newest list first. */
    private static final class Chat implements LiveChat.KickPages {
        final int newest;
        int reads, failFrom = Integer.MAX_VALUE;

        Chat(int newest) {
            this.newest = newest;
        }

        @Override public JSONObject read(String cursor) throws Exception {
            if (++reads >= failFrom) throw new IOException("offline");
            int top = cursor.isEmpty() ? newest : Integer.parseInt(cursor);
            JSONArray a = new JSONArray();
            for (int i = top; i > Math.max(0, top - 25); i--) a.put(line(i));
            return new JSONObject().put("data", new JSONObject().put("messages", a).put("cursor", String.valueOf(Math.max(0, top - 25))));
        }
    }

    private static JSONObject line(int i) throws Exception {
        return new JSONObject().put("id", "m" + i).put("created_at", String.format("2027-01-15T08:%02d:%02dZ", i / 60, i % 60));
    }

    private static Set<String> seenTo(int n) {
        Set<String> s = new HashSet<>();
        for (int i = 1; i <= n; i++) s.add("m" + i);
        return s;
    }

    private static List<String> fresh(List<JSONObject> lines, Set<String> seen) {
        List<String> ids = new ArrayList<>();
        for (JSONObject o : lines) if (!seen.contains(o.optString("id"))) ids.add(o.optString("id"));
        return ids;
    }

    private static List<String> ids(int from, int to) {
        List<String> l = new ArrayList<>();
        for (int i = from; i <= to; i++) l.add("m" + i);
        return l;
    }

    @Test public void aBusyChatLosesNoLinesAndKeepsTheirOrder() throws Exception {
        Chat chat = new Chat(200);
        Set<String> seen = seenTo(90); // 110 new ones since
        assertEquals(ids(91, 200), fresh(LiveChat.kickLines(chat, seen::contains, LiveChat.KICK_PAGES), seen));
        assertEquals(5, chat.reads);
    }

    @Test public void aCalmChatNeedsOneList() throws Exception {
        Chat chat = new Chat(100);
        Set<String> seen = seenTo(80);
        assertEquals(ids(81, 100), fresh(LiveChat.kickLines(chat, seen::contains, LiveChat.KICK_PAGES), seen));
        assertEquals(1, chat.reads);
    }

    @Test public void joiningReadsOneListAndAFloodStopsAtTheLimit() throws Exception {
        Chat joining = new Chat(1000), flood = new Chat(1000);
        assertEquals(25, LiveChat.kickLines(joining, id -> false, 1).size());
        assertEquals(1, joining.reads);
        assertEquals(8, LiveChat.KICK_PAGES); // eight lists of 25 a read at most
        assertEquals(200, LiveChat.kickLines(flood, seenTo(10)::contains, LiveChat.KICK_PAGES).size());
        assertEquals(8, flood.reads);
    }

    @Test public void theStartOfAChatAndAnEmptyOneEnd() throws Exception {
        Chat small = new Chat(30), none = new Chat(0);
        assertEquals(30, LiveChat.kickLines(small, id -> false, LiveChat.KICK_PAGES).size());
        assertEquals(3, small.reads); // 30 lines: the newest list of 25, the older one, then one that's empty
        assertTrue(LiveChat.kickLines(none, id -> false, LiveChat.KICK_PAGES).isEmpty());
        assertEquals(1, none.reads);
        assertTrue(LiveChat.kickLines(c -> new JSONObject(), id -> false, LiveChat.KICK_PAGES).isEmpty());
    }

    @Test public void whatWasReadIsKeptWhenAnOlderListFails() throws Exception {
        Chat chat = new Chat(200);
        chat.failFrom = 3;
        assertEquals(50, LiveChat.kickLines(chat, seenTo(90)::contains, LiveChat.KICK_PAGES).size());
        chat = new Chat(200);
        chat.failFrom = 1;
        try {
            LiveChat.kickLines(chat, seenTo(90)::contains, LiveChat.KICK_PAGES);
            fail();
        } catch (IOException expected) {
        }
    }

    @Test public void aBatchIsNeverTooBigToShowAndItsLaterLinesWaitForPictures() {
        assertFalse(LiveChat.rushed(100, 5000)); // due in 5 s: time enough
        assertTrue(LiveChat.rushed(100, 0));
        assertTrue(LiveChat.rushed(16, -2_000_000)); // no set time (other services)
        assertFalse(LiveChat.rushed(15, 0));
    }

    /** Batches about 10 s apart, up to a second early or late: no pause between them, and no growing delay. */
    @Test public void batchesRunIntoEachOther() {
        java.util.Random rnd = new java.util.Random(7);
        long now = 0, due = 0, shown = 0, longest = 0, usual = 10_000;
        for (int batch = 0; batch < 200; batch++) {
            now += usual + rnd.nextInt(2001) - 1000;
            int fresh = 20 + rnd.nextInt(80);
            long base = LiveChat.kickBase(now, due, usual); // as runKick works it out
            assertTrue("behind by " + (base - now), base - now <= 2500);
            long spacing = LiveChat.kickSpacing(now, base, usual, fresh);
            assertTrue(spacing > 50); // no bursts
            for (int i = 0; i < fresh; i++) {
                due = base + spacing * i;
                if (batch > 1) longest = Math.max(longest, due - shown);
                shown = due;
            }
        }
        assertTrue("longest pause " + longest, longest <= 1000);
    }

    /** Fallen more than a batch behind (a pause, a slow network): the next batch starts now, not after the backlog. */
    @Test public void aBatchFarBehindCatchesUp() {
        assertEquals(12_000, LiveChat.kickBase(10_000, 12_000, 10_000)); // a little behind: after the last line
        assertEquals(10_000, LiveChat.kickBase(10_000, 10_000 + 10_000 + LiveChat.KICK_SLACK_MS + 1, 10_000));
        assertEquals(10_000, LiveChat.kickBase(10_000, 5_000, 10_000)); // all shown already: now
    }

    @Test public void aQuietChatIsNotHeldBack() {
        assertEquals(3000, LiveChat.kickSpacing(0, 0, 10_000, 1));
        assertEquals(0, LiveChat.kickSpacing(0, 20_000, 10_000, 5));
    }
}
