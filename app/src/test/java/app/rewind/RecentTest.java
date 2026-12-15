package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Recent results (Search's live lists): shown again for a while without loading, the oldest dropped past the limit. */
public class RecentTest {
    @Test
    public void keptForAWhileThenGone() {
        Recent<String> r = new Recent<>(3, 120_000);
        r.put("popular", "list A", 1_000);
        assertEquals("list A", r.get("popular", 1_000 + 119_999));
        assertNull(r.get("popular", 1_000 + 120_000)); // two minutes on: loaded again
        assertNull(r.get("popular", 1_000)); // and it's gone, not kept
        assertNull(r.get("never", 5_000));
    }

    /** The least recently used goes first, so the list Clear returns to (just looked at) stays. */
    @Test
    public void leastRecentlyUsedDroppedPastTheLimit() {
        Recent<String> r = new Recent<>(2, 120_000);
        r.put("popular", "A", 0);
        r.put("kick", "B", 0);
        assertEquals("A", r.get("popular", 10)); // used again: now the newest
        r.put("twitch", "C", 20);
        assertEquals(2, r.size());
        assertNull(r.get("kick", 30));
        assertEquals("A", r.get("popular", 30));
        assertEquals("C", r.get("twitch", 30));
        r.clear(); // Refresh
        assertNull(r.get("popular", 40));
    }

    /** Search's Clear and filters go through the kept lists; Refresh empties them; a list missing a service isn't kept. */
    @Test
    public void searchUsesKeptLiveLists() throws Exception {
        String s = DriftTest.src("SearchActivity.java");
        assertTrue(s.contains("LiveList seen = liveSeen.get(seenKey"));
        assertTrue(s.contains("new Recent<>(6, 5 * 60_000)")); // five minutes: the list Clear goes back to was usually loaded a few minutes before
        assertTrue(s.contains("liveSeen.clear();\n            refreshAll();"));
        assertTrue(s.contains("if (whole) liveSeen.put(seenKey"));
    }
}
