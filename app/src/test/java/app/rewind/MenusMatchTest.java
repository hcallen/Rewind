package app.rewind;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

/**
 * One look for the same kind of thing: Settings' section list is built like Home's menu, the phone & computer page
 * shows the same icons, and rows, chips and titles share one style each.
 */
public class MenusMatchTest {

    /** Every icon in the shared table, by its path. */
    private static Set<String> icons() throws Exception {
        Set<String> all = new HashSet<>();
        for (Field f : Icons.class.getDeclaredFields())
            if (f.getType() == String.class && Modifier.isStatic(f.getModifiers())) all.add((String) f.get(null));
        return all;
    }

    @Test public void settingsSectionsUseTheSharedIconsNotEmoji() throws Exception {
        Set<String> icons = icons(), used = new HashSet<>();
        for (String[] sec : SettingsActivity.SECTIONS) {
            assertTrue(sec[2] + " has an icon from the table (as Home's menu does)", icons.contains(sec[1]));
            assertTrue(sec[2] + " has its own icon", used.add(sec[1]));
        }
    }

    @Test public void phonePageListsTheSectionsWithTheSameIcons() {
        String nav = WebPage.nav();
        int from = 0;
        for (String[] sec : SettingsActivity.SECTIONS) {
            int at = nav.indexOf(Icons.svg(sec[1]) + "</i>" + J.escHtml(sec[2]), from);
            assertTrue(sec[2] + " is listed in order with the TV's icon", at >= from);
            from = at;
        }
        // The page's own sections (Home & remote, Following, Stats) are drawn the same way: no emoji left anywhere.
        assertTrue(nav, nav.codePoints().noneMatch(cp -> cp > 0x2000));
        assertTrue(nav.contains(Icons.svg(Icons.REMOTE)) && nav.contains(Icons.svg(Icons.PEOPLE)) && nav.contains(Icons.svg(Icons.STATS)));
    }

    @Test public void svgDrawsThePathInTheTextColour() {
        String svg = Icons.svg(Icons.PLAY);
        assertEquals("<svg viewBox='0 0 24 24' aria-hidden='true'><path fill='currentColor' d='M8,5v14l11,-7z'/></svg>", svg);
    }

    @Test public void textOnAFillIsDarkOnlyOnTheLightOnes() {
        int white = 0xFFFFFFFF;
        assertEquals(Ui.INK, Ui.inkOn(Ui.ACCENT));
        assertEquals(Ui.INK, Ui.inkOn(0xFF53FC18)); // Kick green
        assertEquals(Ui.INK, Ui.inkOn(0xFF85C742)); // Rumble green
        assertEquals(white, Ui.inkOn(0xFF9146FF)); // Twitch purple
        assertEquals(white, Ui.inkOn(0xFFFF0033)); // YouTube red
        assertEquals(white, Ui.inkOn(0xFF123456)); // anything else
    }

    private static String method(String src, String signature) {
        int a = src.indexOf(signature);
        assertTrue(signature, a >= 0);
        int b = src.indexOf("\n    }\n", a);
        return src.substring(a, b);
    }

    @Test public void settingsListIsBuiltFromHomesMenu() throws Exception {
        String s = Sources.main("SettingsActivity");
        assertTrue("the same panel", s.contains("SideBar.panel(this, left)"));
        assertTrue("the same column", s.contains("SideBar.column(this)"));
        assertTrue("the same heading", s.contains("SideBar.header(this, gear, \"Settings\")"));
        assertTrue("the same entries", method(s, "private View navItem(").contains("SideBar.entry(this, icon, label)"));
        assertTrue(Sources.main("SideBar").contains("LinearLayout row = entry(a, icon, label);"));
    }

    @Test public void movingThroughSettingsSectionsDrawsNothingNew() throws Exception {
        // Focus and the open section are drawn by state lists: a step only flips "selected", it builds no drawables.
        String style = method(Sources.main("SettingsActivity"), "private void styleNav()");
        assertTrue(style.contains("setSelected("));
        assertFalse(style.contains("rounded(") || style.contains("Drawable") || style.contains("setTextColor"));
    }

    @Test public void rowsChipsAndTitlesShareOneStyle() throws Exception {
        String settings = Sources.main("SettingsActivity"), sheet = Sources.main("Sheet");
        assertTrue(method(settings, "private View row(").contains("Ui.rowBg(this)"));
        assertTrue(method(sheet, "private View rowView(").contains("Ui.rowBg(a)"));
        assertTrue(method(Sources.main("MainActivity"), "private TextView serviceFilterPill(").contains("Ui.chip(tv, color, active, false)"));
        assertTrue(method(sheet, "private void styleChips()").contains("Ui.chip("));
        assertTrue(method(Sources.main("SearchActivity"), "private TextView chip(").contains("Ui.chip(b, accent, active, tintIdle)"));
        for (String screen : new String[]{"StatsActivity", "PhoneActivity", "CodeLogin", "SettingsActivity"})
            assertTrue(screen + " uses the shared title", Sources.main(screen).contains("Ui.title(this, "));
        for (String f : new String[]{"SettingsActivity", "Sheet", "MainActivity", "SearchActivity", "SideBar"})
            assertFalse(f + " builds no focus drawables of its own", Sources.main(f).contains("new StateListDrawable()")
                    || Sources.main(f).contains("new android.graphics.drawable.StateListDrawable()"));
    }
}
