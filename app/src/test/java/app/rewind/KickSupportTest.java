package app.rewind;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class KickSupportTest {
    private static KickSupport.Event ev(String name, String data) {
        return KickSupport.parse(name, data);
    }

    @Test
    public void countsEachKindOfSupport() {
        KickSupport.Event e = ev("App\\Events\\SubscriptionEvent", "{\"chatroom_id\":1,\"username\":\"demo\",\"months\":1}");
        assertEquals(KickSupport.Kind.SUB, e.kind); // a first month: a new sub
        assertEquals(1, e.count);
        e = ev("App\\Events\\SubscriptionEvent", "{\"chatroom_id\":1,\"username\":\"demo\",\"months\":3}");
        assertEquals(KickSupport.Kind.RESUB, e.kind); // another month: a renewal
        assertEquals(1, e.count);
        e = ev("GiftedSubscriptionsEvent", "{\"gifted_usernames\":[\"a\",\"b\",\"c\"],\"gifter_username\":\"demo\",\"gifted_total\":250}");
        assertEquals(KickSupport.Kind.GIFT, e.kind);
        assertEquals(3, e.count); // the names in this part, never the total
        String part = "{\"correlation_id\":\"g1\",\"gifted_usernames\":[\"a\"],\"chunk_details\":{\"correlation_id\":\"g1\",\"chunk_index\":%d,\"total_chunks\":2}}";
        assertNotEquals(ev("GiftedSubscriptionsEvent", String.format(part, 0)).id, ev("GiftedSubscriptionsEvent", String.format(part, 1)).id);
        e = ev("KicksGifted", "{\"gift_transaction_id\":\"t1\",\"gift\":{\"name\":\"Demo\",\"amount\":500}}");
        assertEquals(KickSupport.Kind.KICKS, e.kind);
        assertEquals(500, e.count);
        assertEquals("t1", e.id);
        assertEquals("", e.who);
        // Its shape as Kick sends it: who sent them, and what they wrote.
        e = ev("KicksGifted", "{\"gift_transaction_id\":\"t2\",\"message\":\" great run \",\"sender\":{\"id\":1,\"username\":\"Demo42\"},"
                + "\"gift\":{\"gift_id\":\"g\",\"name\":\"Level up\",\"amount\":500,\"type\":\"LEVEL_UP\"}}");
        assertEquals("Demo42", e.who);
        assertEquals("great run", e.said);
        e = ev("App\\Events\\StreamHostedEvent", "{\"message\":{\"numberOfViewers\":42},\"user\":{\"username\":\"demo\"}}");
        assertEquals(KickSupport.Kind.HOST, e.kind);
        assertEquals(42, e.viewers);
        assertEquals("demo", e.who);
        e = ev("GiftedSubscriptionsEvent", "{\"gifted_usernames\":[\"a\"],\"gifter_username\":\"Demo7\"}");
        assertEquals("Demo7", e.who);
        e = ev("App\\Events\\SubscriptionEvent", "{\"username\":\"Demo9\",\"months\":5}");
        assertEquals("Demo9", e.who);
        assertEquals(5, e.months);
    }

    @Test
    public void aRenewalSharedInChatCountsOnce() {
        String line = "{\"type\":\"%s\",\"content\":\"hi\",\"sender\":{\"username\":\"Demo\"},\"metadata\":{\"celebration\":{\"type\":\"subscription_renewed\",\"total_months\":%d}}}";
        KickSupport.Event shared = ev("App\\Events\\ChatMessageEvent", String.format(line, "celebration", 3));
        assertEquals(KickSupport.Kind.RESUB, shared.kind);
        KickSupport.Seen seen = new KickSupport.Seen();
        assertTrue(seen.first(ev("App\\Events\\SubscriptionEvent", "{\"username\":\"demo\",\"months\":3}").id));
        assertFalse(seen.first(shared.id));
        assertTrue(seen.first(ev("App\\Events\\ChatMessageEvent", String.format(line, "celebration", 4)).id));
        assertNull(ev("App\\Events\\ChatMessageEvent", String.format(line, "message", 3)));
        assertNull(ev("App\\Events\\ChatMessageEvent", "{\"type\":\"message\",\"content\":\"subscription_renewed\"}"));
    }

    @Test
    public void ignoresEverythingElse() {
        assertNull(ev("App\\Events\\UserBannedEvent", "{}"));
        assertNull(ev("RewardRedeemedEvent", "{\"reward_title\":\"x\"}")); // channel points aren't support
        assertNull(ev("KicksGiftedDeleted", "{\"gifted_transaction_id\":\"t1\"}"));
        assertNull(ev("KicksGifted", "{\"gift\":{}}"));
        assertNull(ev("GiftedSubscriptionsEvent", "not json"));
        KickSupport.Seen seen = new KickSupport.Seen();
        assertTrue(seen.first("t1"));
        assertFalse(seen.first("t1"));
        assertTrue(seen.first(""));
        assertTrue(seen.first(""));
    }

    @Test
    public void findsTheFeed() throws Exception {
        String ok = "{\"data\":{\"connections\":[{\"provider\":\"centrifugo\",\"credentials\":{\"url\":\"wss://x\"}},{\"provider\":\"pusher\",\"credentials\":{\"app_key\":\"0123456789abcdef\",\"cluster\":\"us2\"}}]}}";
        String[] at = KickSupport.address(new JSONObject(ok));
        assertEquals("ws-us2.pusher.com", at[0]);
        assertTrue(at[1].startsWith("/app/0123456789abcdef?protocol=7&"));
        assertNull(KickSupport.address(new JSONObject(ok.replace("us2", "evil.com/"))));
        assertNull(KickSupport.address(new JSONObject("{\"message\":\"no\"}")));
    }

    @Test
    public void onlyLiveKickHasThem() {
        for (ChatMetric m : new ChatMetric[]{ChatMetric.SUBS, ChatMetric.GIFTS, ChatMetric.KICKS, ChatMetric.RAIDS}) {
            assertTrue(m.availableDuring(Service.KICK, false));
            assertFalse(m.availableDuring(Service.KICK, true));
        }
        assertTrue(ChatMetric.SUBS.availableDuring(Service.TWITCH, true));
        assertFalse(ChatMetric.KICKS.supported(Service.TWITCH));
        assertEquals("Hosts", ChatMetric.RAIDS.settingLabel(Service.KICK));
    }
}
