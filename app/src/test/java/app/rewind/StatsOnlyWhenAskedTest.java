package app.rewind;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The stats show only when the viewer asks for them (the Stats screen, the phone page's Stats tab). Rewind used to
 * open a "Your week on Rewind" sheet by itself on the first visit each week; the owner didn't want stats popping up.
 */
public class StatsOnlyWhenAskedTest {
    /**
     * Stats is what counts the watching: it runs on its own (at start-up, while playing, when saving), so it must
     * never put a sheet or a screen in front of the viewer. Its only notice is the watch-time reminder, which is
     * off until the viewer picks a number of hours.
     */
    @Test
    public void theCountingNeverOpensASheetOrScreen() throws Exception {
        String stats = Sources.main("Stats");
        assertFalse("Stats opens a sheet", stats.contains("Sheet.show("));
        assertFalse("Stats opens a screen", stats.contains("startActivity("));
        assertTrue("the reminder starts off", stats.contains("prefs().getInt(\"remindHours\", 0)"));
    }

    /** Starting the app opens the start screen and nothing from the stats. */
    @Test
    public void startingTheAppShowsNoStats() throws Exception {
        String main = Sources.main("MainActivity");
        int start = main.indexOf("openStartScreen();");
        assertTrue("the start-up code was not found", start > 0);
        String startUp = main.substring(start, main.indexOf("android.widget.FrameLayout root", start));
        assertFalse(startUp, startUp.contains("Stats."));
    }

    /** What only the weekly sheet used is cleared away; everything the Stats screen shows is kept. */
    @Test
    public void onlyTheRecapsTotalsAreDropped() {
        assertTrue(Stats.retired("recapFor"));
        assertTrue(Stats.retired("week:2026-W50"));
        assertTrue(Stats.retired("wch:2026-W50|TWITCH:somechannel"));
        for (String kept : new String[]{"day:2026-12-16", "dsvc:2026-12-16|KICK", "ch:TWITCH:somechannel", "chn:TWITCH:somechannel",
                "svc:YOUTUBE", "total", "sessions", "since", "remindHours", "remindedOn", "hour:21", "net:day:2026-12-16"})
            assertFalse(kept, Stats.retired(kept));
    }

    /** A backup made while the recap still existed holds its week id as text: it must still restore. */
    @Test
    public void oldBackupsWithTheRecapStillRestore() {
        assertTrue(Backup.valid("stats", "recapFor", "s", "2026-W50"));
        assertTrue(Backup.valid("stats", "week:2026-W50", "l", 3_600_000L));
    }
}
