package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

/** Version numbers compare as numbers, part by part, so the update check offers 1.0 over 0.10.x. */
public class UpdaterTest {
    @Test
    public void oneZeroIsNewerThanZeroTen() {
        assertTrue(Updater.compare("1.0.0", "0.10.13") > 0);
        assertTrue(Updater.compare("v1.0.0", "0.10.13") > 0);
        assertTrue(Updater.compare("1.0", "0.10.13") > 0);
        assertEquals(0, Updater.compare("1.0", "1.0.0"));
        assertTrue(Updater.compare("0.10.13", "0.9.20") > 0);
        assertTrue(Updater.compare("1.0.1", "1.0.0") > 0);
    }
}
