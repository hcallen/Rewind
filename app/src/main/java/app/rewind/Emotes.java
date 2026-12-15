package app.rewind;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.StyleSpan;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chat emotes as pictures, for live chat and chat replay alike.
 * - Twitch: the channel's and the global emotes from Twitch's API (plus the emotes Twitch marks in each
 *   message, which covers subscriber emotes from other channels).
 * - Kick: the emotes Kick writes into each message as {@code [emote:id:name]}.
 * - 7TV: the channel's and the global 7TV emotes, on both.
 * - BetterTTV and FrankerFaceZ: the channel's and the global ones, on Twitch.
 * Animated emotes move (Android 9 and up; a still first frame before that).
 * Lists are cached per channel for half an hour; pictures in a small shared cache. Network calls block:
 * call {@link #words} and {@link #render} off the main thread, then {@link #spannable} on it.
 */
final class Emotes {
    private Emotes() {
    }

    /** A piece of a message: plain text, or an emote picture (its name kept as the text). */
    static final class Part {
        final String text;
        final String url;
        /** The line's support ("💰 $5"), not something said: see {@link Support}. */
        final boolean support;

        Part(String text, String url) {
            this(text, url, false);
        }

        Part(String text, String url, boolean support) {
            this.text = text;
            this.url = url;
            this.support = support;
        }

        boolean emote() {
            return url != null;
        }
    }

    /** A loaded picture: a still one, or a moving one (shared by every line that shows it). */
    static final class Pic {
        final Bitmap still;
        final Drawable moving;
        final int w, h;

        Pic(Bitmap still) {
            this.still = still;
            this.moving = null;
            w = still.getWidth();
            h = still.getHeight();
        }

        Pic(Drawable moving) {
            this.still = null;
            this.moving = moving;
            w = Math.max(1, moving.getIntrinsicWidth());
            h = Math.max(1, moving.getIntrinsicHeight());
        }
    }

    /** A message ready to show: its pieces, with the pictures loaded. */
    static final class Rendered {
        final List<Part> parts;
        final Map<String, Pic> pictures;
        final boolean emoteOnly;
        /** Shown before the name; may be null. */
        List<Part> badges;

        Rendered(List<Part> parts, Map<String, Pic> pictures, boolean emoteOnly) {
            this.parts = parts;
            this.pictures = pictures;
            this.emoteOnly = emoteOnly;
        }
    }

    private static final long LIST_TTL_MS = 30 * 60_000L;
    private static final long FAIL_TTL_MS = 5 * 60_000L;
    private static final Map<String, Map<String, String>> lists = new ConcurrentHashMap<>();
    private static final Map<String, Long> listAt = new ConcurrentHashMap<>();
    private static final Map<String, String> kickUserIds = new ConcurrentHashMap<>();
    private static final Map<String, Long> badPictures = new ConcurrentHashMap<>();
    /** Global emote lists change rarely: refreshed once a day (kept on disk between runs). */
    private static final long GLOBAL_TTL_MS = 24 * 3600_000L;
    /** Pictures are drawn at chat-line height, so they're kept no taller than this. */
    private static final int MAX_PICTURE_PX = 72;
    /** Pictures on disk (an emote's picture never changes): oldest go past this. */
    private static final long DISK_MAX = 48L << 20, DISK_KEEP = 32L << 20;
    /** Some animated emotes are big files (Kick's run to a few MB). */
    private static final int MAX_DOWNLOAD = 4 << 20;
    /** Loading ahead skips the biggest, so starting a stream stays light. */
    private static final int AHEAD_MAX = 1 << 20;
    /** Moving pictures kept ready (each holds its own decoder; the rest reopen from disk). */
    private static final LruCache<String, Drawable> moving = new LruCache<>(80);
    private static final LruCache<String, Bitmap> pictures = new LruCache<String, Bitmap>(
            (int) Math.min(8L << 20, Runtime.getRuntime().maxMemory() / 16)) { // the rest reload quickly from disk
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final Pattern KICK_EMOTE = Pattern.compile("\\[emote:(\\d+):([^\\]]*)\\]");

    // ---------------- emote lists ----------------

    /**
     * Word → picture for a channel's chat: global emotes, then the channel's own (which win).
     * {@code id}: Twitch's numeric user id, or Kick's channel slug. Never null; empty when nothing loaded.
     */
    // ---------------- Vaughn ----------------

    private static final String VAUGHN_PICS = "https://cdn.vaughnsoft.net/img/emoticons/";
    private static volatile Map<String, String> vaughn;
    private static final Pattern STICKER = Pattern.compile("https://s3-[a-z0-9-]+\\.vaughnsoft\\.net/klipy/[\\w/.-]+\\.(?:webp|gif|png)(?:#\\S*)?");

    /** Vaughn's emote codes ("(clap)", ":)", "KoRn" …) → picture file, from the list that comes with the app. */
    private static Map<String, String> vaughnEmotes() {
        Map<String, String> m = vaughn;
        if (m != null) return m;
        m = new HashMap<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                Provider.app.getAssets().open("vaughn_emotes.tsv"), java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                int tab = line.indexOf('\t');
                if (tab > 0) m.put(line.substring(0, tab), line.substring(tab + 1));
            }
        } catch (Exception ignored) {
        }
        vaughn = m;
        return m;
    }

    private static final java.util.regex.Pattern RUMBLE_CODE = java.util.regex.Pattern.compile(":([\\w+-]+)(?=:)");

    private static Map<String, String> rumbleEmotes(String chatId) {
        return cached("rumble:" + chatId, () -> RumbleProvider.chatEmotes(chatId));
    }

    /** A Rumble chat line split into text and emotes (":r+usa:"); may load the chat's emote list. */
    static List<Part> rumbleParts(String text, String chatId) {
        List<Part> out = new ArrayList<>();
        Map<String, String> m = rumbleEmotes(chatId);
        java.util.regex.Matcher c = RUMBLE_CODE.matcher(text);
        int from = 0, at = 0;
        while (at < text.length() && c.find(at)) {
            String url = m.get(c.group(1));
            if (url == null) {
                at = c.end(); // its last colon may begin the next code
                continue;
            }
            if (c.start() > from) out.add(new Part(text.substring(from, c.start()), null));
            out.add(new Part(text.substring(c.start(), c.end() + 1), url));
            from = at = c.end() + 1;
        }
        if (from < text.length()) out.add(new Part(text.substring(from), null));
        return out;
    }

    /** A Vaughn chat line split into text and emotes: "(code)" anywhere, other codes as whole words. */
    static List<Part> vaughnParts(String text) {
        Map<String, String> m = vaughnEmotes();
        List<Part> out = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        int n = text.length();
        for (int i = 0; i < n; ) {
            char ch = text.charAt(i);
            String code = null;
            if (ch == '(') {
                int close = text.indexOf(')', i + 1);
                if (close > i && close - i <= 40 && m.containsKey(text.substring(i, close + 1))) code = text.substring(i, close + 1);
            }
            if (code == null && !Character.isWhitespace(ch) && (i == 0 || Character.isWhitespace(text.charAt(i - 1)))) {
                int end = i;
                while (end < n && !Character.isWhitespace(text.charAt(end))) end++;
                String word = text.substring(i, end);
                if (m.containsKey(word)) code = word;
                else if (STICKER.matcher(word).matches()) {
                    // A GIF sticker is posted as its link: shown as the picture.
                    if (plain.length() > 0) {
                        out.add(new Part(plain.toString(), null));
                        plain.setLength(0);
                    }
                    int hash = word.indexOf('#');
                    out.add(new Part("GIF", hash > 0 ? word.substring(0, hash) : word));
                    i = end;
                    continue;
                }
            }
            if (code == null) {
                plain.append(ch);
                i++;
                continue;
            }
            if (plain.length() > 0) {
                out.add(new Part(plain.toString(), null));
                plain.setLength(0);
            }
            out.add(new Part(code, VAUGHN_PICS + m.get(code)));
            i += code.length();
        }
        if (plain.length() > 0) out.add(new Part(plain.toString(), null));
        return out;
    }

    static Map<String, String> words(Service service, String id) {
        if (id == null || id.isEmpty() || (service != Service.TWITCH && service != Service.KICK)) return Collections.emptyMap();
        Map<String, String> out = new HashMap<>();
        out.putAll(cachedDaily("7tv:global:moving", Emotes::sevenTvGlobal));
        if (service == Service.TWITCH) {
            out.putAll(cachedDaily("bttv:global", Emotes::bttvGlobal));
            out.putAll(cachedDaily("ffz:global", Emotes::ffzGlobal));
            out.putAll(cachedDaily("twitch:global:moving", () -> twitchList("chat/emotes/global")));
            out.putAll(cached("ffz:" + id, () -> ffzRoom(id)));
            out.putAll(cached("bttv:" + id, () -> bttvUser(id)));
            out.putAll(cached("7tv:twitch:" + id, () -> sevenTvUser("twitch", id)));
            out.putAll(cached("twitch:" + id, () -> twitchList("chat/emotes?broadcaster_id=" + Http.enc(id))));
        } else {
            out.putAll(cached("7tv:kick:" + id, () -> {
                String user = kickUserId(id);
                return user.isEmpty() ? Collections.emptyMap() : sevenTvUser("kick", user);
            }));
        }
        return out;
    }

    private interface Loader {
        Map<String, String> load() throws Exception;
    }

    private static Map<String, String> cached(String key, Loader loader) {
        Long at = listAt.get(key);
        Map<String, String> have = lists.get(key);
        long now = System.currentTimeMillis();
        if (have != null && at != null && now - at < (have.isEmpty() ? FAIL_TTL_MS : LIST_TTL_MS)) return have;
        Map<String, String> got;
        try {
            got = loader.load();
        } catch (Exception e) {
            got = null;
        }
        if (got == null) got = have != null ? have : Collections.emptyMap();
        lists.put(key, got);
        listAt.put(key, now);
        forgetOldChannels();
        return got;
    }

    /** Channel lists kept in memory; the longest-unused go first (each can hold a thousand emotes). */
    private static final int MAX_CHANNEL_LISTS = 40;

    private static void forgetOldChannels() {
        if (lists.size() <= MAX_CHANNEL_LISTS + 8) return; // + the few global lists, which load through cachedDaily
        String oldest = null;
        long oldestAt = Long.MAX_VALUE;
        for (Map.Entry<String, Long> e : listAt.entrySet()) {
            if (e.getKey().contains("global")) continue;
            if (e.getValue() < oldestAt) {
                oldestAt = e.getValue();
                oldest = e.getKey();
            }
        }
        if (oldest != null) {
            lists.remove(oldest);
            listAt.remove(oldest);
        }
    }

    /** A global list: from memory, else from disk while under a day old, else fetched (and saved). */
    private static Map<String, String> cachedDaily(String key, Loader loader) {
        Long at = listAt.get(key);
        Map<String, String> have = lists.get(key);
        long now = System.currentTimeMillis();
        if (have != null && !have.isEmpty() && at != null && now - at < GLOBAL_TTL_MS) return have;
        File f = diskFile("lists", key.replace(':', '_') + ".json");
        Map<String, String> disk = f == null ? null : readList(f);
        if (disk != null && !disk.isEmpty() && now - f.lastModified() < GLOBAL_TTL_MS) {
            lists.put(key, disk);
            listAt.put(key, f.lastModified());
            return disk;
        }
        Map<String, String> got;
        try {
            got = loader.load();
        } catch (Exception e) {
            got = null;
        }
        if (got != null && !got.isEmpty()) {
            if (f != null) writeList(f, got);
        } else {
            got = disk != null && !disk.isEmpty() ? disk : have; // offline: the last good one
            if (got == null) got = Collections.emptyMap();
            now -= GLOBAL_TTL_MS - FAIL_TTL_MS; // try again in a few minutes
        }
        lists.put(key, got);
        listAt.put(key, now);
        return got;
    }

    private static Map<String, String> readList(File f) {
        try {
            JSONObject o = new JSONObject(new String(readFile(f), StandardCharsets.UTF_8));
            Map<String, String> out = new HashMap<>();
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                out.put(k, o.optString(k));
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeList(File f, Map<String, String> m) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(new JSONObject(m).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    // ---------------- loading every picture up front ----------------

    private static final Map<String, Long> preloadedAt = new ConcurrentHashMap<>();
    private static final java.util.Set<String> fetching = ConcurrentHashMap.newKeySet();
    private static volatile boolean diskPruned;
    private static final java.util.concurrent.ExecutorService preloadPool = java.util.concurrent.Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); // video comes first
            r.run();
        }, "emote-preload");
        t.setDaemon(true);
        return t;
    });

    /**
     * Loads every emote picture the channel's chat can use (its own, the global ones, 7TV's), in the background,
     * so chat never waits on a picture. {@code id}: Twitch's numeric user id, Kick's channel slug, or a Rumble chat's number.
     */
    static void preload(Service service, String id) {
        if (id == null || id.isEmpty() || (service != Service.TWITCH && service != Service.KICK && service != Service.RUMBLE)) return;
        String key = service + ":" + id;
        Long at = preloadedAt.get(key);
        long now = System.currentTimeMillis();
        if (at != null && now - at < LIST_TTL_MS) return;
        preloadedAt.put(key, now);
        try {
            preloadPool.execute(() -> {
                if (!diskPruned) {
                    diskPruned = true;
                    pruneDisk();
                }
                java.util.LinkedHashSet<String> urls = new java.util.LinkedHashSet<>();
                if (service == Service.RUMBLE) urls.addAll(rumbleEmotes(id).values());
                if (service == Service.KICK) urls.addAll(cached("kicklist:" + id, () -> kickList(id)).values());
                urls.addAll(words(service, id).values());
                for (String u : urls) {
                    if (pictures.get(u) != null || moving.get(u) != null || !fetching.add(u)) continue;
                    preloadPool.execute(() -> {
                        try {
                            save(u);
                        } finally {
                            fetching.remove(u);
                        }
                    });
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    /** Kick's own emote list for a channel: its emotes, Kick's global ones and its emoji. */
    private static Map<String, String> kickList(String slug) throws Exception {
        JSONArray groups = (JSONArray) Http.getJson(KickProvider.SITE + "/emotes/" + Http.enc(slug));
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.optJSONObject(i);
            JSONArray list = g == null ? null : g.optJSONArray("emotes");
            if (list == null) continue;
            for (int k = 0; k < list.length(); k++) {
                JSONObject e = list.optJSONObject(k);
                if (e == null) continue;
                String eid = J.str(e, "id");
                if (!eid.isEmpty()) out.put(J.str(e, "name") + ":" + eid, kickPicture(eid));
            }
        }
        return out;
    }

    // ---------------- disk ----------------

    private static File diskFile(String dir, String name) {
        Context c = Provider.app;
        if (c == null) return null;
        File d = new File(c.getCacheDir(), "emotes/" + dir);
        if (!d.isDirectory() && !d.mkdirs()) return null;
        return new File(d, name);
    }

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static String pictureName(String url) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(url.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[h.length * 2];
            for (int i = 0; i < h.length; i++) {
                hex[i * 2] = HEX[(h[i] >> 4) & 15];
                hex[i * 2 + 1] = HEX[h[i] & 15];
            }
            return new String(hex);
        } catch (Exception e) {
            return Integer.toHexString(url.hashCode());
        }
    }

    private static byte[] readFile(File f) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream((int) Math.max(256, f.length()));
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    /** Where pictures are saved ("pictures" held still first frames only: removed). */
    private static final String PICS = "pics";

    /** Keeps the saved pictures to a few MB: the oldest go first. */
    private static void pruneDisk() {
        File old = diskFile("pictures", "x");
        File[] stale = old == null ? null : old.getParentFile().listFiles();
        if (stale != null) {
            for (File f : stale) //noinspection ResultOfMethodCallIgnored
                f.delete();
            //noinspection ResultOfMethodCallIgnored
            old.getParentFile().delete();
        }
        File probe = diskFile(PICS, "x");
        if (probe != null) pruneDir(probe.getParentFile(), DISK_MAX, DISK_KEEP);
    }

    /** Trimmed again after this many pictures are saved: a long chat brings a new profile picture with each chatter. */
    static final int PRUNE_EVERY = 300;
    private static final java.util.concurrent.atomic.AtomicInteger savedSincePrune = new java.util.concurrent.atomic.AtomicInteger();

    /** A picture was saved: trims the saved pictures in the background now and then. */
    private static void saved() {
        if (savedSincePrune.incrementAndGet() % PRUNE_EVERY != 0) return;
        try {
            preloadPool.execute(Emotes::pruneDisk);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    /** Above {@code max} bytes, deletes the oldest files until {@code keep} remain. */
    static void pruneDir(File dir, long max, long keep) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files != null) prune(files, max, keep);
    }

    static void prune(File[] files, long max, long keep) {
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= max) return;
        for (File f : CacheLimit.oldestFirst(files)) { // pictures are saved meanwhile: see oldestFirst
            if (total <= keep) break;
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** Twitch's API (needs Twitch set up; nothing otherwise). */
    /** Twitch's cheers anyone can use, for when Twitch can't be asked (not signed in). */
    static final String[] GLOBAL_CHEERS = {"cheer", "doodlecheer", "biblethump", "cheerwhal", "corgo", "scoops", "uni", "showlove", "party",
            "seemsgood", "pride", "kappa", "frankerz", "heyguys", "dansgame", "elegiggle", "trihard", "kreygasm", "4head", "swiftrage",
            "notlikethis", "failfish", "vohiyo", "pjsalt", "mrdestructoid", "bday", "ripcheer", "shamrock", "holidaycheer", "charity", "anon"};

    /**
     * The names of the cheers a Twitch channel's chat can use (lower case), global and its own: a past stream's chat writes
     * them as plain words ("Cheer100"), without the Bits they sent.
     */
    static java.util.Set<String> cheerNames(String channelId) {
        java.util.Set<String> out = new java.util.HashSet<>(java.util.Arrays.asList(GLOBAL_CHEERS));
        if (channelId == null || !channelId.matches("\\d+")) return out;
        out.addAll(cheermotes(channelId).keySet());
        return out;
    }

    /** Twitch's Bits gem (the plain "Cheer" at 1 Bit) as the channel's chat shows it: its picture's address, or null. */
    static String cheerGem(String channelId) {
        if (channelId == null || !channelId.matches("\\d+")) return null;
        String url = cheermotes(channelId).get("cheer");
        return url == null || url.isEmpty() ? null : url;
    }

    /** The channel's cheers (lower-case name → the picture of its 1-Bit tier, or empty), one call for names and pictures. */
    private static Map<String, String> cheermotes(String channelId) {
        return cached("cheers:" + channelId, () -> {
            Provider p = Provider.of(Service.TWITCH);
            Map<String, String> got = new HashMap<>();
            if (!(p instanceof TwitchProvider) || !p.ready()) return got;
            JSONArray a = ((TwitchProvider) p).api("bits/cheermotes?broadcaster_id=" + Http.enc(channelId)).optJSONArray("data");
            for (int i = 0; a != null && i < a.length(); i++) {
                String name = J.str(a.optJSONObject(i), "prefix").toLowerCase(java.util.Locale.ROOT);
                if (name.matches("[a-z0-9]{1,40}")) got.put(name, J.first(firstTier(a.optJSONObject(i)), ""));
            }
            return got;
        });
    }

    /**
     * A cheer's picture at its lowest tier (1 Bit), still (the moving one shrinks and drops each loop, so it never sits
     * centred on the text) and on a dark background: Twitch's answer, or null.
     */
    static String firstTier(JSONObject cheer) {
        JSONArray tiers = cheer == null ? null : cheer.optJSONArray("tiers");
        JSONObject low = null;
        for (int i = 0; tiers != null && i < tiers.length(); i++) {
            JSONObject t = tiers.optJSONObject(i);
            if (t != null && (low == null || t.optLong("min_bits") < low.optLong("min_bits"))) low = t;
        }
        JSONObject images = low == null ? null : low.optJSONObject("images"), dark = images == null ? null : images.optJSONObject("dark");
        return largest(dark == null ? null : dark.optJSONObject("static"));
    }

    /** The largest https picture of a cheer's sizes ("4" down to "1"), or null. */
    private static String largest(JSONObject sizes) {
        for (String scale : new String[]{"4", "3", "2", "1"}) {
            String url = sizes == null ? "" : J.str(sizes, scale);
            if (url.startsWith("https://")) return url;
        }
        return null;
    }

    private static Map<String, String> twitchList(String path) throws Exception {
        Provider p = Provider.of(Service.TWITCH);
        if (!(p instanceof TwitchProvider) || !p.ready()) return Collections.emptyMap();
        JSONArray a = ((TwitchProvider) p).api(path).optJSONArray("data");
        Map<String, String> out = new HashMap<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            String name = J.str(e, "name"), id = J.str(e, "id");
            if (name.isEmpty() || id.isEmpty()) continue;
            out.put(name, twitchPicture(id));
        }
        return out;
    }

    static String twitchPicture(String emoteId) {
        return "https://static-cdn.jtvnw.net/emoticons/v2/" + emoteId + "/default/dark/1.0"; // moving when it's animated
    }

    static String kickPicture(String emoteId) {
        return "https://files.kick.com/emotes/" + emoteId + "/fullsize";
    }

    private static Map<String, String> sevenTvGlobal() throws Exception {
        return sevenTvEmotes(Http.getJsonObject("https://7tv.io/v3/emote-sets/global").optJSONArray("emotes"));
    }

    private static Map<String, String> sevenTvUser(String platform, String userId) throws Exception {
        try {
            JSONObject set = Http.getJsonObject("https://7tv.io/v3/users/" + platform + "/" + Http.enc(userId)).optJSONObject("emote_set");
            return sevenTvEmotes(set == null ? null : set.optJSONArray("emotes"));
        } catch (Http.HttpError e) {
            if (e.code == 404) return new HashMap<>(); // the channel doesn't use 7TV
            throw e;
        }
    }

    private static Map<String, String> sevenTvEmotes(JSONArray a) {
        Map<String, String> out = new HashMap<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            String name = J.str(e, "name");
            JSONObject data = e.optJSONObject("data");
            JSONObject host = data == null ? null : data.optJSONObject("host");
            String base = host == null ? "" : J.str(host, "url");
            if (name.isEmpty() || base.isEmpty()) continue;
            String file = Build.VERSION.SDK_INT >= 28 ? "1x.webp" : "1x_static.webp"; // older Android: a still picture
            out.put(name, (base.startsWith("//") ? "https:" + base : base) + "/" + file);
        }
        return out;
    }

    private static Map<String, String> bttvGlobal() throws Exception {
        return bttvEmotes(new JSONArray(new String(Http.getSmall("https://api.betterttv.net/3/cached/emotes/global", 1 << 20, 10_000),
                StandardCharsets.UTF_8)), new HashMap<>());
    }

    private static Map<String, String> bttvUser(String twitchId) throws Exception {
        try {
            JSONObject o = Http.getJsonObject("https://api.betterttv.net/3/cached/users/twitch/" + Http.enc(twitchId));
            Map<String, String> out = bttvEmotes(o.optJSONArray("sharedEmotes"), new HashMap<>());
            return bttvEmotes(o.optJSONArray("channelEmotes"), out);
        } catch (Http.HttpError e) {
            if (e.code == 404) return new HashMap<>(); // the channel doesn't use BetterTTV
            throw e;
        }
    }

    private static Map<String, String> bttvEmotes(JSONArray a, Map<String, String> out) {
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            String code = J.str(e, "code"), id = J.str(e, "id");
            if (!code.isEmpty() && !id.isEmpty()) out.put(code, "https://cdn.betterttv.net/emote/" + id + "/1x");
        }
        return out;
    }

    private static Map<String, String> ffzGlobal() throws Exception {
        JSONObject o = Http.getJsonObject("https://api.frankerfacez.com/v1/set/global");
        JSONArray use = o.optJSONArray("default_sets");
        JSONObject sets = o.optJSONObject("sets");
        Map<String, String> out = new HashMap<>();
        if (use == null || sets == null) return out;
        for (int i = 0; i < use.length(); i++) ffzSet(sets.optJSONObject(use.optString(i)), out);
        return out;
    }

    private static Map<String, String> ffzRoom(String twitchId) throws Exception {
        try {
            JSONObject sets = Http.getJsonObject("https://api.frankerfacez.com/v1/room/id/" + Http.enc(twitchId)).optJSONObject("sets");
            Map<String, String> out = new HashMap<>();
            if (sets != null) for (java.util.Iterator<String> it = sets.keys(); it.hasNext(); ) ffzSet(sets.optJSONObject(it.next()), out);
            return out;
        } catch (Http.HttpError e) {
            if (e.code == 404) return new HashMap<>(); // the channel doesn't use FrankerFaceZ
            throw e;
        }
    }

    private static void ffzSet(JSONObject set, Map<String, String> out) {
        JSONArray a = set == null ? null : set.optJSONArray("emoticons");
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            String name = J.str(e, "name");
            JSONObject anim = Build.VERSION.SDK_INT >= 28 ? e.optJSONObject("animated") : null;
            JSONObject urls = anim != null ? anim : e.optJSONObject("urls");
            String url = urls == null ? "" : J.str(urls, "1");
            if (name.isEmpty() || url.isEmpty()) continue;
            out.put(name, url.startsWith("//") ? "https:" + url : url);
        }
    }

    /** 7TV knows Kick channels by Kick's user number, which Kick's channel page gives. */
    private static String kickUserId(String slug) {
        String have = kickUserIds.get(slug);
        if (have != null) return have;
        String id = "";
        try {
            JSONObject o = Http.getJsonObject(KickProvider.SITE + "/api/v2/channels/" + Http.enc(slug));
            long n = o.optLong("user_id");
            if (n > 0) id = String.valueOf(n);
        } catch (Exception ignored) {
        }
        if (!id.isEmpty()) kickUserIds.put(slug, id);
        return id;
    }

    // ---------------- messages ----------------

    /** Kick's message text: {@code [emote:id:name]} becomes the emote's picture. */
    static List<Part> kickParts(String raw) {
        List<Part> out = new ArrayList<>();
        Matcher m = KICK_EMOTE.matcher(raw == null ? "" : raw);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) out.add(new Part(raw.substring(last, m.start()), null));
            out.add(new Part(m.group(2), kickPicture(m.group(1))));
            last = m.end();
        }
        if (raw != null && last < raw.length()) out.add(new Part(raw.substring(last), null));
        return out;
    }

    /** Twitch IRC: the {@code emotes} tag ("25:0-4,12-16/1902:6-10") marks emotes by character position. */
    static List<Part> twitchParts(String text, String emotesTag) {
        List<Part> out = new ArrayList<>();
        if (emotesTag == null || emotesTag.isEmpty()) {
            out.add(new Part(text, null));
            return out;
        }
        // Positions count Unicode code points, not Java chars.
        int[] cps = text.codePoints().toArray();
        String[] at = new String[cps.length];
        int[] end = new int[cps.length];
        for (String group : emotesTag.split("/")) {
            int colon = group.indexOf(':');
            if (colon <= 0) continue;
            String id = group.substring(0, colon);
            for (String range : group.substring(colon + 1).split(",")) {
                int dash = range.indexOf('-');
                if (dash < 0) continue;
                try {
                    int s = Integer.parseInt(range.substring(0, dash)), e = Integer.parseInt(range.substring(dash + 1));
                    if (s >= 0 && e >= s && e < cps.length) {
                        at[s] = id;
                        end[s] = e;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < cps.length; i++) {
            if (at[i] != null) {
                if (plain.length() > 0) {
                    out.add(new Part(plain.toString(), null));
                    plain.setLength(0);
                }
                out.add(new Part(new String(cps, i, end[i] - i + 1), twitchPicture(at[i])));
                i = end[i];
            } else plain.appendCodePoint(cps[i]);
        }
        if (plain.length() > 0) out.add(new Part(plain.toString(), null));
        return out;
    }

    /** Splits the plain text into words and turns the ones in {@code words} into emote pictures. */
    static List<Part> withWords(List<Part> parts, Map<String, String> words) {
        if (words == null || words.isEmpty()) return parts;
        List<Part> out = new ArrayList<>();
        for (Part p : parts) {
            if (p.emote() || p.support) { // its words aren't the sender's: none of them is an emote
                out.add(p);
                continue;
            }
            String t = p.text;
            StringBuilder plain = new StringBuilder();
            int i = 0;
            while (i < t.length()) {
                int j = i;
                while (j < t.length() && !Character.isWhitespace(t.charAt(j))) j++;
                if (j > i) {
                    String w = t.substring(i, j);
                    String url = words.get(w);
                    if (url != null) {
                        if (plain.length() > 0) {
                            out.add(new Part(plain.toString(), null));
                            plain.setLength(0);
                        }
                        out.add(new Part(w, url));
                    } else plain.append(w);
                }
                int k = j;
                while (k < t.length() && Character.isWhitespace(t.charAt(k))) k++;
                plain.append(t, j, k);
                i = k;
            }
            if (plain.length() > 0) out.add(new Part(plain.toString(), null));
        }
        return out;
    }

    /** Nothing but emotes, emoji and spaces (for "hide emote-only messages"). */
    static boolean emoteOnly(List<Part> parts) {
        boolean any = false;
        StringBuilder rest = new StringBuilder();
        for (Part p : parts) {
            if (p.emote()) any = true;
            else rest.append(p.text);
        }
        String r = rest.toString().trim();
        if (r.isEmpty()) return any;
        return ChatSource.onlyEmoji(r);
    }

    /** Loads the message's pictures (blocking). A picture that won't load shows as its name. */
    static Rendered render(List<Part> parts) {
        return render(parts, true);
    }

    /** {@code fetch} false: only pictures already loaded (when chat is running behind). */
    static Rendered render(List<Part> parts, boolean fetch) {
        return render(parts, fetch, null);
    }

    static Rendered render(List<Part> parts, boolean fetch, List<Part> badges) {
        Map<String, Pic> got = new HashMap<>();
        load(parts, fetch, got);
        if (badges != null) load(badges, fetch, got);
        Rendered r = new Rendered(parts, got, emoteOnly(parts));
        r.badges = badges;
        return r;
    }

    private static void load(List<Part> parts, boolean fetch, Map<String, Pic> got) {
        for (Part p : parts) {
            if (!p.emote() || got.containsKey(p.url)) continue;
            Pic b = fetch ? picture(p.url) : inMemory(p.url);
            if (b != null) got.put(p.url, b);
        }
    }

    /** Twitch's picture for a badge ("subscriber/12"): the channel's own, else Twitch's; null when there's none. */
    static String twitchBadge(String badge, String channelId) {
        String own = channelId == null || channelId.isEmpty() ? null
                : cached("badges:twitch:" + channelId, () -> twitchBadgeList("chat/badges?broadcaster_id=" + Http.enc(channelId))).get(badge);
        return own != null ? own : cachedDaily("badges:twitch", () -> twitchBadgeList("chat/badges/global")).get(badge);
    }

    private static Map<String, String> twitchBadgeList(String path) throws Exception {
        JSONArray sets = ((TwitchProvider) Provider.of(Service.TWITCH)).api(path).optJSONArray("data");
        Map<String, String> out = new HashMap<>();
        for (int i = 0; sets != null && i < sets.length(); i++) {
            JSONObject set = sets.optJSONObject(i);
            JSONArray versions = set == null ? null : set.optJSONArray("versions");
            for (int k = 0; versions != null && k < versions.length(); k++) {
                JSONObject v = versions.optJSONObject(k);
                String url = v == null ? "" : J.first(J.str(v, "image_url_4x"), J.str(v, "image_url_2x"));
                if (url.startsWith("https://")) out.put(J.str(set, "set_id") + "/" + J.str(v, "id"), url);
            }
        }
        return out;
    }

    /** A Kick channel's own subscriber badges: months → picture. */
    static Map<String, String> kickSubBadges(String slug) {
        if (slug == null || slug.isEmpty()) return Collections.emptyMap();
        return cached("kickbadges:" + slug, () -> {
            JSONArray a = Http.getJsonObject(KickProvider.SITE + "/api/v2/channels/" + Http.enc(slug)).optJSONArray("subscriber_badges");
            Map<String, String> out = new HashMap<>();
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject b = a.optJSONObject(i), pic = b == null ? null : b.optJSONObject("badge_image");
                String src = pic == null ? "" : J.str(pic, "src");
                if (src.startsWith("https://") && b.optInt("months") > 0) out.put(String.valueOf(b.optInt("months")), src);
            }
            return out;
        });
    }

    /** An emote picture for elsewhere on screen (Chat stats): from memory, or null. */
    static Pic cached(String url) {
        return url == null || url.isEmpty() ? null : inMemory(url);
    }

    /** Loads an emote picture (memory, disk or download): off the main thread. Null when it can't. */
    static Pic fetch(String url) {
        try {
            return url == null || url.isEmpty() ? null : picture(url);
        } catch (Exception e) {
            return null;
        }
    }

    private static Pic inMemory(String url) {
        Bitmap b = pictures.get(url);
        if (b == null && Badges.isDrawn(url)) pictures.put(url, b = Badges.draw(url));
        if (b != null) return new Pic(b);
        Drawable d = moving.get(url);
        return d == null ? null : new Pic(d);
    }

    /** From memory, else from disk, else downloaded (shrunk to chat size and saved). */
    private static Pic picture(String url) {
        Pic have = inMemory(url);
        if (have != null) return have;
        String name = pictureName(url);
        File still = diskFile(PICS, name + ".png"), anim = diskFile(PICS, name + ".anim");
        if (still != null && still.isFile()) {
            Bitmap b = BitmapFactory.decodeFile(still.getPath());
            if (b != null) {
                pictures.put(url, b);
                return new Pic(b);
            }
        }
        if (anim != null && anim.isFile()) {
            Drawable d = Build.VERSION.SDK_INT >= 28 ? animate(ImageDecoder.createSource(anim)) : null;
            if (d != null) {
                moving.put(url, d);
                return new Pic(d);
            }
            //noinspection ResultOfMethodCallIgnored
            anim.delete(); // not readable after all: fetched again below
        }
        Long bad = badPictures.get(url);
        if (bad != null && System.currentTimeMillis() - bad < FAIL_TTL_MS) return null;
        byte[] bytes;
        try {
            bytes = Http.getSmall(url, MAX_DOWNLOAD, 8000);
        } catch (Exception e) {
            bytes = null;
        }
        if (bytes != null && Build.VERSION.SDK_INT >= 28 && moves(bytes)) {
            Drawable d;
            if (anim != null && writeFile(anim, bytes)) d = animate(ImageDecoder.createSource(anim)); // read from disk as it plays
            else d = animate(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes)));
            if (d != null) {
                moving.put(url, d);
                return new Pic(d);
            }
            if (anim != null) //noinspection ResultOfMethodCallIgnored
                anim.delete();
        }
        Bitmap b = bytes == null ? null : shrink(bytes);
        if (b == null) {
            badPictures.put(url, System.currentTimeMillis());
            return null;
        }
        pictures.put(url, b);
        saveStill(still, b);
        return new Pic(b);
    }

    /** For loading ahead: makes sure the picture is on disk, without opening moving ones. */
    private static void save(String url) {
        String name = pictureName(url);
        File still = diskFile(PICS, name + ".png"), anim = diskFile(PICS, name + ".anim");
        if (still == null || still.isFile() || anim.isFile()) return;
        Long bad = badPictures.get(url);
        if (bad != null && System.currentTimeMillis() - bad < FAIL_TTL_MS) return;
        try {
            byte[] bytes = Http.getSmall(url, AHEAD_MAX, 8000);
            if (Build.VERSION.SDK_INT >= 28 && moves(bytes)) {
                writeFile(anim, bytes);
                return;
            }
            Bitmap b = shrink(bytes);
            if (b != null) {
                pictures.put(url, b);
                saveStill(still, b);
                return;
            }
        } catch (Http.TooLarge big) {
            return; // loaded when someone first uses it
        } catch (Exception ignored) {
        }
        badPictures.put(url, System.currentTimeMillis());
    }

    private static void saveStill(File f, Bitmap b) {
        if (f == null) return;
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
            saved();
        } catch (Exception ignored) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private static boolean writeFile(File f, byte[] bytes) {
        File tmp = new File(f.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(bytes);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(f)) return false;
        saved();
        return true;
    }

    /**
     * A playing copy of a moving picture, its own (one drawable can't show at two sizes): Android's copy where it
     * makes one, else decoded again from its file on disk; null when there's neither.
     */
    static Drawable ownCopy(String url, Pic pic) {
        if (pic == null || pic.moving == null) return null;
        Drawable.ConstantState cs = pic.moving.getConstantState();
        if (cs != null) {
            Drawable d = cs.newDrawable();
            if (d instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable) d).start();
            return d;
        }
        if (Build.VERSION.SDK_INT < 28) return null; // older Android shows still pictures only
        File anim = diskFile(PICS, pictureName(url) + ".anim");
        return anim != null && anim.isFile() ? animate(ImageDecoder.createSource(anim)) : null; // animated pictures have no copy of their own
    }

    /** A moving picture at chat size, playing; null when it doesn't move or won't open. */
    @android.annotation.TargetApi(28)
    private static Drawable animate(ImageDecoder.Source source) {
        try {
            Drawable d = ImageDecoder.decodeDrawable(source, (decoder, info, src) -> {
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                if (h > MAX_PICTURE_PX) decoder.setTargetSize(Math.max(1, Math.round(w * MAX_PICTURE_PX / (float) h)), MAX_PICTURE_PX);
            });
            if (!(d instanceof AnimatedImageDrawable)) return null;
            ((AnimatedImageDrawable) d).start(); // drawn by the screen's own thread: no work for the app per frame
            return d;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** An animated GIF or WebP (more than one frame), from its first bytes. */
    static boolean moves(byte[] b) {
        if (b == null || b.length < 32) return false;
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P')
            return b[12] == 'V' && b[13] == 'P' && b[14] == '8' && b[15] == 'X' && (b[20] & 0x02) != 0;
        if (b[0] != 'G' || b[1] != 'I' || b[2] != 'F') return false;
        int i = 13;
        if ((b[10] & 0x80) != 0) i += 3 * (1 << ((b[10] & 7) + 1));
        int frames = 0;
        while (i < b.length) {
            int t = b[i] & 0xff;
            if (t == 0x21) { // extension: label, then blocks
                i += 2;
            } else if (t == 0x2C) { // a frame
                if (++frames > 1) return true;
                if (i + 9 >= b.length) return false;
                int packed = b[i + 9] & 0xff;
                i += 10;
                if ((packed & 0x80) != 0) i += 3 * (1 << ((packed & 7) + 1));
                i++; // LZW code size
            } else return false; // the end, or something unexpected
            while (i < b.length) { // data blocks up to an empty one
                int n = b[i] & 0xff;
                i += 1 + n;
                if (n == 0) break;
            }
        }
        return false;
    }

    /** Decodes no taller than chat needs (Kick's are 128 px; a line is about 50). */
    private static Bitmap shrink(byte[] bytes) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (o.outHeight / (sample * 2) >= MAX_PICTURE_PX) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (b == null || b.getHeight() <= MAX_PICTURE_PX) return b;
        int w = Math.max(1, Math.round(b.getWidth() * MAX_PICTURE_PX / (float) b.getHeight()));
        Bitmap s = Bitmap.createScaledBitmap(b, w, MAX_PICTURE_PX, true);
        if (s != b) b.recycle();
        return s;
    }

    /** A picture drawn round, {@code size} px across (profile pictures in chat, streams in the merged chat). */
    static Drawable round(Context c, Bitmap still, int size) {
        androidx.core.graphics.drawable.RoundedBitmapDrawable r = androidx.core.graphics.drawable.RoundedBitmapDrawableFactory.create(c.getResources(), still);
        r.setCircular(true);
        r.setAntiAlias(true);
        r.setBounds(0, 0, size, size);
        return r;
    }

    /** The line as shown: badges (when on), the name in its colour and bold, then the message with its emote pictures. */
    static SpannableStringBuilder spannable(Context c, String user, int color, Rendered m, Store store) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        float textPx = store.chatSize() * c.getResources().getDisplayMetrics().scaledDensity;
        if (m.badges != null) for (Part p : m.badges) {
            Pic pic = m.pictures.get(p.url);
            if (pic == null) continue;
            boolean avatar = Badges.AVATAR.equals(p.text);
            int size = Math.round(textPx * (avatar ? 1.3f : 1.1f));
            Drawable d;
            if (avatar) { // a profile picture: round, its still picture
                if (pic.still == null) continue;
                d = round(c, pic.still, size);
            } else { // a moving picture is shared with other lines at emote size, so a badge uses a copy of its own
                d = pic.moving == null ? new BitmapDrawable(c.getResources(), pic.still) : ownCopy(p.url, pic);
                if (d == null) continue;
                d.setBounds(0, 0, Math.max(1, Math.round(size * (pic.w / (float) pic.h))), size);
            }
            b.append("\uFFFC");
            b.setSpan(new Badges.Span(d, Math.round(textPx * (avatar ? 0.35f : 0.25f)), avatar ? store::chatAvatars : store::chatBadges),
                    b.length() - 1, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int name = b.length();
        b.append(user);
        b.setSpan(new ForegroundColorSpan(color), name, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new StyleSpan(Typeface.BOLD), name, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append("  ");
        int h = Math.round(textPx * 1.6f);
        int supportFrom = -1; // the support label so far: one Label over all of it, pictures included
        for (Part p : m.parts) {
            if (supportFrom >= 0 && !p.support) {
                b.setSpan(new Support.Label(), supportFrom, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                supportFrom = -1;
            }
            if (p.support && supportFrom < 0) supportFrom = b.length();
            Pic pic = p.emote() ? m.pictures.get(p.url) : null;
            if (pic == null) {
                b.append(p.text);
                continue;
            }
            int start = b.length();
            b.append(p.text.isEmpty() ? "￼" : p.text);
            if (p.support) { // the channel's own picture for it, as big as a badge
                Drawable d = pic.moving == null ? new BitmapDrawable(c.getResources(), pic.still) : ownCopy(p.url, pic);
                if (d == null) continue; // its emoji stays
                int size = Math.round(textPx * 1.1f);
                d.setBounds(0, 0, Math.max(1, Math.round(size * (pic.w / (float) pic.h))), size);
                b.setSpan(new Badges.Span(d, 0, () -> true), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            Drawable d = pic.moving != null ? pic.moving : new BitmapDrawable(c.getResources(), pic.still);
            int w = Math.max(1, Math.round(h * (pic.w / (float) pic.h)));
            d.setBounds(0, 0, w, h);
            b.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (supportFrom >= 0) b.setSpan(new Support.Label(), supportFrom, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b;
    }
}
