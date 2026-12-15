package app.rewind;

import java.util.List;

/**
 * The player's Chat menu, one for every player and service: Chat shown or hidden, then a "Chat options" sub-menu
 * (position, width, text size, filters), chat stats and chat on your phone. Back from each sub-menu returns to the
 * menu it came from, on the row it came from.
 */
final class ChatMenu {
    private final StreamView v;

    ChatMenu(StreamView v) {
        this.v = v;
    }

    /** The "💬  Chat" row of the live or past options menu. */
    Sheet.Row row(boolean live) {
        return new Sheet.Row("💬  Chat", "Manage chat settings", () -> show(live), false);
    }

    void show(boolean live) {
        Sheet.show(v.a, live ? "Live chat" : "Chat replay", rows -> {
            if (live) liveRows(rows);
            else replayRows(rows);
        }).onBack(() -> v.reopenMenu("💬  Chat"));
    }

    private void options(boolean live) {
        Sheet.show(v.a, "Chat options", rows -> {
            rows.add(new Sheet.Row("📍  Chat position", ChatLayout.label(ChatLayout.menuPlace(v.store)), () -> Ui.choiceSheet(v.a, "Chat position",
                    ChatLayout.menuLabels(), ChatLayout.menuIndex(v.store), i -> {
                        ChatLayout.menuSet(v.store, i);
                        apply(live);
                    }, back(live, true, "📍")), false));
            rows.add(new Sheet.Row("↔  Chat width", ChatLayout.sizeLabel(v.store.chatArea()), () -> Ui.choiceSheet(v.a, "Chat width",
                    ChatLayout.sizeLabels(), v.store.chatArea(), i -> {
                        v.store.setChatArea(i);
                        apply(live);
                    }, back(live, true, "↔")), false));
            if (live || v.ownReplayPanel()) lookRows(rows, live);
            else { // a page's own chat replay (YouTube): only its badges, profile pictures and support
                rows.add(badgesRow(live));
                if (v.hasAvatars()) rows.add(avatarsRow(live));
                Video video = v.video();
                if (video != null) v.addSupportRow(rows, video.service, true);
            }
        }).onBack(back(live, false, "⚙"));
    }

    /** Back to the Chat menu, or to Chat options, on a row. */
    private Runnable back(boolean live, boolean toOptions, String rowStart) {
        return () -> {
            if (toOptions) options(live);
            else show(live);
            Sheet s = Sheet.current(v.a);
            if (s != null) s.focusRow(rowStart);
        };
    }

    private void apply(boolean live) {
        if (live) v.applyLiveChat();
        else v.applyReplayChat();
    }

    private void liveRows(List<Sheet.Row> rows) {
        Channel c = v.channel();
        LiveChat lc = v.liveChatView();
        if (c.live) rows.add(new Sheet.Row("💬  Live chat", v.store.liveChat() ? "Shown" : "Hidden", () -> {
            v.store.setLiveChat(!v.store.liveChat());
            v.relayout();
        }, true));
        if (c.live && lc != null) rows.add(optionsRow(true));
        ChatStats stats = v.chatStatsView();
        if (lc != null && stats != null && c.live && c.service.liveChat())
            rows.add(stats.row(c.service, false, back(true, false, "📈"), () -> stats.live(c)));
        rows.add(new Sheet.Row("📱  Chat on your phone", "A QR code to open the channel and chat there",
                () -> Sheet.qr(v.a, "Chat on your phone", c.name, SiteLinks.link(c), back(true, false, "📱")), false));
    }

    private void replayRows(List<Sheet.Row> rows) {
        if (!v.replayChatHere()) return;
        rows.add(new Sheet.Row("💬  Chat replay", v.store.chatVisible() ? "Shown" : "Hidden", v::toggleReplayChat, true));
        rows.add(optionsRow(false));
        ChatStats stats = v.chatStatsView();
        Video video = v.video();
        if (stats != null && video != null)
            rows.add(stats.row(video.service, true, back(false, false, "📈"), () -> stats.past(video, v.replayChatSource())));
    }

    private Sheet.Row optionsRow(boolean live) {
        return new Sheet.Row("⚙  Chat options", "Position, size and filters", () -> options(live), false);
    }

    /** Text size and what chat leaves out, for the app's own chat panels. */
    private void lookRows(List<Sheet.Row> rows, boolean live) {
        rows.add(textSizeRow(live));
        rows.add(new Sheet.Row("😀  Emote-only messages", v.store.hideEmoteOnly() ? "Hidden" : "Shown", () -> {
            v.store.setHideEmoteOnly(!v.store.hideEmoteOnly());
            v.refreshChatFilters();
        }, true));
        rows.add(new Sheet.Row("🤖  Bots & !commands", v.store.hideBots() ? "Hidden" : "Shown", () -> {
            v.store.setHideBots(!v.store.hideBots());
            v.refreshChatFilters();
        }, true));
        Channel c = v.channel();
        Video video = v.video();
        LiveChat lc = v.liveChatView();
        if (live && c != null) v.addSupportRow(rows, c.service, false);
        else if (!live && video != null) v.addSupportRow(rows, video.service, true);
        if (live && lc != null && c != null && c.service == Service.TWITCH)
            rows.add(new Sheet.Row("🛡  Messages moderators remove", v.store.showRemoved() ? "Shown" : "Hidden", () -> {
                v.store.setShowRemoved(!v.store.showRemoved());
                v.refreshChatFilters();
            }, true));
        if (v.hasBadges()) rows.add(badgesRow(live));
        if (v.hasAvatars()) rows.add(avatarsRow(live));
    }

    private Sheet.Row avatarsRow(boolean live) {
        return new Sheet.Row("👤  Profile pictures", v.store.chatAvatars() ? "Shown" : "Hidden", () -> {
            v.store.setChatAvatars(!v.store.chatAvatars());
            v.refreshChatFilters();
            apply(live);
        }, true);
    }

    private Sheet.Row badgesRow(boolean live) {
        return new Sheet.Row("🏷  Chat badges", v.store.chatBadges() ? "Shown" : "Hidden", () -> {
            v.store.setChatBadges(!v.store.chatBadges());
            v.refreshChatFilters();
            apply(live);
        }, true);
    }

    private Sheet.Row textSizeRow(boolean live) {
        return new Sheet.Row("🔠  Chat text size", Options.chatSizeName(v.store.chatSize()), () -> {
            int[] steps = Options.CHAT_SIZES;
            int now = 1;
            String[] names = new String[steps.length];
            for (int k = 0; k < steps.length; k++) {
                if (steps[k] == v.store.chatSize()) now = k;
                names[k] = Options.chatSizeName(steps[k]);
            }
            Ui.choiceSheet(v.a, "Chat text size", names, now, i -> {
                v.store.setChatSize(steps[i]);
                v.chatTextSizeChanged();
                apply(live);
            }, back(live, true, "🔠"));
        }, false);
    }
}
