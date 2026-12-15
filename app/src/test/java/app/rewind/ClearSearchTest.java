package app.rewind;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Search and the menus with a search box offer Clear: shown only when there's something to clear, and it clears it all. */
public class ClearSearchTest {
    /** Search: a search term, a service, a category or Following only each make Clear show; a fresh Search hides it. */
    @Test
    public void searchClearShowsOnlyWithSomethingToClear() {
        assertFalse(SearchActivity.clearable("", null, null, false));
        assertTrue(SearchActivity.clearable("chess", null, null, false));
        assertTrue(SearchActivity.clearable("", Service.KICK, null, false));
        assertTrue(SearchActivity.clearable("", null, "Chess", false));
        assertTrue(SearchActivity.clearable("", null, null, true));
    }

    /** Search's Clear empties the box and resets every filter it shows (service, category, Following only). */
    @Test
    public void searchClearResetsEverything() throws Exception {
        String s = DriftTest.src("SearchActivity.java");
        int at = s.indexOf("private void clearAll() {");
        assertTrue(at > 0);
        String body = s.substring(at, s.indexOf("\n    }\n", at));
        for (String step : new String[]{"field.setText(\"\")", "followingOnly = false", "store.setCategoryFollowingOnly(false)",
                "selectedCat = null", "setFilter(null, false)"})
            assertTrue(step, body.contains(step));
        assertTrue(s.contains("Ui.button(this, \"Clear\", R.drawable.ic_clear)"));
        // The search box shows when it has focus (it had no outline), drawn like every other text box.
        assertTrue(s.contains("field.setBackground(Ui.fieldBg(this, Ui.CARD, 2))"));
        for (String f : new String[]{"SettingsActivity.java", "Sheet.java", "SearchActivity.java"})
            assertTrue(f, !DriftTest.src(f).contains("bg.addState(new int[]{android.R.attr.state_focused}, f);"));
    }

    /** A menu with a search box: Clear shows with a search term or a filter other than the first (all); not for spaces alone. */
    @Test
    public void menuClearShowsOnlyWithSomethingToClear() {
        assertFalse(Sheet.clearable(0, ""));
        assertFalse(Sheet.clearable(0, "   "));
        assertTrue(Sheet.clearable(0, "xqc"));
        assertTrue(Sheet.clearable(2, ""));
    }

    /** The menu's Clear empties the box and goes back to the first filter, telling the menu's owner so its list follows. */
    @Test
    public void menuClearResetsSearchAndFilter() throws Exception {
        String s = DriftTest.src("Sheet.java");
        int at = s.indexOf("private void clear() {");
        assertTrue(at > 0);
        String body = s.substring(at, s.indexOf("\n    }\n", at));
        for (String step : new String[]{"search.setText(\"\")", "chipSelected = 0", "onChipSelect.accept(0)", "search.requestFocus()"})
            assertTrue(step, body.contains(step));
        // Picking the Clear chip clears rather than selecting it as a filter.
        assertTrue(s.contains("if (idx == clearChip) {\n            clear();"));
    }
}
