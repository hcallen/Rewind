package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/**
 * Files and settings saved by Rewind 1.1.1, as it wrote them, still read the same. A key renamed on both the
 * writing and the reading side passes a round trip, while every line-up or cache already on a TV stops loading.
 */
public class SavedFormatsTest {
    /** A line-up exactly as 1.1.1 saved it (Store.lineupJson). */
    private static final String LINEUP_1_1_1 = "{\"name\":\"Evening\",\"focus\":true,\"chatSide\":\"left\",\"sideBySide\":true,"
            + "\"channels\":[{\"service\":\"TWITCH\",\"id\":\"moonlofi\",\"login\":\"moonlofi\",\"name\":\"MoonLofi\",\"avatar\":\"https://example.com/m.png\"},"
            + "{\"service\":\"KICK\",\"id\":\"starchess\",\"login\":\"starchess\",\"name\":\"StarChess\",\"avatar\":\"\"}]}";

    @Test
    public void lineupSavedBy111() throws Exception {
        Store.Lineup l = Store.lineupOf(new JSONObject(LINEUP_1_1_1));
        assertEquals("Evening", l.name);
        assertTrue(l.focus);
        assertEquals("left", l.chatSide);
        assertEquals(Boolean.TRUE, l.sideBySide);
        assertEquals(2, l.channels.size());
        assertEquals(Service.TWITCH, l.channels.get(0).service);
        assertEquals("moonlofi", l.channels.get(0).id);
        assertEquals("MoonLofi", l.channels.get(0).name);
        assertEquals("https://example.com/m.png", l.channels.get(0).avatar);
        assertEquals(Service.KICK, l.channels.get(1).service);
        assertEquals("starchess", l.channels.get(1).login);
    }

    /** And what this version writes is what 1.1.1 reads: the same keys, so a backup taken now restores on an older TV. */
    @Test
    public void lineupWrittenAsBefore() throws Exception {
        Store.Lineup l = Store.lineupOf(new JSONObject(LINEUP_1_1_1));
        JSONObject now = Store.lineupJson(l), then = new JSONObject(LINEUP_1_1_1);
        assertEquals(then.getString("name"), now.getString("name"));
        assertEquals(then.getBoolean("focus"), now.getBoolean("focus"));
        assertEquals(then.getString("chatSide"), now.getString("chatSide"));
        assertEquals(then.getBoolean("sideBySide"), now.getBoolean("sideBySide"));
        for (int i = 0; i < 2; i++) {
            JSONObject a = then.getJSONArray("channels").getJSONObject(i), b = now.getJSONArray("channels").getJSONObject(i);
            for (String k : new String[]{"service", "id", "login", "name", "avatar"}) assertEquals(k, a.getString(k), b.getString(k));
        }
    }

    /** A whole past stream's chat summary as 1.1.1 cached it (ChatStats.Whole). */
    @Test
    public void wholeChatCachedBy111() throws Exception {
        String saved = "{\"dur\":600000,\"total\":1234,\"busiestAt\":120000,\"samples\":30,\"avg\":2,\"busiest\":9,\"chatters\":321,"
                + "\"top\":[\"alpha\"],\"emotes\":[\"KEKW\"],\"roles\":[],\"emoteUrl\":\"https://example.com/k.png\"}";
        ChatStats.Whole w = ChatStats.Whole.cached(saved.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNotNull(w);
        assertEquals(600000, w.durMs);
        assertEquals(30, w.samples);
        assertEquals(321, w.chatters);
    }
}
