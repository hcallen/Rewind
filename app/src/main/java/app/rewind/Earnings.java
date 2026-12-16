package app.rewind;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Chat stats' Support earnings: what the streamer gets from each kind of support, after the service's cut. Rough: the
 * actual payout varies with taxes, app-store fees, region and the streamer's contract. The rates are each service's
 * published ones (checked 2026-12-14; look them up again now and then before a release).
 */
final class Earnings {
    private Earnings() {
    }

    /**
     * One kind of support: what the streamer gets, from {@code low} to {@code high} where the cut depends on the
     * streamer's deal (Twitch subs), the same where it doesn't.
     */
    static final class Item {
        final String label, currency;
        final BigDecimal low, high;

        Item(String label, String currency, BigDecimal low, BigDecimal high) {
            this.label = label;
            this.currency = currency;
            this.low = low;
            this.high = high;
        }
    }

    static final String USD = "USD";

    /**
     * What viewers pay for a Twitch sub by tier (Tier 1, 2, 3; gifted ones alike): US web prices, of which the streamer
     * gets between the standard 50% and Partner Plus's 70%, depending on their deal. A Prime sub costs the viewer
     * nothing (it comes with Amazon Prime) and pays the streamer a flat {@link #PRIME_PAYOUT}, whatever their deal.
     */
    static final BigDecimal[] TWITCH_PRICE = {null, d("5.99"), d("9.99"), d("24.99")};
    static final BigDecimal PRIME_PAYOUT = d("2.25");
    static final BigDecimal TWITCH_SHARE_LOW = d("0.50"), TWITCH_SHARE_HIGH = d("0.70");
    /**
     * What one of a service's own support units is worth, all of it the streamer's: a Twitch Bit, a cent; a KICK, about
     * a cent. Viewers buy them in packs for a little more (Twitch's 100 Bits are $1.40), but that is the service's
     * price for the units, not a cut of what was given: a cheer is counted at what the streamer gets for it.
     */
    static final BigDecimal BIT_WORTH = d("0.01"), KICK_WORTH = d("0.01");
    /** What a Kick sub ($5, gifted alike) pays the streamer: 95%. */
    static final BigDecimal KICK_SUB_PAYOUT = d("4.75");
    /** The streamer's share of paid messages: YouTube's Super Chats and Stickers, Rumble's rants, Odysee's tips. */
    static final BigDecimal YOUTUBE_SHARE = d("0.70"), RUMBLE_SHARE = d("0.80"), ODYSEE_SHARE = d("1");

    private static BigDecimal d(String s) {
        return new BigDecimal(s);
    }

    /** {@code n} of a kind, each paying the streamer {@code payout} (Kick subs; Bits and KICKs at their worth); null for none. */
    static Item count(String label, long n, BigDecimal payout) {
        if (n <= 0) return null;
        BigDecimal v = payout.multiply(BigDecimal.valueOf(n));
        return new Item(label, USD, v, v);
    }

    /** Twitch subs counted by tier (Prime, Tier 1, 2, 3), from one or more counts added together; null for none. */
    static Item tiers(String label, long[]... counted) {
        BigDecimal low = BigDecimal.ZERO, high = BigDecimal.ZERO;
        long n = 0;
        for (long[] byTier : counted) {
            for (int i = 0; i < byTier.length && i < TWITCH_PRICE.length; i++) {
                BigDecimal k = BigDecimal.valueOf(Math.max(0, byTier[i]));
                if (i == 0) { // Prime: paid by Amazon, flat whatever the deal
                    low = low.add(PRIME_PAYOUT.multiply(k));
                    high = high.add(PRIME_PAYOUT.multiply(k));
                } else {
                    BigDecimal paid = TWITCH_PRICE[i].multiply(k);
                    low = low.add(paid.multiply(TWITCH_SHARE_LOW));
                    high = high.add(paid.multiply(TWITCH_SHARE_HIGH));
                }
                n += Math.max(0, byTier[i]);
            }
        }
        return n == 0 ? null : new Item(label, USD, low, high);
    }

    /** Twitch's earnings: subs, gifted ones among them (the streamer's cut is the same), then Bits. */
    static List<Item> twitch(long[] subTier, long[] giftTier, long bits) {
        return listed(tiers("Subs", subTier, giftTier), count("Bits", bits, BIT_WORTH));
    }

    /** Kick's earnings: subs, gifted ones among them (the same 95%), then KICKs. */
    static List<Item> kick(long subs, long gifts, long kicks) {
        return listed(count("Subs", Math.max(0, subs) + Math.max(0, gifts), KICK_SUB_PAYOUT), count("Kicks", kicks, KICK_WORTH));
    }

    private static List<Item> listed(Item... items) {
        List<Item> out = new ArrayList<>();
        for (Item it : items) if (it != null) out.add(it);
        return out;
    }

    /** Amounts paid (by currency), of which the streamer gets {@code share}: one item per currency. */
    static void shares(List<Item> out, String label, Map<String, BigDecimal> byCurrency, BigDecimal share) {
        for (Map.Entry<String, BigDecimal> e : byCurrency.entrySet()) {
            if (e.getValue().signum() > 0) {
                BigDecimal v = e.getValue().multiply(share);
                out.add(new Item(label, e.getKey(), v, v));
            }
        }
    }

    /** Cents paid in US dollars, of which the streamer gets {@code share}; null for none. */
    static Item cents(String label, long cents, BigDecimal share) {
        if (cents <= 0) return null;
        BigDecimal v = BigDecimal.valueOf(cents, 2).multiply(share);
        return new Item(label, USD, v, v);
    }

    /**
     * "Subs $5.99–$8.39  ·  Bits $1.00  ·  Total $6.99–$9.39": what the streamer gets from each kind, then the total
     * where it's all one currency and more than one kind. Its parts, each starting with its kind's name (for its icon);
     * empty for none.
     */
    static List<String> parts(List<Item> items, boolean compact) {
        List<String> parts = new ArrayList<>();
        BigDecimal low = BigDecimal.ZERO, high = BigDecimal.ZERO;
        String currency = null;
        boolean one = true;
        int n = 0;
        for (Item it : items) {
            if (it == null) continue;
            n++;
            parts.add(I18n.t(it.label) + (compact ? "\u00a0" : " ") + amount(it.currency, it.low, it.high));
            if (currency != null && !currency.equals(it.currency)) one = false;
            currency = it.currency;
            low = low.add(it.low);
            high = high.add(it.high);
        }
        if (n > 1 && one) parts.add(I18n.t("Total") + (compact ? "\u00a0" : " ") + amount(currency, low, high));
        return parts;
    }

    /** "$3.00", or a range where the cut depends on the streamer's deal: "$3.00–$4.19". */
    private static String amount(String currency, BigDecimal low, BigDecimal high) {
        String lo = money(currency, low), hi = money(currency, high);
        return lo.equals(hi) ? lo : lo + "–" + hi;
    }

    /** $12.50 for US dollars (and an unqualified $), else the currency's code: EUR 12.50. */
    static String money(String currency, BigDecimal v) {
        String amount = String.format(java.util.Locale.US, "%,.2f", v.setScale(2, RoundingMode.HALF_UP));
        if (USD.equals(currency) || "$".equals(currency)) return "$" + amount;
        if ("¥".equals(currency)) return "¥" + amount;
        return currency + "\u00a0" + amount;
    }
}
