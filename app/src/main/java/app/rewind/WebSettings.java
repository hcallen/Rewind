package app.rewind;

import android.app.Activity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * The settings the phone & computer page shows and changes, the same choices as Settings on the TV.
 * Left on the TV: row order, hidden channels, clearing history, and Twitch & keys (which have their own tabs).
 */
final class WebSettings {
    private WebSettings() {
    }

    /** One setting: a switch, a list of choices, or a line of text. */
    private static final class Item {
        final String id, label, note, type;
        final Supplier<String> get;
        final Consumer<String> set;
        final String[][] options; // {value, label}

        Item(String id, String label, String note, String type, Supplier<String> get, Consumer<String> set, String[][] options) {
            this.id = id;
            this.label = label;
            this.note = note;
            this.type = type;
            this.get = get;
            this.set = set;
            this.options = options;
        }
    }

    private static final class Group {
        final String id, title, desc;
        final List<Item> items = new ArrayList<>();

        Group(String id, String title, String desc) {
            this.id = id;
            this.title = title;
            this.desc = desc;
        }

        Group bool(String id, String label, String note, Supplier<Boolean> get, Consumer<Boolean> set) {
            items.add(new Item(id, label, note, "bool", () -> String.valueOf(get.get()), v -> set.accept(Boolean.parseBoolean(v)), null));
            return this;
        }

        Group choice(String id, String label, String note, String[][] options, Supplier<String> get, Consumer<String> set) {
            items.add(new Item(id, label, note, "choice", get, v -> {
                for (String[] o : options) if (o[0].equals(v)) { set.accept(v); return; }
            }, options));
            return this;
        }

        Group ints(String id, String label, String note, int[] steps, IntFunction<String> name, Supplier<Integer> get, Consumer<Integer> set) {
            String[][] o = new String[steps.length][];
            for (int i = 0; i < steps.length; i++) o[i] = new String[]{String.valueOf(steps[i]), name.apply(steps[i])};
            return choice(id, label, note, o, () -> String.valueOf(get.get()), v -> set.accept(Integer.parseInt(v)));
        }

        Group text(String id, String label, String note, Supplier<String> get, Consumer<String> set) {
            items.add(new Item(id, label, note, "text", get, set, null));
            return this;
        }
    }

