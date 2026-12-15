package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The phone page's "On your TV" lists every stream on the screen; the top fields stay the highlighted one's. */
public class PhoneNowTest {
    private static NowOnTv.Now now(String title, String channel, String service, boolean live, boolean active) {
        NowOnTv.Now n = new NowOnTv.Now(title, channel, service, live, "https://example.com/" + channel);
        n.active = active;
        return n;
    }

    @Test
    public void everyStreamOfSeveral() throws Exception {
        JSONObject o = NowOnTv.nowJson(Arrays.asList(
                now("Night sky tour", "StarWatch", "Kick", true, false),
                now("Chess finals", "QueenSide", "Twitch", true, true),
                now("Rain sounds", "CalmRain", "YouTube", false, false)));
        assertTrue(o.getBoolean("watching"));
        assertEquals("Chess finals", o.getString("title")); // the highlighted one, as before
        assertEquals("https://example.com/QueenSide", o.getString("url"));
        JSONArray all = o.getJSONArray("streams");
        assertEquals(3, all.length());
        assertEquals("StarWatch", all.getJSONObject(0).getString("channel")); // in the screen's order
        assertEquals("CalmRain", all.getJSONObject(2).getString("channel"));
        assertFalse(all.getJSONObject(0).getBoolean("active"));
        assertTrue(all.getJSONObject(1).getBoolean("active"));
        assertFalse(all.getJSONObject(2).getBoolean("live"));
        assertEquals("https://example.com/CalmRain", all.getJSONObject(2).getString("url"));
    }

    @Test
    public void oneStreamAndNothing() throws Exception {
        JSONObject o = NowOnTv.nowJson(Collections.singletonList(now("Lofi beats", "LofiRoom", "Kick", true, true)));
        assertEquals(1, o.getJSONArray("streams").length());
        assertEquals("Lofi beats", o.getString("title"));
        // nothing highlighted yet (a stream still loading): the first one leads
        o = NowOnTv.nowJson(Arrays.asList(now("Lofi beats", "LofiRoom", "Kick", true, false), now("", "", "Twitch", true, false)));
        assertEquals("Lofi beats", o.getString("title"));
        assertEquals(1, o.getJSONArray("streams").length()); // the one not known yet isn't listed
        o = NowOnTv.nowJson(Collections.<NowOnTv.Now>emptyList());
        assertFalse(o.getBoolean("watching"));
        assertEquals(0, o.getJSONArray("streams").length());
    }

    /** The page draws a row per stream from the list (redrawn only when it changes), and multi-view reports them all. */
    @Test
    public void pageAndScreenUseTheList() throws Exception {
        String page = WebPage.PAGE;
        assertTrue(page.contains("var list=o.streams&&o.streams.length?o.streams:[o],k=JSON.stringify(list);"));
        assertTrue(page.contains("if(k!=nowKey){nowKey=k;"));
        assertTrue(page.contains("list.forEach(function(s){rows.appendChild(nowRow(s,list.length>1))})"));
        String mv = DriftTest.src("MultiView.java");
        assertTrue(mv.contains("for (Pane p : panes) {\n            if (p.s == null || p.s.released) continue;\n            NowOnTv.Now n = p.s.now();"));
        assertTrue(mv.contains("NowOnTv.setNow(this, now);"));
    }
}
