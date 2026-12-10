package app.rewind;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Imports followed Kick and Rumble (plus YouTube/Twitch) channels pasted or uploaded from a
 * computer or phone browser: supports Kick's followed-page JSON, Rumble's saved subscriptions
 * HTML, channel URLs, or plain lists of usernames.
 */
final class Importer {
    private static final Pattern RUMBLE_HREF = Pattern.compile(
            "href=[\"'](?:https?://(?:www\\.)?rumble\\.com)?/((?:c|user)/[^\"'/?#&\\s]+)[\"'][^>]*>(.*?)</a>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern RUMBLE_URL = Pattern.compile(
            "(?:https?://)?(?:www\\.)?rumble\\.com/((?:c|user)/[^\"'/?#&\\s]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern KICK_URL = Pattern.compile(
            "(?:https?://)?(?:www\\.)?kick\\.com/([\\w-]{2,})(?:[/?#\\s\"']|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern YT_URL = Pattern.compile(
            "(?:https?://)?(?:www\\.|m\\.)?youtube\\.com/((?:@|channel/)[^\"'/?#&\\s]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern YT_ID = Pattern.compile("UC[\\w-]{22}");
    private static final Pattern TWITCH_URL = Pattern.compile(
            "(?:https?://)?(?:www\\.)?twitch\\.tv/([\\w]{2,})(?:[/?#\\s\"']|$)", Pattern.CASE_INSENSITIVE);

    private static final String[] KICK_IGNORE = {
            "following", "browse", "categories", "category", "api", "stream", "video", "videos",
            "terms", "privacy", "dmca", "about", "help", "support", "settings", "dashboard", "popout", "auth", "login"
    };

    private Importer() {
    }

    /** Parses text/JSON/HTML and follows every valid channel found. Returns a human summary. */
    static String run(String raw, String defaultService) {
        if (raw == null || raw.trim().isEmpty()) return "Nothing to import — paste links, usernames, JSON or HTML first.";
        String text = raw.trim();
        Store store = new Store(Provider.app);
        Map<String, Channel> found = new LinkedHashMap<>();

        // 1. Kick followed-page JSON (or any JSON array/object containing Kick channels)
        if ((text.startsWith("{") || text.startsWith("[")) && parseKickJson(text, found)) {
            return saveAll(store, found, false);
        }

        // 2. YouTube subscriptions: Google Takeout's subscriptions.csv, or a NewPipe / LibreTube /
        //    FreeTube subscriptions export (JSON, or FreeTube's one-object-per-line .db file).
        if (parseTakeoutCsv(text, found) || parseYouTubeJson(text, found)) {
            return saveAll(store, found, false);
        }

        // 2. Saved Rumble subscriptions HTML (or HTML containing rumble.com/c/... links)
        if (text.contains("<") && (text.contains("rumble.com") || text.contains("/c/") || text.contains("/user/"))) {
            parseRumbleHtml(text, found);
        }

        // 3. Kick/Rumble/YouTube/Twitch URLs anywhere in the text
        if (found.isEmpty()) {
            parseUrls(text, found);
        }

        // 4. Plain usernames (one per line or comma-separated) when a service was chosen
        if (found.isEmpty()) {
            Service svc = "kick".equalsIgnoreCase(defaultService) ? Service.KICK
                    : "rumble".equalsIgnoreCase(defaultService) ? Service.RUMBLE : null;
            if ("twitch".equalsIgnoreCase(defaultService)) {
                if (!Provider.of(Service.TWITCH).ready()) return "Set up Twitch first: add your client ID, then sign in on the TV (Settings → Twitch).";
                for (String token : text.split("[\\r\\n,;]+")) {
                    String login = token.trim().replaceFirst("^@", "").replaceFirst("(?i)^(https?://)?(www\\.)?twitch\\.tv/", "");
                    if (login.length() < 2 || login.contains(" ")) continue;
                    try {
                        for (Channel c : Provider.of(Service.TWITCH).search(login)) {
                            if (c.login.equalsIgnoreCase(login)) {
                                found.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
                                break;
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (found.isEmpty()) return "Couldn't find those Twitch channels.";
                return saveAll(store, found, false);
            }
            if ("youtube".equalsIgnoreCase(defaultService)) {
                // @handles, one per line: each is looked up.
                for (String token : text.split("[\\r\\n,;]+")) {
                    String h = token.trim();
                    if (h.length() < 2 || h.contains(" ")) continue;
                    try {
                        String id = YT_ID.matcher(h).matches() ? h : ((YouTubeProvider) Provider.of(Service.YOUTUBE)).resolve(h.startsWith("@") ? h : "@" + h);
                        Channel c = youtube(id, "", "");
                        found.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
                    } catch (Exception ignored) {
                    }
                }
                if (found.isEmpty()) return "Couldn't find those YouTube channels.";
                return saveAll(store, found, false);
            }
            if (svc == null) {
                return "Couldn't tell which service those names are from. Pick Kick, Rumble or YouTube in the list, or paste full links or an export file.";
            }
            for (String token : text.split("[\\r\\n,;]+")) {
                String name = token.trim().replaceFirst("^@", "");
                if (name.length() < 2 || name.contains(" ")) continue;
                Channel c = new Channel();
                c.service = svc;
                if (svc == Service.KICK) {
                    c.id = name;
                    c.login = name;
                    c.name = name;
                } else {
                    String path = (name.startsWith("c/") || name.startsWith("user/")) ? name : "c/" + name;
                    c.id = path;
                    c.login = path;
                    c.name = path.substring(path.indexOf('/') + 1);
                }
                found.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
            }
        }

        if (found.isEmpty()) return "No channels found in what you pasted.";
        return saveAll(store, found, found.size() <= 20);
    }

    private static boolean parseKickJson(String text, Map<String, Channel> out) {
        try {
            Object r = new JSONTokener(text).nextValue();
            JSONArray items = null;
            if (r instanceof JSONArray) items = (JSONArray) r;
            else if (r instanceof JSONObject) {
                JSONObject o = (JSONObject) r;
                items = o.optJSONArray("channels");
                if (items == null) items = o.optJSONArray("data");
            }
            if (items == null || items.length() == 0) return false;
            int added = 0;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                JSONObject ch = it.optJSONObject("channel");
                JSONObject user = it.optJSONObject("user");
                if (user == null && ch != null) user = ch.optJSONObject("user");
                String slug = J.first(J.str(it, "channel_slug"), J.str(it, "slug"), ch == null ? "" : J.str(ch, "slug"));
                if (slug.isEmpty()) continue;
                Channel c = new Channel();
                c.service = Service.KICK;
                c.id = slug;
                c.login = slug;
                c.name = J.first(J.str(it, "user_username"), J.str(it, "username"),
                        user == null ? "" : J.str(user, "username"), slug);
                c.avatar = J.first(J.str(it, "profile_picture"), J.str(it, "profile_pic"), J.str(it, "profilePic"),
                        user == null ? "" : J.first(J.str(user, "profile_pic"), J.str(user, "profilePic")));
                out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
                added++;
            }
            return added > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void parseRumbleHtml(String html, Map<String, Channel> out) {
        Matcher m = RUMBLE_HREF.matcher(html);
        while (m.find()) {
            String path = m.group(1);
            if (path.endsWith("/live") || path.endsWith("/videos") || path.endsWith("/livestreams")) {
                path = path.substring(0, path.lastIndexOf('/'));
            }
            if (path.indexOf('/') < 0 || path.length() < 4) continue;
            String label = J.html(m.group(2).replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim());
            String key = ("RUMBLE:" + path).toLowerCase(Locale.ROOT);
            Channel c = out.get(key);
            if (c == null) {
                c = new Channel();
                c.service = Service.RUMBLE;
                c.id = path;
                c.login = path;
                c.name = path.substring(path.indexOf('/') + 1);
                out.put(key, c);
            }
            if (!label.isEmpty() && label.length() < 60 && !label.equalsIgnoreCase("Subscribe") && !label.equalsIgnoreCase("Subscribed")) {
                c.name = label;
            }
        }
    }

    private static void parseUrls(String text, Map<String, Channel> out) {
        Matcher rm = RUMBLE_URL.matcher(text);
        while (rm.find()) {
            String path = rm.group(1);
            Channel c = new Channel();
            c.service = Service.RUMBLE;
            c.id = path;
            c.login = path;
            c.name = path.substring(path.indexOf('/') + 1);
            out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
        }
        Matcher km = KICK_URL.matcher(text);
        while (km.find()) {
            String slug = km.group(1);
            if (isKickNav(slug)) continue;
            Channel c = new Channel();
            c.service = Service.KICK;
            c.id = slug;
            c.login = slug;
            c.name = slug;
            out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
        }
        Matcher ym = YT_URL.matcher(text);
        while (ym.find()) {
            Matcher uc = YT_ID.matcher(ym.group(1));
            if (ym.group(1).startsWith("channel/") && uc.find()) {
                Channel c = youtube(uc.group(), "", "");
                out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
                continue;
            }
            try {
                String id = ((YouTubeProvider) Provider.of(Service.YOUTUBE)).resolve(ym.group(1));
                Channel c = Provider.of(Service.YOUTUBE).channel(id);
                if (!c.id.isEmpty()) out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
            } catch (Exception ignored) {
            }
        }
        if (Provider.of(Service.TWITCH).ready()) {
            Matcher tm = TWITCH_URL.matcher(text);
            while (tm.find()) {
                String login = tm.group(1);
                try {
                    for (Channel c : Provider.of(Service.TWITCH).search(login)) {
                        if (c.login.equalsIgnoreCase(login)) {
                            out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
                            break;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static Channel youtube(String id, String name, String avatar) {
        Channel c = new Channel();
        c.service = Service.YOUTUBE;
        c.id = id;
        c.login = id;
        c.name = name.isEmpty() ? id : name;
        c.avatar = avatar;
        return c;
    }

    /** Takeout: "Channel Id,Channel Url,Channel Title" (the title may be quoted and hold commas). */
    private static boolean parseTakeoutCsv(String text, Map<String, Channel> out) {
        int before = out.size();
        for (String line : text.split("\\r?\\n")) {
            String[] f = line.split(",", 3);
            if (f.length < 3 || !YT_ID.matcher(f[0].trim()).matches()) continue;
            String title = f[2].trim();
            if (title.length() >= 2 && title.startsWith("\"") && title.endsWith("\"")) title = title.substring(1, title.length() - 1).replace("\"\"", "\"");
            Channel c = youtube(f[0].trim(), title, "");
            out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
        }
        return out.size() > before;
    }

    private static boolean parseYouTubeJson(String text, Map<String, Channel> out) {
        int before = out.size();
        String t = text.trim();
        if (!t.startsWith("{") && !t.startsWith("[")) return false;
        try {
            walk(new JSONTokener(t).nextValue(), out);
        } catch (Exception e) {
            for (String line : t.split("\\r?\\n")) { // FreeTube .db: one JSON object per line
                try {
                    walk(new JSONTokener(line.trim()).nextValue(), out);
                } catch (Exception ignored) {
                }
            }
        }
        return out.size() > before;
    }

    /** Any object naming a YouTube channel ID (in url / channelId / id / channel_id) is one subscription. */
    private static void walk(Object o, Map<String, Channel> out) {
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) walk(a.opt(i), out);
        } else if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            // NewPipe marks YouTube as service 0; skip its other services.
            boolean otherService = j.has("service_id") && j.optInt("service_id", 0) != 0;
            String ref = J.first(J.str(j, "url"), J.str(j, "channelId"), J.str(j, "channel_id"), J.str(j, "id"));
            Matcher m = YT_ID.matcher(ref);
            if (!otherService && m.find() && (ref.length() == 24 || ref.contains("youtube.com/channel/"))) {
                Channel c = youtube(m.group(), J.first(J.str(j, "name"), J.str(j, "title"), J.str(j, "channelName"), J.str(j, "author")),
                        J.first(J.str(j, "thumbnail"), J.str(j, "avatar"), J.str(j, "avatarUrl")));
                if (!c.avatar.startsWith("http")) c.avatar = "";
                out.putIfAbsent(c.key().toLowerCase(Locale.ROOT), c);
                return;
            }
            for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) walk(j.opt(it.next()), out);
        }
    }

    private static boolean filledThisRun;

    /** Once per app start: looks up the picture of any followed channel that has none. */
    static void fillMissingPictures(Store store) {
        if (filledThisRun) return;
        filledThisRun = true;
        List<Channel> list = new ArrayList<>();
        for (Store.Followed f : store.allFollowed()) {
            if (!f.avatar.isEmpty() || !Provider.of(f.service).ready()) continue;
            Channel c = new Channel();
            c.service = f.service;
            c.id = f.id;
            c.login = f.id;
            c.name = f.name;
            list.add(c);
        }
        enrichLater(store, list);
    }

    /** Fills in pictures (and names) of followed channels in the background; there may be hundreds. */
    private static void enrichLater(Store store, List<Channel> list) {
        if (list.isEmpty()) return;
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            for (Channel c : list) pool.execute(() -> {
                try {
                    Channel full = Provider.of(c.service).channel(c.id);
                    // Saved on the main thread, like every other change to follows, so none is lost.
                    if (full != null && !full.name.isEmpty()) main.post(() -> store.refreshFollowed(full));
                } catch (Exception ignored) {
                }
            });
            pool.shutdown();
            try {
                pool.awaitTermination(30, java.util.concurrent.TimeUnit.MINUTES);
            } catch (InterruptedException ignored) {
            }
            main.post(() -> {
                android.app.Activity a = App.current();
                if (a instanceof MainActivity) ((MainActivity) a).picturesUpdated();
            });
        }, "import-pictures").start();
    }

    private static boolean isKickNav(String slug) {
        String s = slug.toLowerCase(Locale.ROOT);
        for (String ig : KICK_IGNORE) if (ig.equals(s)) return true;
        return false;
    }

    private static String saveAll(Store store, Map<String, Channel> found, boolean enrich) {
        int added = 0, existing = 0;
        List<Channel> list = new ArrayList<>(found.values());
        List<Channel> pictures = new ArrayList<>();
        for (Channel c : list) {
            if (store.isFollowed(c)) {
                existing++;
                continue;
            }
            if (enrich && (c.service == Service.KICK || c.service == Service.RUMBLE)) {
                try {
                    Channel full = Provider.of(c.service).channel(c.id);
                    if (full != null && !full.name.isEmpty()) c = full;
                } catch (Exception e) {
                    if (c.service == Service.RUMBLE && c.id.startsWith("c/")) {
                        // Some Rumble creators live at /user/<name> instead of /c/<name>.
                        try {
                            Channel alt = Provider.of(Service.RUMBLE).channel("user/" + c.id.substring(2));
                            if (alt != null && !alt.name.isEmpty()) c = alt;
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            store.follow(c);
            if (c.service == Service.YOUTUBE && (c.avatar.isEmpty() || c.name.equals(c.id))) pictures.add(c);
            added++;
        }
        enrichLater(store, pictures);
        if (added == 0) return existing == 1 ? "That channel was already followed." : "All " + existing + " channels were already followed.";
        return "Imported " + added + " channel" + (added == 1 ? "" : "s")
                + (existing > 0 ? " (" + existing + " already followed)" : "") + ".";
    }
}
