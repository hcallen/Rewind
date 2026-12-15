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
}
