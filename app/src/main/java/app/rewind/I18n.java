package app.rewind;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Menu language, the same set as WorldTV. Text is written in English in the code and translated where it
 * reaches the screen (Ui.text, sheets, settings rows); anything without a translation stays English.
 * Translations live in assets/i18n.tsv: the English text, then one column per language in {@link #COLUMNS}.
 */
final class I18n {
    /** Setting values, and how each language is shown in the picker (in its own language). */
    static final String[] CODES = {"auto", "en", "es", "fr", "de", "pt", "it", "zh", "ja", "ko", "hi", "vi", "th", "id"};
    static final String[] NAMES = {"TV language", "English", "Español", "Français", "Deutsch", "Português", "Italiano",
            "中文（简体）", "日本語", "한국어", "हिन्दी", "Tiếng Việt", "ไทย", "Bahasa Indonesia"};

    private static final String[] COLUMNS = {"es", "fr", "de", "pt", "it", "zh", "ja", "ko", "hi", "vi", "th", "id"};
    private static final Pattern TAIL = Pattern.compile("^(.*?)( \\(\\d+\\)| ›| ✓| ▾|…)$");
    private static volatile Map<String, String> table = Collections.emptyMap();
    private static volatile Locale locale = Locale.ENGLISH;
    private static volatile int generation;
    private static volatile String chosen = "auto", tvLanguage = "";

    /** "TV language": picks up a change made in the TV's own settings since Rewind loaded its words. */
    static void followTv(Context c) {
        if ("auto".equals(chosen) && !Locale.getDefault().getLanguage().equals(tvLanguage)) set(c, "auto");
    }

    /** Goes up each time the language changes, so open screens know to redraw. */
    static int generation() {
        return generation;
    }

    /** Loads the chosen language ("auto" follows the TV). */
    static synchronized void set(Context c, String code) {
        generation++;
        chosen = code == null ? "auto" : code;
        tvLanguage = Locale.getDefault().getLanguage();
        String lang = code == null || code.equals("auto") ? Locale.getDefault().getLanguage() : code;
        if (lang.equals("in")) lang = "id"; // Android still reports Indonesian by its old code
        int col = -1;
        for (int i = 0; i < COLUMNS.length; i++) if (COLUMNS[i].equals(lang)) col = i;
        if (col < 0) {
            table = Collections.emptyMap();
            locale = Locale.ENGLISH;
            return;
        }
        Map<String, String> m = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("i18n.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\t", -1);
                if (p.length > col + 1 && !p[col + 1].isEmpty()) m.put(p[0], p[col + 1]);
            }
        } catch (Exception ignored) {
        }
        table = m;
        locale = lang.equals("zh") ? Locale.SIMPLIFIED_CHINESE : new Locale(lang);
    }

    static Locale locale() {
        return locale;
    }

    /** The code saved in settings, shown in the picker as its name. */
    static String name(String code) {
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return NAMES[i];
        return NAMES[0];
    }

    /** Translates text for the screen: whole text, or the words after an emoji, or before " (3)", " ›" and " ✓". */
    static String t(String en) {
        Map<String, String> m = table;
        if (en == null || m.isEmpty() || en.isEmpty()) return en;
        String r = m.get(en);
        if (r != null) return r;
        int i = 0;
        while (i < en.length() && !Character.isLetter(en.codePointAt(i))) i += Character.charCount(en.codePointAt(i));
        if (i > 0 && i < en.length()) {
            r = m.get(en.substring(i));
            if (r != null) return en.substring(0, i) + r;
        }
        Matcher x = TAIL.matcher(en);
        if (x.matches() && !x.group(1).isEmpty()) {
            String b = t(x.group(1));
            if (!b.equals(x.group(1))) return b + x.group(2);
        }
        return en;
    }

    /** Translates a template, then fills in its %s / %d (numbers stay plain digits). */
    static String f(String en, Object... args) {
        try {
            return String.format(Locale.ROOT, t(en), args);
        } catch (Exception e) {
            return String.format(Locale.ROOT, en, args);
        }
    }

    /** "1 stream" / "12 streams". */
    static String streams(int n) {
        return n == 1 ? t("1 stream") : f("%d streams", n);
    }

    /** "1 day" / "3 days". */
    static String days(int n) {
        return n == 1 ? t("1 day") : f("%d days", n);
    }

    /** "1 bookmark" / "4 bookmarks". */
    static String bookmarks(int n) {
        return n == 1 ? t("1 bookmark") : f("%d bookmarks", n);
    }

    /** "1 search" / "5 searches". */
    static String searches(int n) {
        return n == 1 ? t("1 search") : f("%d searches", n);
    }

    /** "1 channel" / "12 channels". */
    static String channels(int n) {
        return n == 1 ? t("1 channel") : f("%d channels", n);
    }

    static CharSequence t(CharSequence s) {
        return s instanceof String ? t((String) s) : s;
    }
}
