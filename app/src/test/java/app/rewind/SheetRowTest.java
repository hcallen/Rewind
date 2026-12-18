package app.rewind;

import org.junit.Test;
import static org.junit.Assert.*;

public class SheetRowTest {
    @Test public void returnTracksTheOpeningRowWhenEarlierOptionsChange() {
        java.util.List<Sheet.Row> rows = java.util.Arrays.asList(
                new Sheet.Row("Groups", null, null, false), new Sheet.Row("Unfollow", null, null, false));
        assertEquals(0, Sheet.returnIndex(rows, "Groups", 1));
        assertEquals(1, Sheet.returnIndex(rows, "Deleted group", 1));
    }

    @Test public void backReturnsOneLevelAtATimeToTheOpeningRow() {
        java.util.List<String> visits = new java.util.ArrayList<>();
        Runnable groups = Sheet.parentAction(visits::add, "Groups", null);
        Runnable sort = Sheet.parentAction(visits::add, "Sort a group", null);
        assertTrue(visits.isEmpty());
        sort.run();
        assertEquals(java.util.Collections.singletonList("Sort a group"), visits);
        groups.run();
        assertEquals(java.util.Arrays.asList("Sort a group", "Groups"), visits);
    }

    @Test public void standalonePickersCloseAndExplicitReturnsTakePrecedence() {
        assertNull(Sheet.parentAction(null, "Add stream", null));
        Runnable explicit = () -> {};
        assertSame(explicit, Sheet.parentAction(title -> fail(title), "Chat", explicit));
    }

    @Test public void dropdownAlignsWithPillWithoutClippingAtScreenEdges() {
        assertEquals(120, Sheet.dropdownLeft(120, 260, 960));
        assertEquals(700, Sheet.dropdownLeft(830, 260, 960));
        assertEquals(0, Sheet.dropdownLeft(-10, 260, 960));
    }

    @Test public void reuseOnlyUnchangedDisplayAndGestureBindings() {
        Sheet.Row before = new Sheet.Row("Jazz", "3", () -> {}, true);
        assertTrue(before.sameView(new Sheet.Row("Jazz", "3", () -> {}, false)));
        assertFalse(before.sameView(new Sheet.Row("Jazz", "4", null, true)));
        assertFalse(before.sameView(new Sheet.Row("Pop", "3", null, true)));
        assertFalse(before.sameView(new Sheet.Row("Jazz", "3", null, true).off("Unavailable")));
        assertFalse(before.sameView(new Sheet.Row("Jazz", "3", null, true).hold(() -> {})));
        assertFalse(before.sameView(new Sheet.Row("Jazz", "3", null, true).badge(Service.YOUTUBE, false)));
        Sheet.Row liveYt = new Sheet.Row("Jazz", "3", null, true).badge(Service.YOUTUBE, true);
        assertTrue(liveYt.sameView(new Sheet.Row("Jazz", "3", () -> {}, false).badge(Service.YOUTUBE, true)));
        assertFalse(liveYt.sameView(new Sheet.Row("Jazz", "3", null, true).badge(Service.YOUTUBE, false)));
        assertFalse(liveYt.sameView(new Sheet.Row("Jazz", "3", null, true).badge(Service.KICK, true)));
        assertFalse(Sheet.Row.heading("Music").sameView(new Sheet.Row("Music", null, null, true)));
    }
}
