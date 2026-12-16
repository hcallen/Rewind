package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * Chat stats' Support earnings: what viewers paid and about what the streamer gets after the service's cut. Expected
 * amounts are worked out by hand from each service's published prices and shares (checked 2026-12-14):
 * Twitch subs $5.99 / $9.99 / $24.99 at 50% (standard) to 70% (Partner Plus), Prime a flat $2.25, Bits $0.01 each to the
 * streamer (the buyer pays Twitch's markup: $1.40 per 100); Kick subs $5 at 95%, KICKs about $0.01 each (the buyer pays
 * the markup); YouTube 70%, Rumble 80%, Odysee 100%. Checked again 2026-12-15.
 */
public class EarningsTest {
    /** The row's parts as Chat stats shows them, one after another; a dash for none. */
    private static String line(List<Earnings.Item> items, boolean compact) {
        List<String> parts = Earnings.parts(items, compact);
        return parts.isEmpty() ? "—" : String.join("  ·  ", parts);
    }

    @Test
    public void twitchSubsByTierGiftsAndBits() {
        List<Earnings.Item> items = new ArrayList<>();
        items.add(Earnings.tiers("Subs", new long[]{1, 2, 0, 1})); // Prime, 2 × Tier 1, Tier 3
        items.add(Earnings.tiers("Gifted subs", new long[]{0, 5, 0, 0}));
        items.add(Earnings.units("Bits", 250, Earnings.BIT_WORTH));
        // Subs: 2.25 + 11.98 + 24.99 paid; Prime's 2.25 flat plus 50% (18.485) to 70% (25.879) of the rest.
        // Gifts: 29.95 paid, 50% (14.975) to 70% (20.965). Bits: a cent each, all the streamer's (whoever bought them
        // paid Twitch's markup on top), so one amount and no arrow: $2.50.
        assertEquals("Subs $39.22 → ~$20.74–$28.13  ·  Gifted subs $29.95 → ~$14.98–$20.97  ·  Bits $2.50"
                + "  ·  Total $71.67 → ~$38.21–$51.59", line(items, false));
        // Prime alone: a flat $2.25 each whatever the streamer's deal, all of it theirs
        assertEquals("Subs $4.50", line(Arrays.asList(Earnings.tiers("Subs", new long[]{2, 0, 0, 0})), false));
    }

    @Test
    public void kickSubsAndKicks() {
        List<Earnings.Item> items = Arrays.asList(Earnings.count("Subs", 3, Earnings.KICK_SUB_PRICE, Earnings.KICK_SUB_PAYOUT),
                Earnings.count("Gifted subs", 0, Earnings.KICK_SUB_PRICE, Earnings.KICK_SUB_PAYOUT), // none: left out
                Earnings.units("Kicks", 500, Earnings.KICK_WORTH));
        // KICKs: about a cent each, all the streamer's (the buyer pays Kick's markup)
        assertEquals("Subs $15.00 → ~$14.25  ·  Kicks $5.00  ·  Total $20.00 → ~$19.25", line(items, false));
    }

    /** YouTube's amounts as its chat prints them, by currency: no total across currencies. */
    @Test
    public void youTubeByCurrency() {
        PaidChat chats = new PaidChat(), stickers = new PaidChat();
        assertTrue(chats.add("$5.00"));
        assertTrue(chats.add("€2,00"));
        assertTrue(stickers.add("$1.99"));
        List<Earnings.Item> items = new ArrayList<>();
        Earnings.shares(items, "Super Chats", chats.totals(), Earnings.YOUTUBE_SHARE);
        Earnings.shares(items, "Super Stickers", stickers.totals(), Earnings.YOUTUBE_SHARE);
        String line = line(items, false);
        assertEquals("Super Chats $5.00 → ~$3.50  ·  Super Chats EUR 2.00 → ~EUR 1.40  ·  Super Stickers $1.99 → ~$1.39", line);
        assertFalse(line.contains("Total"));
    }

    @Test
    public void rumbleRantsAndOdyseeTips() {
        assertEquals("Rants $10.00 → ~$8.00", line(Arrays.asList(Earnings.cents("Rants", 1000, Earnings.RUMBLE_SHARE)), false));
        assertEquals("Tips $2.50", line(Arrays.asList(Earnings.cents("Tips", 250, Earnings.ODYSEE_SHARE)), false));
        assertEquals("—", line(Arrays.asList(Earnings.cents("Rants", 0, Earnings.RUMBLE_SHARE), null), false));
        assertEquals("$1,234.50", Earnings.money("USD", new BigDecimal("1234.5")));
    }

    /** Where it shows: in place of Paid chat total, after the Support row (and Twitch's Sub tiers, now under Support), and not
     *  on a Kick replay (no support there). */
    @Test
    public void shownAfterSupportWithItsIcons() throws Exception {
        assertFalse(ChatMetric.EARNINGS.availableDuring(Service.KICK, true));
        assertTrue(ChatMetric.EARNINGS.availableDuring(Service.KICK, false));
        assertTrue(ChatMetric.EARNINGS.availableDuring(Service.TWITCH, true));
        String cs = DriftTest.src("ChatStats.java");
        assertFalse(cs.contains("PAID_TOTAL"));
        assertTrue(cs.contains("row(ChatMetric.EARNINGS, supportText(iconed(Earnings.parts(earnings(), compact())), compact()));"));
        assertTrue(cs.contains("paidStickers.add(J.str(m, \"a\"));")); // stickers apart from Super Chats
        assertTrue(cs.contains("supportRow();\n            earningsRow();")); // replays too
        // Twitch: Support, then its Sub tiers, then Support earnings
        int support = cs.indexOf("out.row(\"Support\", anyData(fields)"), tiers = cs.indexOf("row(ChatMetric.TIERS, tiersText());");
        assertTrue(support > 0 && tiers > support && cs.indexOf("earningsRow();", tiers) > tiers);
        assertEquals(cs.indexOf("row(ChatMetric.TIERS"), cs.lastIndexOf("row(ChatMetric.TIERS")); // once
        assertEquals("💰", Support.STATS_ICONS.get("Total"));
        // Odysee tips paid in dollars are priced (LBC ones only counted)
        assertTrue(DriftTest.src("LiveChat.java").contains("cs.support(\"Tips\", 1, m.optBoolean(\"is_fiat\") ? Math.round(tip * 100) : 0);"));
    }
}
