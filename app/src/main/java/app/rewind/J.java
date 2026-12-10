package app.rewind;

import android.graphics.Color;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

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

    /** "2.76K", "1,234", "3.1M" → number. */
    static long count(String s) {
        if (s == null) return 0;
        String t = s.trim().replace(",", "").toUpperCase(Locale.ROOT);
        double mult = 1;
        if (t.endsWith("K")) mult = 1e3;
        else if (t.endsWith("M")) mult = 1e6;
        else if (t.endsWith("B")) mult = 1e9;
        t = t.replaceAll("[^0-9.]", "");
        try {
            return (long) (Double.parseDouble(t) * mult);
        } catch (NumberFormatException e) {
            return 0;
        }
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
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)([HhMmSsDd])").matcher(s.replace("PT", "").replace("P", ""));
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

    /** Decodes the few HTML entities that appear in page text. */
    static String html(String s) {
        if (s == null) return "";
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#34;", "\"").replace("&#39;", "'")
                .replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim();
    }
}