    private static List<Group> groups(Store s) {
        List<Group> out = new ArrayList<>();

        String[][] menuLangs = new String[I18n.CODES.length][];
        for (int i = 0; i < I18n.CODES.length; i++) menuLangs[i] = new String[]{I18n.CODES[i], I18n.name(I18n.CODES[i])};
        String[][] streamLangs = new String[Provider.LANGUAGES.length + 1][];
        streamLangs[0] = new String[]{"", "Any language"};
        for (int i = 0; i < Provider.LANGUAGES.length; i++) streamLangs[i + 1] = new String[]{Provider.LANGUAGES[i], Provider.languageName(Provider.LANGUAGES[i])};
        out.add(new Group("language", "Language", "The language of Rewind's menus, and of the live streams in your lists.")
                .choice("lang", "Menu language", "The language of Rewind's menus on the TV", menuLangs, s::language, v -> {
                    s.setLanguage(v);
                    I18n.set(Provider.app, v);
                })
                .choice("streamLang", "Live stream language", "For live lists in Search and multi-view. Kick and Twitch say what language a stream is in; streams on the other services always show.",
                        streamLangs, Provider::language, Provider::setLanguage));

        Group services = new Group("services", "Services", "Choose whose streams appear in Continue watching, Following, Live now, Search and multi-view.");
        for (Service x : Service.values()) {
            String note = Provider.of(x).ready() ? null : Provider.of(x).notReadyReason();
            services.bool("svc_" + x.name(), x.label, note, () -> Provider.shown(x), on -> Provider.setShown(x, on));
        }
        out.add(services);

        IntFunction<String> limitName = n -> n == 0 ? "No limit" : I18n.streams(n);
        List<String> starts = new ArrayList<>(Arrays.asList("home", "last"));
        for (Store.Lineup l : s.lineups()) starts.add("lineup:" + l.name);
        String[][] startOpts = new String[starts.size()][];
        for (int i = 0; i < starts.size(); i++) startOpts[i] = new String[]{starts.get(i), SettingsActivity.startLabel(starts.get(i))};
        Group home = new Group("home", "Home screen", "What the home screen shows. Move rows up or down in Settings on the TV.")
                .choice("startScreen", "When Rewind starts", "What opens first", startOpts, s::startScreen, s::setStartScreen)
                .bool("watchTogether", "Watch together card in Live now", "A one-click multi-view card when 2+ followed channels are live", s::watchTogetherCard, s::setWatchTogetherCard)
                .ints("continueLimit", "Continue watching: how many", "Most recently watched first", Store.CONTINUE_COUNTS, limitName, s::continueLimit, s::setContinueLimit)
                .ints("recentLimit", "Recently watched: how many", "Most recently watched first", Store.RECENT_COUNTS, I18n::channels, s::recentLimit, s::setRecentLimit)
                .ints("pastCount", "Past streams: how many", "Past streams per service on the home screen", Store.PAST_COUNTS, I18n::streams, s::pastCount, s::setPastCount)
                .ints("pastDays", "Past streams: how far back", "Leave out older streams", Store.PAST_DAYS, SettingsActivity::pastDaysLabel, s::pastDays, s::setPastDays)
                .ints("pastPerService", "Past streams: most from one service", "So one service doesn't crowd out the others", Store.PAST_PER_SERVICE, limitName, s::pastPerService, s::setPastPerService)
                .ints("groupTotal", "Group rows: how many", "Each group's newest streams, live first", Store.GROUP_TOTALS, limitName, s::groupTotal, s::setGroupTotal)
                .ints("groupPerStreamer", "Group rows: per streamer", "So one streamer doesn't fill the row", Store.GROUP_PER_STREAMER, I18n::streams, s::groupPerStreamer, s::setGroupPerStreamer);
        for (String row : s.homeRows()) {
            home.bool("row_" + row, "Show " + Store.homeRowLabel(row), null, () -> s.homeRowShown(row), on -> s.setHomeRowShown(row, on));
        }
        out.add(home);

        out.add(new Group("watching", "Watching", "Playing past streams and how video looks.")
                .bool("autoNext", "Play the next past stream", "When one ends", s::autoNext, s::setAutoNext)
                .bool("captions", "Closed captions", "Subtitles on YouTube videos and streams, in your TV's language when there are some", s::captions, s::setCaptions)
                .ints("seekStep", "Seek step", "How far each tap of ◀ or ▶ jumps in a past stream", new int[]{10, 15, 30}, n -> n + " s", s::seekStepSec, s::setSeekStepSec)
                .ints("maxQuality", "Highest quality", "For a single stream; lower it on a slow connection", new int[]{0, 1080, 720, 480, 360},
                        q -> q == 0 ? "Best available" : q + "p", s::maxQuality, s::setMaxQuality));

        float[] catchUps = {1.25f, 1.5f, 1.75f, 2f};
        String[][] catchOpts = new String[catchUps.length][];
        for (int i = 0; i < catchUps.length; i++) catchOpts[i] = new String[]{String.valueOf(catchUps[i]), StreamView.speedLabel(catchUps[i])};
        String[] sorts = {"viewers", "newest", "name"};
        String[][] sortOpts = new String[sorts.length][];
        for (int i = 0; i < sorts.length; i++) sortOpts[i] = new String[]{sorts[i], SettingsActivity.liveSortLabel(sorts[i])};
        out.add(new Group("live", "Live streams", "Joining, catching up and finding live streams.")
                .choice("catchUp", "Catch-up speed", "How fast \"Catch up to live\" plays until you reach live", catchOpts, () -> {
                    float now = s.catchUpSpeed();
                    for (float f : catchUps) if (Math.abs(f - now) < 0.01f) return String.valueOf(f);
                    return String.valueOf(now);
                }, v -> s.setCatchUpSpeed(Float.parseFloat(v)))
                .bool("alerts", "Pop-up when a channel you follow goes live", "A small card in the corner that says who just went live. While you're watching, press OK to switch to them or hold OK to add them beside your stream.", Alerts::enabled, Alerts::setEnabled)
                .choice("liveSort", "Live now order", "On the home screen", sortOpts, s::liveSort, s::setLiveSort)
                .bool("chatQr", "Chat QR code on live streams", "A code in the corner: scan it to open the channel and chat on your phone", s::chatQr, s::setChatQr));

        String[] posLabels = ChatLayout.labels();
        String[][] posOpts = new String[ChatLayout.PLACES.length][];
        for (int i = 0; i < posOpts.length; i++) posOpts[i] = new String[]{ChatLayout.PLACES[i], posLabels[i]};
        String[] sizeLabels = ChatLayout.sizeLabels();
        String[][] sizeOpts = new String[sizeLabels.length][];
        for (int i = 0; i < sizeOpts.length; i++) sizeOpts[i] = new String[]{String.valueOf(i), sizeLabels[i]};
        out.add(new Group("chat", "Chat", "Live chat and past-stream chat replay.")
                .bool("liveChat", "Live chat", "Show chat on live streams", s::liveChat, s::setLiveChat)
                .bool("chatReplay", "Chat replay on past streams", "Synchronized chat replay on past streams (Kick, Twitch and YouTube)", s::chatVisible, s::setChatVisible)
                .bool("hypeMap", "Hype map", "Kick past streams: how busy chat was, drawn over the seek bar", s::hypeMap, s::setHypeMap)
                .choice("chatPosition", "Chat position", "At a side, beside or over the video; or floating in a corner", posOpts, () -> ChatLayout.place(s), v -> ChatLayout.setPlace(s, v))
                .choice("chatWidth", "Chat width", "How wide the chat panel is", sizeOpts, () -> String.valueOf(s.chatArea()), v -> s.setChatArea(Integer.parseInt(v)))
                .ints("chatSize", "Chat text size", "Chat drawn by Rewind", new int[]{11, 13, 16, 19}, SettingsActivity::chatSizeLabel, s::chatSize, s::setChatSize)
                .bool("chatBadges", "Chat badges", "Moderator, VIP, subscriber and other badges before names (Kick and Twitch chat, and YouTube chat replay)", s::chatBadges, s::setChatBadges)
                .bool("hideEmoteOnly", "Hide emote-only messages", "Messages with only emotes or emoji", s::hideEmoteOnly, s::setHideEmoteOnly)
                .bool("hideBots", "Hide bots & !commands", "Nightbot, StreamElements and others, and messages starting with !", s::hideBots, s::setHideBots)
                .text("hiddenChatters", "Hidden chatters", "Messages from these usernames never show. Separate names with commas.", s::hiddenChattersText, s::setHiddenChatters));

        out.add(new Group("more", "Stats & updates", null)
                .ints("reminder", "Watch-time reminder", "A pop-up once a day when you've watched that long", new int[]{0, 1, 2, 3, 4},
                        h -> h == 0 ? "Off" : "After " + h + (h == 1 ? " hour" : " hours"), Stats::reminderHours, Stats::setReminderHours)
                .bool("autoUpdate", "Check for updates automatically", "Once a day when Rewind opens", Updater::autoCheck, Updater::setAutoCheck));
        return out;
    }

