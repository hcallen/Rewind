package app.rewind;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Chat stats' Support earnings: what viewers paid for each kind of support and, after the service's cut, about what
 * the streamer gets. Rough: the actual payout varies with taxes, app-store fees, region and the streamer's contract.
 * The rates are each service's published ones (checked 2026-12-14; look them up again now and then before a release).
 */
final class Earnings {
    private Earnings() {
    }

    /**
     * One kind of support: what was paid ({@code gross}) and about what the streamer gets: from {@code net} to
     * {@code netHigh} where the cut depends on the streamer's deal (Twitch), the same where it doesn't.
     */
    static final class Item {
        final String label, currency;
        final BigDecimal gross, net, netHigh;

        Item(String label, String currency, BigDecimal gross, BigDecimal net) {
            this(label, currency, gross, net, net);
        }

        Item(String label, String currency, BigDecimal gross, BigDecimal net, BigDecimal netHigh) {
            this.label = label;
            this.currency = currency;
            this.gross = gross;
            this.net = net;
            this.netHigh = netHigh;
        }
    }

    static final String USD = "USD";

    /** Twitch subs by tier (Prime, Tier 1, 2, 3), gifted ones alike: US web prices. Prime pays the streamer a flat
     *  $2.25; the others between the standard 50% and Partner Plus's 70%, depending on the streamer's deal. */
    static final BigDecimal[] TWITCH_PRICE = {d("2.25"), d("5.99"), d("9.99"), d("24.99")};
    static final BigDecimal TWITCH_SHARE_LOW = d("0.50"), TWITCH_SHARE_HIGH = d("0.70");
    /**
     * What one of a service's own support units is worth, all of it the streamer's: a Twitch Bit, a cent; a KICK, about
     * a cent. Viewers buy them in packs for a little more (Twitch's 100 Bits are $1.40), but that is the service's
     * price for the units, not a cut of what was given: a cheer is counted at what the streamer gets for it.
     */
    static final BigDecimal BIT_WORTH = d("0.01"), KICK_WORTH = d("0.01");
    /** Kick subs ($5, gifted alike) with a 95% share. */
    static final BigDecimal KICK_SUB_PRICE = d("5.00"), KICK_SUB_PAYOUT = d("4.75");
    /** The streamer's share of paid messages: YouTube's Super Chats and Stickers, Rumble's rants, Odysee's tips. */
    static final BigDecimal YOUTUBE_SHARE = d("0.70"), RUMBLE_SHARE = d("0.80"), ODYSEE_SHARE = d("1");

    private static BigDecimal d(String s) {
        return new BigDecimal(s);
    }

    /** {@code n} of a kind sold at {@code price}, of which the streamer gets {@code payout}; null for none. */
    static Item count(String label, long n, BigDecimal price, BigDecimal payout) {
        if (n <= 0) return null;
        BigDecimal k = BigDecimal.valueOf(n);
        return new Item(label, USD, price.multiply(k), payout.multiply(k));
    }

    /** {@code n} support units (Bits, KICKs) each {@code worth} to the streamer, who gets all of it; null for none. */
    static Item units(String label, long n, BigDecimal worth) {
        return count(label, n, worth, worth);
    }

    /** Twitch subs counted by tier (Prime, Tier 1, 2, 3); null for none. */
    static Item tiers(String label, long[] byTier) {
        BigDecimal gross = BigDecimal.ZERO, low = BigDecimal.ZERO, high = BigDecimal.ZERO;
        long n = 0;
        for (int i = 0; i < byTier.length && i < TWITCH_PRICE.length; i++) {
            BigDecimal paid = TWITCH_PRICE[i].multiply(BigDecimal.valueOf(Math.max(0, byTier[i])));
            gross = gross.add(paid);
            low = low.add(i == 0 ? paid : paid.multiply(TWITCH_SHARE_LOW)); // Prime: flat, whatever the deal
            high = high.add(i == 0 ? paid : paid.multiply(TWITCH_SHARE_HIGH));
            n += Math.max(0, byTier[i]);
        }
        return n == 0 ? null : new Item(label, USD, gross, low, high);
    }

    /** Amounts paid (by currency), of which the streamer gets {@code share}: one item per currency. */
    static void shares(List<Item> out, String label, Map<String, BigDecimal> byCurrency, BigDecimal share) {
        for (Map.Entry<String, BigDecimal> e : byCurrency.entrySet()) {
            if (e.getValue().signum() > 0) out.add(new Item(label, e.getKey(), e.getValue(), e.getValue().multiply(share)));
        }
    }

    /** Cents paid in US dollars, of which the streamer gets {@code share}; null for none. */
    static Item cents(String label, long cents, BigDecimal share) {
        if (cents <= 0) return null;
        BigDecimal v = BigDecimal.valueOf(cents, 2);
        return new Item(label, USD, v, v.multiply(share));
    }

    /**
     * "Subs $11.98 → ~$5.99–$8.39  ·  Bits $1.00  ·  Total $12.98 → ~$6.99–$9.39": each kind with what was
     * paid and about what the streamer gets, then the total where it's all one currency and more than one kind. Its
     * parts, each starting with its kind's name (for its icon); empty for none.
     */
    static List<String> parts(List<Item> items, boolean compact) {
        List<String> parts = new ArrayList<>();
        BigDecimal gross = BigDecimal.ZERO, net = BigDecimal.ZERO, high = BigDecimal.ZERO;
        String currency = null;
        boolean one = true;
        int n = 0;
        for (Item it : items) {
            if (it == null) continue;
            n++;
            parts.add(I18n.t(it.label) + (compact ? "\u00a0" : " ") + pair(it.currency, it.gross, it.net, it.netHigh));
            if (currency != null && !currency.equals(it.currency)) one = false;
            currency = it.currency;
            gross = gross.add(it.gross);
            net = net.add(it.net);
            high = high.add(it.netHigh);
        }
        if (n > 1 && one) parts.add(I18n.t("Total") + (compact ? "\u00a0" : " ") + pair(currency, gross, net, high));
        return parts;
    }

    /**
     * "$5.99 → ~$3.00", or a range where the cut depends on the streamer: "$5.99 → ~$3.00–$4.19". Just "$5.00" when
     * the streamer gets all of it (Bits, KICKs, Odysee tips).
     */
    private static String pair(String currency, BigDecimal gross, BigDecimal low, BigDecimal high) {
        String lo = money(currency, low), hi = money(currency, high), paid = money(currency, gross);
        if (lo.equals(hi) && lo.equals(paid)) return paid;
        return paid + " → ~" + (lo.equals(hi) ? lo : lo + "–" + hi);
    }

    /** $12.50 for US dollars (and an unqualified $), else the currency's code: EUR 12.50. */
    static String money(String currency, BigDecimal v) {
        String amount = String.format(java.util.Locale.US, "%,.2f", v.setScale(2, RoundingMode.HALF_UP));
        if (USD.equals(currency) || "$".equals(currency)) return "$" + amount;
        if ("¥".equals(currency)) return "¥" + amount;
        return currency + "\u00a0" + amount;
    }
}
