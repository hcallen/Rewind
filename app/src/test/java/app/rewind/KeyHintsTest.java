package app.rewind;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.Assert.*;

public class KeyHintsTest {
    @Test
    public void keysAndDescriptions() {
        List<String[]> p = KeyHints.parse("Sign in  ·  ◀ ▶  move  ·  Hold OK  options      ◀ or BACK  close");
        assertEquals(4, p.size());
        assertArrayEquals(new String[]{null, "Sign in"}, p.get(0));
        assertArrayEquals(new String[]{"◀ ▶", "move"}, p.get(1));
        assertArrayEquals(new String[]{"Hold OK", "options"}, p.get(2));
        assertArrayEquals(new String[]{"◀ or BACK", "close"}, p.get(3));
    }

    /** Every language names the same number of keys, so none of them loses its keycaps. */
    @Test
    public void translationsKeepTheirKeys() throws Exception {
        int checked = 0;
        for (String line : Files.readAllLines(Paths.get("src/main/assets/i18n.tsv"), StandardCharsets.UTF_8)) {
            String[] c = line.split("\t", -1);
            if (!c[0].matches("(?s)(OK|Hold OK|BACK|[◀▶▲▼ ]+|OK or BACK)  \\S.*")) continue;
            checked++;
            for (int i = 1; i < c.length; i++) {
                List<String[]> en = KeyHints.parse(c[0]), tr = KeyHints.parse(c[i]);
                assertEquals(c[i], en.size(), tr.size());
                for (String[] item : tr) assertNotNull(c[i], item[0]);
            }
        }
        assertTrue("hints found: " + checked, checked >= 15);
    }
}