    /** Every group with its settings and their current values. */
    static JSONObject json() throws JSONException {
        Store s = new Store(Provider.app);
        JSONArray gs = new JSONArray();
        for (Group g : groups(s)) {
            JSONArray items = new JSONArray();
            for (Item it : g.items) {
                JSONObject o = new JSONObject().put("id", it.id).put("label", I18n.t(it.label)).put("type", it.type).put("value", it.get.get());
                if (it.note != null) o.put("note", I18n.t(it.note));
                if (it.options != null) {
                    JSONArray opts = new JSONArray();
                    for (String[] op : it.options) opts.put(new JSONArray().put(op[0]).put(I18n.t(op[1])));
                    o.put("options", opts);
                }
                items.put(o);
            }
            JSONObject go = new JSONObject().put("id", g.id).put("title", I18n.t(g.title)).put("items", items);
            if (g.desc != null) go.put("desc", I18n.t(g.desc));
            gs.put(go);
        }
        return new JSONObject().put("groups", gs);
    }

    /** Applies {id: value} pairs from the page; an error message, or null. */
    static String apply(String body) {
        JSONObject in;
        try {
            in = new JSONObject(body);
        } catch (JSONException e) {
            return "Bad request";
        }
        Store s = new Store(Provider.app);
        // At least one service stays on.
        int on = 0;
        for (Service x : Service.values()) {
            String k = "svc_" + x.name();
            if (in.has(k) ? in.optBoolean(k) : Provider.shown(x)) on++;
        }
        if (on == 0) return "Keep at least one service";
        boolean restart = false;
        for (Group g : groups(s)) {
            for (Item it : g.items) {
                if (!in.has(it.id)) continue;
                String v = String.valueOf(in.opt(it.id));
                if (v.equals(it.get.get())) continue;
                try {
                    it.set.accept(v);
                } catch (RuntimeException ignored) { // a value that doesn't fit is skipped
                }
                if (g.id.equals("language") || g.id.equals("services") || g.id.equals("home")) restart = true;
            }
        }
        final boolean redraw = restart;
        PhoneLink.onMain(() -> {
            // Settings, and the home screen and Search when what they show changed, redraw now; a playing stream isn't interrupted.
            Activity a = App.current();
            if (a == null || a.isFinishing()) return;
            if (a instanceof SettingsActivity || (redraw && (a instanceof MainActivity || a instanceof SearchActivity))) a.recreate();
        });
        return null;
    }
}
