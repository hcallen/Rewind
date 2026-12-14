package app.rewind;

import java.util.ArrayList;
import java.util.List;

/** Settings → History & storage's clear-up choices, shared by the TV and the phone &amp; computer page so they always match. */
final class HistoryActions {
    static final class Item {
        final String id, group, label, note;
        final boolean any;
        final Runnable run;

        Item(String id, String group, String label, String note, boolean any, Runnable run) {
            this.id = id;
            this.group = group;
            this.label = label;
            this.note = note;
            this.any = any;
            this.run = run;
        }
    }

    private HistoryActions() {
    }

    /** In order; {@code group} is null for the first few (no heading). */
    static List<Item> items(Store store) {
        return items(store, ChatStatsHistory.all().length());
    }

    static List<Item> items(Store store, int saved) {
        int cont = store.continueWatching().size(), later = store.watchLater().size(),
                recent = store.recentChannels().size(), searches = store.recentSearches().size();
        List<Item> out = new ArrayList<>();
        // Each with how much room it takes on the TV, so you can see what's worth clearing.
        out.add(new Item("continue", null, "Clear Continue watching",
                I18n.streams(cont) + " · " + Stats.size(store.continueBytes()) + " · " + I18n.t("past streams start from the beginning again"), cont > 0, store::clearContinueWatching));
        out.add(new Item("recent", null, "Clear Recently watched", I18n.channels(recent) + " · " + Stats.size(store.recentBytes()), recent > 0, store::clearRecentChannels));
        out.add(new Item("watchlater", null, "Clear Watch later", I18n.streams(later) + " · " + Stats.size(store.watchLaterBytes()), later > 0, store::clearWatchLater));
        out.add(new Item("searches", null, "Clear recent searches", I18n.searches(searches) + " · " + Stats.size(store.searchesBytes()), searches > 0, store::clearSearches));
        out.add(new Item("all", "Everything", "Clear all watch history",
                I18n.t("Continue watching, resume points, \"watched\" marks and Recently watched") + " · " + Stats.size(store.historyBytes()), true, () -> {
            store.clearWatchHistory();
            store.clearRecentChannels();
        }));
        out.add(new Item("stats", "Everything", "Reset stats", I18n.t("Watch time, streaks, top channels and categories") + " · " + Stats.size(Stats.storedBytes()), true, Stats::reset));
        out.add(new Item("chatstats", "Chat stats", "Clear saved chat stats", I18n.streams(saved) + " · " + Stats.size(ChatStatsHistory.bytes()),
                saved > 0, ChatStatsHistory::clear));
        return out;
    }

    static Item find(Store store, String id) {
        for (Item i : items(store)) if (i.id.equals(id)) return i;
        return null;
    }
}
