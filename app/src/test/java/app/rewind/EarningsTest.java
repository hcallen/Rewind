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
 * Chat stats' Support earnings: what the streamer gets after the service's cut, a range where it depends on their deal. Expected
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

    /**
     * Twitch and Kick count gifted subs with the others under Subs: the streamer's cut is the same. Twitch: subs
     * {Prime, 2 × Tier 1, Tier 3} and gifts {5 × Tier 1} are 7 × 5.99 (41.93) + 24.99 = 66.92 paid (Prime costs the
     * viewer nothing): Prime's 2.25 flat plus 50% (33.46) to 70% (46.844) of 66.92. Kick: 3 subs and 2 gifted at $5, 95%.
     */
    @Test
    public void giftedSubsCountAsSubs() {
        assertEquals("Subs $35.71–$49.09  ·  Bits $2.50  ·  Total $38.21–$51.59",
                line(Earnings.twitch(new long[]{1, 2, 0, 1}, new long[]{0, 5, 0, 0}, 250), false));
        assertEquals("Subs $23.75  ·  Kicks $5.00  ·  Total $28.75", line(Earnings.kick(3, 2, 500), false));
        // only gifted ones: still Subs
        assertEquals("Subs $5.99–$8.39", line(Earnings.twitch(new long[4], new long[]{0, 2, 0, 0}, 0), false));
        assertEquals("Subs $4.75", line(Earnings.kick(0, 1, 0), false));
        assertEquals("—", line(Earnings.kick(0, 0, 0), false));
    }

    /**
     * Prime subs cost the viewer nothing (Amazon Prime pays) and pay the streamer a flat $2.25 (US) whatever their deal:
     * the same to both ends of the range: Prime + Tier 1 is 2.25 + 2.995 (5.245) to 2.25 + 4.193 (6.443) to the
     * streamer; Prime alone, one amount.
     */
    @Test
    public void primeSubsAddTheirFlatAmount() {
        assertEquals("Subs $6.75", line(Earnings.twitch(new long[]{3, 0, 0, 0}, new long[4], 0), false));
        assertEquals("Subs $5.25–$6.44", line(Earnings.twitch(new long[]{1, 1, 0, 0}, new long[4], 0), false));
        // a Prime sub and a gifted Tier 1 together, the same sum
        assertEquals("Subs $5.25–$6.44", line(Earnings.twitch(new long[]{1, 0, 0, 0}, new long[]{0, 1, 0, 0}, 0), false));
        // Prime and Bits: one amount each, so the total too
        assertEquals("Subs $2.25  ·  Bits $1.00  ·  Total $3.25", line(Earnings.twitch(new long[]{1, 0, 0, 0}, new long[4], 100), false));
    }

    /** Anonymous gifts count as gifts too; a mass gift's own notice doesn't (each of its gifts has its notice). */
    @Test
    public void anonymousGiftsCount() {
        assertTrue(ChatStats.gift("subgift"));
        assertTrue(ChatStats.gift("anonsubgift"));
        assertFalse(ChatStats.gift("submysterygift"));
        assertFalse(ChatStats.gift("anonsubmysterygift"));
        assertFalse(ChatStats.gift("sub"));
    }

    @Test
    public void twitchSubsByTierAndBits() {
        List<Earnings.Item> items = new ArrayList<>();
        items.add(Earnings.tiers("Subs", new long[]{1, 2, 0, 1})); // Prime, 2 × Tier 1, Tier 3
        items.add(Earnings.count("Bits", 250, Earnings.BIT_WORTH));
        // Subs: 11.98 + 24.99 paid (Prime costs the viewer nothing); Prime's 2.25 flat plus 50% (18.485) to 70% (25.879).
        // Bits: a cent each, all the streamer's (whoever bought them paid Twitch's markup on top), so one amount: $2.50.
        assertEquals("Subs $20.74–$28.13  ·  Bits $2.50  ·  Total $23.24–$30.63", line(items, false));
        // Prime alone: a flat $2.25 each whatever the streamer's deal, all of it theirs
        assertEquals("Subs $4.50", line(Arrays.asList(Earnings.tiers("Subs", new long[]{2, 0, 0, 0})), false));
    }

    @Test
    public void kickSubsAndKicks() {
        List<Earnings.Item> items = Arrays.asList(Earnings.count("Subs", 3, Earnings.KICK_SUB_PAYOUT),
                Earnings.count("Gifted subs", 0, Earnings.KICK_SUB_PAYOUT), // none: left out
                Earnings.count("Kicks", 500, Earnings.KICK_WORTH));
        // KICKs: about a cent each, all the streamer's (the buyer pays Kick's markup)
        assertEquals("Subs $14.25  ·  Kicks $5.00  ·  Total $19.25", line(items, false));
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
        assertEquals("Super Chats $3.50  ·  Super Chats EUR 1.40  ·  Super Stickers $1.39", line);
        assertFalse(line.contains("Total"));
    }

    @Test
    public void rumbleRantsAndOdyseeTips() {
        assertEquals("Rants $8.00", line(Arrays.asList(Earnings.cents("Rants", 1000, Earnings.RUMBLE_SHARE)), false));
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
