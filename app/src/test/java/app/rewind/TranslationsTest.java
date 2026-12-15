package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

/** Every text the app shows is in all its languages: English plus 12 translations, each said once. */
public class TranslationsTest {
    private static String[] rows() throws Exception {
        File f = new File("src/main/assets/i18n.tsv");
        if (!f.exists()) f = new File("app/src/main/assets/i18n.tsv");
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n");
    }

    @Test
    public void everyRowIsCompleteAndSaidOnce() throws Exception {
        Set<String> keys = new HashSet<>();
        for (String row : rows()) {
            if (row.isEmpty() || row.startsWith("#")) continue; // the header says which language is which
            String[] cols = row.split("\t", -1);
            assertEquals(row, 13, cols.length);
            for (int i = 1; i < cols.length; i++) assertFalse("missing translation " + i + ": " + cols[0], cols[i].trim().isEmpty());
            assertTrue("said twice: " + cols[0], keys.add(cols[0]));
        }
    }

    @Test
    public void newTextIsTranslated() throws Exception {
        Set<String> keys = new HashSet<>();
        for (String row : rows()) keys.add(row.split("\t", -1)[0]);
        for (String key : new String[]{"Chat options", "Position, size and filters", "Manage chat settings", "Prime", "Tier %s",
                "Upgraded from Prime", "Continued a gifted sub", "1 Bit", "1 Kick", "Raided with 1 viewer", "Hosted with 1 viewer", "Support earnings", "Total",
                "Portions are muted due to copyright"})
            assertTrue(key, keys.contains(key));
        assertFalse("no longer used", keys.contains("Play from the beginning"));
        assertFalse("no longer used", keys.contains("Paid chat total"));
    }

    /**
     * Text with a name or number in it is a template ("Back to %s") filled in by I18n.f: text glued together before
     * it's translated ("Back to " + name) never matches a row, so it stays English in every language.
     */
    @Test
    public void namesGoIntoTemplates() throws Exception {
        java.util.regex.Pattern glued = java.util.regex.Pattern.compile(
                "I18n\\.[tf]\\(\\s*(\"[^\"]*\\p{L}[^\"]*\"\\s*\\+|[^\"(),]+\\+\\s*\"[^\"]*\\p{L})");
        File dir = new File("src/main/java/app/rewind");
        if (!dir.exists()) dir = new File("app/src/main/java/app/rewind");
        StringBuilder found = new StringBuilder();
        for (File f : dir.listFiles()) {
            java.util.List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            for (int n = 0; n < lines.size(); n++)
                if (glued.matcher(lines.get(n)).find()) found.append(f.getName()).append(':').append(n + 1).append(' ');
        }
        assertEquals("", found.toString());
        Set<String> keys = new HashSet<>();
        for (String row : rows()) keys.add(row.split("\t", -1)[0]);
        for (String key : new String[]{"Back to %s", "Save as \"%s\"", "Line-up: %s", "Synced from %s", "Saved to Watch later: %s",
                "You've watched %s today", "Downloading Rewind %s…", "Couldn't install the update: %s",
                "The update wasn't installed.", "The update wasn't installed: %s", "%s doesn't seem to be live; trying anyway…",
                "Rumble keeps the last %s of a live stream; starting at the earliest point."})
            assertTrue(key, keys.contains(key));
    }

    /**
     * Every text the code hands to I18n.t or I18n.f as written ("Playback stopped") has its row: one without a row
     * shows in English in every language. Texts built at run time are covered by their own tests.
     */
    @Test
    public void everyTextInTheCodeHasARow() throws Exception {
        Set<String> keys = new HashSet<>();
        for (String row : rows()) keys.add(row.split("\t", -1)[0]);
        java.util.regex.Pattern call = java.util.regex.Pattern.compile("I18n\\.[tf]\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*[,)]");
        File dir = new File("src/main/java/app/rewind");
        if (!dir.exists()) dir = new File("app/src/main/java/app/rewind");
        StringBuilder missing = new StringBuilder();
        int seen = 0;
        for (File f : dir.listFiles()) {
            java.util.regex.Matcher m = call.matcher(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            while (m.find()) {
                seen++;
                String text = m.group(1).replace("\\n", "\n").replace("\\\"", "\"").replace("\\'", "'").replace("\\\\", "\\");
                String words = text.replaceAll("%[sd]", "").replaceFirst("^[^\\p{L}]+", ""); // as I18n.t looks it up: after an emoji or mark
                if (!words.isEmpty() && !keys.contains(text) && !keys.contains(text.replaceFirst("^[^\\p{L}]+", ""))
                        && !keys.contains(text.replaceFirst("( \\(\\d+\\)| ›| ✓| ▾|…)$", ""))) // as I18n.t: a mark at the end
                    missing.append(f.getName()).append(": ").append(text).append('\n');
            }
        }
        assertTrue("found only " + seen + " texts: the pattern no longer matches the calls", seen > 200);
        assertEquals("", missing.toString());
    }
}
