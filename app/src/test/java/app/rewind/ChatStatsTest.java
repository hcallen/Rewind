package app.rewind;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class ChatStatsTest {
    @Test
    public void playbackMenuMatchesSourceAndReplay() {
        for (Service s : Service.values()) for (ChatMetric metric : ChatMetric.values()) {
            boolean kickLiveOnly = s == Service.KICK && (metric == ChatMetric.SUBS || metric == ChatMetric.GIFTS
                    || metric == ChatMetric.KICKS || metric == ChatMetric.RAIDS); // Kick's past streams don't have them
            assertEquals(metric.supported(s) && !kickLiveOnly, metric.availableDuring(s, true));
            assertEquals(metric != ChatMetric.BUSIEST && metric.supported(s), metric.availableDuring(s, false));
        }
    }

    @Test
    public void kickShowsEveryBadgeInShortLines() {
        List<String> roles = new ArrayList<>();
        for (int i = 0; i < 6; i++) roles.add(ChatStats.roleShare(i, "5%", true));
        assertEquals("Subs 5% · Mods 5% · VIPs 5%\nOG 5% · Founders 5% · Gifters 5%",
                ChatStats.breakdown(roles, true, false).replace('\u00a0', ' '));
        assertEquals(3, ChatStats.breakdown(roles, true, true).split("\n").length);
    }

    @Test
    public void fullLabelsAndSpacingForTwitchAndSavedRows() {
        List<String> roles = Arrays.asList(ChatStats.roleShare(0, "35%", false),
                ChatStats.roleShare(1, "2%", false), ChatStats.roleShare(5, "<0.1%", false));
        assertEquals("Subscribers 35%  ·  Moderators 2%  ·  Sub gifters <0.1%",
                ChatStats.breakdown(roles, false, true));
    }

    @Test
    public void balanceFourItemsAndKeepCountsWithLabels() {
        assertEquals("a · b\nc · d", ChatStats.breakdown(Arrays.asList("a", "b", "c", "d"), true, false));
        assertEquals("Locals\u00a03%", ChatStats.roleShare(9, "3%", true));
    }

    @Test
    public void serviceCapabilitiesMatchChatReaders() {
        for (ChatMetric metric : ChatMetric.values()) assertFalse(metric.supported(Service.BITCHUTE));
        for (Service s : Service.values()) {
            assertEquals(s.liveChat(), ChatMetric.TOP_CHATTER.supported(s));
            assertEquals(s == Service.KICK, ChatMetric.BUSIEST.supported(s));
            assertEquals(s == Service.TWITCH, ChatMetric.TIMEOUTS.supported(s));
            assertEquals(s == Service.YOUTUBE, ChatMetric.SUPER_CHATS.supported(s));
            assertEquals(s == Service.YOUTUBE, ChatMetric.PAID_TOTAL.supported(s));
        }
        assertFalse(ChatMetric.TOP_EMOTE.supported(Service.ODYSEE));
        assertFalse(ChatMetric.ROLES.supported(Service.VAUGHN));
        assertTrue(ChatMetric.ROLES.supported(Service.RUMBLE));
        assertNotEquals(ChatMetric.TOP_CHATTER.key(Service.KICK), ChatMetric.TOP_CHATTER.key(Service.TWITCH));
    }

    @Test
    public void paidChatTotalsRoundTripWithoutMixingCurrencies() throws Exception {
        PaidChat paid = new PaidChat();
        assertTrue(paid.add("US$1,249.99"));
        assertTrue(paid.add("USD 0.01"));
        assertTrue(paid.add("1.234,50 €"));
        assertTrue(paid.add("₹ 10.50"));
        assertTrue(paid.add("¥1,000"));
        assertTrue(paid.add("$9.99"));
        assertFalse(paid.add("10"));
        assertFalse(paid.add("USD 12.34.56"));
        assertFalse(paid.add("USD 12 EUR"));
        PaidChat copy = new PaidChat();
        assertTrue(paid.first("card1"));
        assertFalse(paid.first("card1"));
        copy.restoreIds(paid.ids());
        assertFalse(copy.first("card1"));
        assertTrue(copy.first("card2"));
        copy.merge(new org.json.JSONObject(paid.json().toString()));
        copy.add("USD 0.50");
        assertEquals(1250.5, copy.json().getDouble("USD"), 0);
        assertEquals(1234.50, copy.json().getDouble("EUR"), 0);
        assertEquals(1000, copy.json().getInt("¥"));
        assertEquals(9.99, copy.json().getDouble("$"), 0);
        assertEquals(10.50, copy.json().getDouble("INR"), 0);
        copy.clear();
        assertEquals(0, copy.json().length());
    }

    @Test
    public void chatterNamesRespectScopeAndDisplayNames() {
        assertEquals("hiddenChatters", Store.hiddenChattersKey(null));
        assertNotEquals(Store.hiddenChattersKey(Service.TWITCH), Store.hiddenChattersKey(Service.KICK));
        assertEquals(Arrays.asList("demo", "example name"), new ArrayList<>(
                Store.chatterNames(" @DEMO, demo, Example Name\n @Demo ")));
    }
}
