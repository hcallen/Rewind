package app.rewind;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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

        Part(String text, String url) {
            this.text = text;
            this.url = url;
        }

        boolean emote() {
            return url != null;
        }
    }

    /** A message ready to show: its pieces, with the pictures loaded. */
    static final class Rendered {
        final List<Part> parts;
        final Map<String, Bitmap> pictures;
        final boolean emoteOnly;

        Rendered(List<Part> parts, Map<String, Bitmap> pictures, boolean emoteOnly) {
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
    private static final long DISK_MAX = 24L << 20, DISK_KEEP = 16L << 20;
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
    static Map<String, String> words(Service service, String id) {
        if (id == null || id.isEmpty() || (service != Service.TWITCH && service != Service.KICK)) return Collections.emptyMap();
        Map<String, String> out = new HashMap<>();
        out.putAll(cachedDaily("7tv:global", Emotes::sevenTvGlobal));
        if (service == Service.TWITCH) {
            out.putAll(cachedDaily("twitch:global", () -> twitchList("chat/emotes/global")));
            out.putAll(cached("twitch:" + id, () -> twitchList("chat/emotes?broadcaster_id=" + Http.enc(id))));
            out.putAll(cached("7tv:twitch:" + id, () -> sevenTvUser("twitch", id)));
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
        return got;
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
     * so chat never waits on a picture. {@code id}: Twitch's numeric user id, or Kick's channel slug.
     */
    static void preload(Service service, String id) {
        if (id == null || id.isEmpty() || (service != Service.TWITCH && service != Service.KICK)) return;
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
                if (service == Service.KICK) urls.addAll(cached("kicklist:" + id, () -> kickList(id)).values());
                urls.addAll(words(service, id).values());
                for (String u : urls) {
                    if (pictures.get(u) != null || !fetching.add(u)) continue;
                    preloadPool.execute(() -> {
                        try {
                            picture(u);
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

    private static String pictureName(String url) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : h) sb.append(String.format(Locale.ROOT, "%02x", x));
            return sb.append(".png").toString();
        } catch (Exception e) {
            return Integer.toHexString(url.hashCode()) + ".png";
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

    /** Keeps the saved pictures to a few MB: the oldest go first. */
    private static void pruneDisk() {
        File probe = diskFile("pictures", "x");
        File[] files = probe == null ? null : probe.getParentFile().listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_MAX) return;
        java.util.Arrays.sort(files, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
        for (File f : files) {
            if (total <= DISK_KEEP) break;
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** Twitch's API (needs Twitch set up; nothing otherwise). */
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
        return "https://static-cdn.jtvnw.net/emoticons/v2/" + emoteId + "/static/dark/1.0";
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
            // A still picture: animated emotes show their first frame (the app stays light).
            String file = "1x.webp";
            JSONArray files = host.optJSONArray("files");
            if (files != null) {
                for (int k = 0; k < files.length(); k++) {
                    JSONObject f = files.optJSONObject(k);
                    if (f != null && "1x.webp".equals(J.str(f, "name"))) {
                        String st = J.str(f, "static_name");
                        if (!st.isEmpty()) file = st;
                    }
                }
            }
            out.put(name, (base.startsWith("//") ? "https:" + base : base) + "/" + file);
        }
        return out;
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
            if (p.emote()) {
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
        Map<String, Bitmap> got = new HashMap<>();
        for (Part p : parts) {
            if (!p.emote() || got.containsKey(p.url)) continue;
            Bitmap b = fetch ? picture(p.url) : pictures.get(p.url);
            if (b != null) got.put(p.url, b);
        }
        return new Rendered(parts, got, emoteOnly(parts));
    }

    /** From memory, else from disk, else downloaded (shrunk to chat size and saved). */
    private static Bitmap picture(String url) {
        Bitmap b = pictures.get(url);
        if (b != null) return b;
        File f = diskFile("pictures", pictureName(url));
        if (f != null && f.isFile()) {
            b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) {
                pictures.put(url, b);
                return b;
            }
        }
        Long bad = badPictures.get(url);
        if (bad != null && System.currentTimeMillis() - bad < FAIL_TTL_MS) return null;
        try {
            b = shrink(Http.getSmall(url, 512 * 1024, 4000));
        } catch (Exception e) {
            b = null;
        }
        if (b == null) {
            badPictures.put(url, System.currentTimeMillis());
            return null;
        }
        pictures.put(url, b);
        if (f != null) {
            try (FileOutputStream out = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (Exception ignored) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        return b;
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

    /** The line as shown: the name in its colour and bold, then the message with its emote pictures. */
    static SpannableStringBuilder spannable(Context c, String user, int color, Rendered m, float textSp) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        b.append(user);
        b.setSpan(new ForegroundColorSpan(color), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new StyleSpan(Typeface.BOLD), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append("  ");
        int h = Math.round(textSp * c.getResources().getDisplayMetrics().scaledDensity * 1.6f);
        for (Part p : m.parts) {
            Bitmap bmp = p.emote() ? m.pictures.get(p.url) : null;
            if (bmp == null) {
                b.append(p.text);
                continue;
            }
            int start = b.length();
            b.append(p.text.isEmpty() ? "￼" : p.text);
            BitmapDrawable d = new BitmapDrawable(c.getResources(), bmp);
            int w = Math.max(1, Math.round(h * (bmp.getWidth() / (float) Math.max(1, bmp.getHeight()))));
            d.setBounds(0, 0, w, h);
            b.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }
}
