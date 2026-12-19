package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/**
 * "When Sidestream starts: last live channel" after watching several streams at once: the multi-view comes back (those of
 * its streams live now, in its layout), not just one channel.
 */
public class LastMultiTest {

    private static Channel channel(Service s, String id, String name) {
        Channel c = new Channel();
        c.service = s;
        c.id = id;
        c.login = id;
        c.name = name;
        return c;
    }

    /** A backup can only bring the last multi-view back as text: anything else would stop Sidestream at start ("last"). */
    @Test
    public void backupKeepsItText() {
        assertTrue(Backup.valid("settings", "lastMulti", "s", "{\"channels\":[]}"));
        assertFalse(Backup.valid("settings", "lastMulti", "b", true));
        assertFalse(Backup.valid("settings", "lastMulti", "i", 3));
    }

    /** The last multi-view keeps its streams and layout, the way a saved line-up does (the same JSON both ways). */
    @Test
    public void keptLikeALineup() throws Exception {
        Store.Lineup l = new Store.Lineup();
        l.focus = false;
        l.chatSide = "left";
        l.sideBySide = true;
        l.channels.add(channel(Service.TWITCH, "moonlofi", "MoonLofi"));
        l.channels.add(channel(Service.KICK, "starchess", "StarChess"));
        Store.Lineup back = Store.lineupOf(new JSONObject(Store.lineupJson(l).toString()));
        assertEquals(2, back.channels.size());
        assertEquals(Service.KICK, back.channels.get(1).service);
        assertEquals("StarChess", back.channels.get(1).name);
        assertEquals("left", back.chatSide);
        assertEquals(Boolean.TRUE, back.sideBySide);
        // saved before side by side existed: keeps the current choice
        JSONObject old = Store.lineupJson(l);
        old.remove("sideBySide");
        assertNull(Store.lineupOf(old).sideBySide);
    }

    /** A line-up saved by an earlier build, written out by hand: renaming a key in both directions would lose every saved one. */
    @Test
    public void readsALineupAsSaved() throws Exception {
        Store.Lineup l = Store.lineupOf(new JSONObject("{\"name\":\"Evening\",\"focus\":true,\"chatSide\":\"right\",\"sideBySide\":false,"
                + "\"channels\":[{\"service\":\"RUMBLE\",\"id\":\"77\",\"login\":\"starchess\",\"name\":\"StarChess\",\"avatar\":\"https://example.com/a.png\"}]}"));
        assertEquals("Evening", l.name);
        assertTrue(l.focus);
        assertEquals("right", l.chatSide);
        assertEquals(Boolean.FALSE, l.sideBySide);
        assertEquals(1, l.channels.size());
        Channel c = l.channels.get(0);
        assertEquals(Service.RUMBLE, c.service);
        assertEquals("77", c.id);
        assertEquals("starchess", c.login);
        assertEquals("StarChess", c.name);
        assertEquals("https://example.com/a.png", c.avatar);
    }

    /** Line-ups say how two streams sit. */
    @Test
    public void labelSaysSideBySide() {
        Store.Lineup l = new Store.Lineup();
        l.sideBySide = true;
        assertEquals("Grid · side by side · 2 streams", MultiView.lineupLabel(l, 2));
        l.sideBySide = false;
        assertEquals("Grid · stacked, one above the other · 2 streams", MultiView.lineupLabel(l, 2));
        assertEquals("Grid · 3 streams", MultiView.lineupLabel(l, 3));
        l.focus = true;
        assertEquals("Focus · 2 streams", MultiView.lineupLabel(l, 2));
    }

    /** Multi-view notes its streams at each change (one stream: forgets them); the start reopens those live now. */
    @Test
    public void wiring() throws Exception {
        String store = DriftTest.src("Store.java");
        assertTrue(store.contains("return l.channels.size() > 1 ? l : null;")); // one stream isn't a multi-view
        String mv = DriftTest.src("MultiView.java");
        assertTrue(mv.contains("store.setLastMulti(panes.size() > 1 ? lineupNow(\"\") : null);"));
        assertTrue(mv.contains("if (l.sideBySide != null) store.setMultiSideBySide(l.sideBySide);"));
        assertTrue(mv.contains("if (panes.size() == 2) l.sideBySide = store.multiSideBySide();"));
        String main = DriftTest.src("MainActivity.java");
        int last = main.indexOf("} else if (start.equals(\"last\")) {");
        int multi = main.indexOf("Store.Lineup multi = store.lastMulti();", last);
        int reopen = main.indexOf("MultiView.reopenLast(this, multi, live);", multi);
        int single = main.indexOf("for (int i = 0; i < Math.min(3, recent.size()); i++) {", multi);
        assertTrue(last > 0 && multi > last && reopen > multi && single > reopen); // the multi-view first, else one channel
        assertTrue(main.contains("if (c != null && c.live) live.add(c);"));
        // a stream whose live state can't be asked on this TV (no key for it) comes back as it was
        assertTrue(main.contains("if (Provider.shown(r.service)) live.add(r);"));
    }
}
