package app.rewind;

import android.graphics.Color;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small JSON and text helpers shared by the providers. */
final class J {
    private J() {}

    /** optString turns JSON null into "null"; this doesn't. */
    static String str(JSONObject o, String key) {
        if (o == null || o.isNull(key)) return "";
        Object v = o.opt(key);
        return v == null ? "" : String.valueOf(v);
    }

    static long parseLong(Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) {
            try {
                return Long.parseLong(((String) v).replaceAll("[^0-9]", ""));
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    private static final java.util.regex.Pattern COUNT = java.util.regex.Pattern.compile("([\\d.,]+)\\s*([KMB])?", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern DURATION_PART = java.util.regex.Pattern.compile("(\\d+)([HhMmSsDd])");

    /**
     * A count as sites write it, words around it allowed: "1,234", "1.2K", "3,4 M watching", "17K watching". Without a
     * unit, separators are thousands; with one, the separator is the decimal point.
     */
    static long count(String s) {
        if (s == null) return 0;
        java.util.regex.Matcher m = COUNT.matcher(s);
        if (!m.find()) return 0;
        String n = m.group(1);
        String unit = m.group(2) == null ? "" : m.group(2).toUpperCase(Locale.ROOT);
        double d;
        try {
            d = unit.isEmpty() ? Double.parseDouble(n.replace(",", "").replace(".", "")) : Double.parseDouble(n.replace(",", "."));
        } catch (NumberFormatException e) {
            return 0;
        }
        return (long) (d * (unit.equals("K") ? 1e3 : unit.equals("M") ? 1e6 : unit.equals("B") ? 1e9 : 1));
    }

    /** A length as "1:02:03" or "12:34" (commas and spaces allowed), in ms; 0 for anything else. */
    static long clock(String s) {
        if (s == null) return 0;
        String t = s.replace(",", "").trim();
        if (!t.matches("\\d{1,6}(:\\d{1,2}){1,2}")) return 0; // YouTube's 24/7 streams run for years: "20,772:51:34"
        long ms = 0;
        for (String p : t.split(":")) ms = ms * 60 + Long.parseLong(p);
        return ms * 1000;
    }

    /** ISO-8601 or "yyyy-MM-dd HH:mm:ss" (UTC unless an offset is given) → epoch ms; 0 if unknown. */
    static long utc(String s) {
        if (s == null || s.length() < 19) return 0;
        try {
            String base = s.substring(0, 19).replace('T', ' ');
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(base);
            if (d == null) return 0;
            long ms = d.getTime();
            String rest = s.substring(19).replaceAll("^\\.\\d+", "");
            if (rest.matches("[+-]\\d\\d:?\\d\\d")) {
                int sign = rest.charAt(0) == '-' ? -1 : 1;
                String hm = rest.substring(1).replace(":", "");
                int off = Integer.parseInt(hm.substring(0, 2)) * 60 + Integer.parseInt(hm.substring(2, 4));
                ms -= sign * off * 60_000L;
            }
            return ms;
        } catch (Exception e) {
            return 0;
        }
    }

    /** "PT1H2M3S" (YouTube) or "1h2m3s" (Twitch) → ms. */
    static long duration(String s) {
        if (s == null) return 0;
        long ms = 0;
        java.util.regex.Matcher m = DURATION_PART.matcher(s.replace("PT", "").replace("P", ""));
        while (m.find()) {
            long n = Long.parseLong(m.group(1));
            switch (Character.toLowerCase(m.group(2).charAt(0))) {
                case 'd': ms += n * 86_400_000L; break;
                case 'h': ms += n * 3_600_000L; break;
                case 'm': ms += n * 60_000L; break;
                case 's': ms += n * 1000L; break;
            }
        }
        return ms;
    }

    static int color(String hex, int fallback) {
        try {
            return hex == null || hex.isEmpty() ? fallback : Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    static String first(String... s) {
        for (String x : s) if (x != null && !x.isEmpty()) return x;
        return "";
    }

    // Page and pasted text is cut up with plain searches: a pattern that looks ahead for an end that never
    // comes starts over at every possible beginning, which takes minutes on a long text made for it.

    /** The text before the first of these characters (all of it when there are none). */
    static String before(String s, String chars) {
        for (int i = 0; i < s.length(); i++) if (chars.indexOf(s.charAt(i)) >= 0) return s.substring(0, i);
        return s;
    }

    /**
     * The name in a pasted name or link: without the site's address in front ({@code site}, matched at the start)
     * and without whatever follows the first of {@code ends}. Null is empty.
     */
    static String linkName(String s, java.util.regex.Pattern site, String ends) {
        return s == null ? "" : before(site.matcher(s.trim()).replaceFirst(""), ends);
    }

    private static final java.util.regex.Pattern NOT_SLUG = java.util.regex.Pattern.compile("[^a-z0-9]+");

    /** A category as sites write it in links: lower case, with a "-" for everything that isn't a letter or digit, none at the ends. */
    static String slug(String name) {
        String s = NOT_SLUG.matcher(name.trim().toLowerCase(Locale.ROOT)).replaceAll("-");
        return s.substring(s.startsWith("-") ? 1 : 0, s.endsWith("-") && s.length() > 1 ? s.length() - 1 : s.length());
    }

    /** Everything between each start and the first end after it. */
    static List<String> between(String s, String start, String end) {
        List<String> out = new ArrayList<>();
        int a = s.indexOf(start);
        while (a >= 0) {
            int from = a + start.length(), b = s.indexOf(end, from);
            if (b < 0) break;
            out.add(s.substring(from, b));
            a = s.indexOf(start, b + end.length());
        }
        return out;
    }

    /** Finds p inside a tag, between the marker and the tag's ">"; null when no such tag has it. */
    static Matcher inTag(String s, String marker, Pattern p) {
        Matcher m = p.matcher(s);
        int a = s.indexOf(marker);
        while (a >= 0) {
            int from = a + marker.length(), gt = s.indexOf('>', from);
            if (m.region(from, gt < 0 ? s.length() : gt).find()) return m;
            if (gt < 0) break;
            a = s.indexOf(marker, gt);
        }
        return null;
    }

    /** Each tag replaced by a space. */
    static String stripTags(String s) {
        StringBuilder b = new StringBuilder();
        int at = 0, lt;
        while ((lt = s.indexOf('<', at)) >= 0) {
            int gt = s.indexOf('>', lt + 2); // "<>" isn't a tag
            if (gt < 0) break;
            if (s.charAt(lt + 1) == '>') {
                b.append(s, at, lt + 1);
                at = lt + 1;
                continue;
            }
            b.append(s, at, lt).append(' ');
            at = gt + 1;
        }
        return b.append(s, at, s.length()).toString();
    }

    /** Short enough for a pop-up message: Android runs out of memory laying out a very long one. */
    static String brief(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300) + "…";
    }

    /** Text for inside a JavaScript string in single quotes. */
    static String escJs(String t) {
        if (t == null) return "";
        return t.replace("\\", "\\\\").replace("'", "\\'").replace("<", "\\x3c").replace("\"", "\\x22")
                .replace("\r", "\\r").replace("\n", "\\n").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }

    /** Decodes the few HTML entities that appear in page text. */
    static String html(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#34;", "\"").replace("&#39;", "'")
                .replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim();
    }

    /** A colour as web pages write it ("#9146FF"), without its transparency. */
    static String color(int argb) {
        return String.format(java.util.Locale.ROOT, "#%06X", argb & 0xFFFFFF);
    }

    /** Text made safe inside HTML, the same for every page the app serves (null is empty). */
    static String escHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
