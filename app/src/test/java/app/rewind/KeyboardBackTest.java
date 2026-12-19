package app.rewind;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Back on the Fire TV's full-screen keyboard closes it by sending the text box "Previous" (action 7). Left to
 * Android, that moves focus backward out of the box: on Search it landed on Refresh in the side menu, with the menu open.
 */
public class KeyboardBackTest {
    @Test
    public void previousIsTakenAsBackClosingTheKeyboard() {
        assertTrue(Ui.closedByBack(7)); // EditorInfo.IME_ACTION_PREVIOUS, as the Fire TV's keyboard sends it
        assertFalse(Ui.closedByBack(3)); // Search: still searches
        assertFalse(Ui.closedByBack(6)); // Done
        assertFalse(Ui.closedByBack(5)); // Next
    }

    /** Every text box takes its keyboard's actions through that one rule; none sets its own listener. */
    @Test
    public void everyTextBoxGoesThroughTheSharedRule() throws Exception {
        int boxes = 0;
        for (File f : Sources.mainFiles()) {
            String src = new String(Files.readAllBytes(f.toPath()), "UTF-8");
            if (f.getName().equals("Ui.java")) {
                assertTrue(src.split("setOnEditorActionListener\\(", -1).length == 2); // the shared one only
                continue;
            }
            assertFalse(f.getName(), src.contains("setOnEditorActionListener("));
            boxes += src.split("Ui\\.onKeyboardAction\\(", -1).length - 1;
        }
        assertTrue("Search, its menus' search box and both Settings boxes", boxes >= 4);
        // Search's own record of the keyboard is cleared too, or the next Back would only "close" it again
        assertTrue(Sources.main("SearchActivity").contains("Ui.onKeyboardAction(field, this::hideKeyboard, "));
    }
}
