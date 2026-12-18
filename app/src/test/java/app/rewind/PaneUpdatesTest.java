package app.rewind;

import org.junit.Test;
import static org.junit.Assert.*;

public class PaneUpdatesTest {
    @Test public void resumePublishesOnlyTheFinalLineupAndLaterChangesStillPublish() {
        StringBuilder lineup = new StringBuilder(), snapshots = new StringBuilder();
        PaneUpdates updates = new PaneUpdates(() -> snapshots.append(lineup).append('|'));
        updates.resumeAll(() -> {
            lineup.append('a');
            updates.report();
            lineup.append('b');
            updates.report();
            lineup.append('c'); // an already resumed player doesn't report
        });
        assertEquals("abc|", snapshots.toString());
        lineup.append('d');
        updates.report();
        assertEquals("abc|abcd|", snapshots.toString());
    }

    @Test public void chatNeedsAnotherPassOnlyWhenPaneDimensionsChange() {
        assertFalse(PaneUpdates.resized(960, 540, 960, 540));
        assertTrue(PaneUpdates.resized(960, 540, 0, 0));
        assertTrue(PaneUpdates.resized(800, 540, 960, 540));
        assertTrue(PaneUpdates.resized(960, 400, 960, 540));
    }
}
