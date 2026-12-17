package app.rewind;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * An update reopens Rewind after its own update, or when Rewind was the app on screen: it never jumps in front of
 * another app.
 */
public class ReopenAfterUpdateTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private static final int NO_RECORD = -1, USER_REQUESTED = 10, ANR = 6, CRASH = 4, NATIVE = 5, LOW_MEMORY = 3;

    @Test public void onlyAnUpdateWhileRewindWasOnScreenReopensIt() throws Exception {
        File dir = tmp.newFolder();
        assertFalse("never shown (a fresh install, or updated in the background)", ReopenAfterUpdate.onScreenWhenUpdated(dir, NO_RECORD));
        Files.write(new File(dir, "in-front").toPath(), "4242".getBytes());
        assertTrue("on screen when the update came", ReopenAfterUpdate.onScreenWhenUpdated(dir, NO_RECORD));
        assertTrue("an end Android doesn't count as a fault", ReopenAfterUpdate.onScreenWhenUpdated(dir, USER_REQUESTED));
        assertEquals(4242, ReopenAfterUpdate.inFrontPid(dir));
        ReopenAfterUpdate.mark(dir, false);
        assertFalse("another app in front when the update came: left alone", ReopenAfterUpdate.onScreenWhenUpdated(dir, NO_RECORD));
        assertEquals(-1, ReopenAfterUpdate.inFrontPid(dir));
    }

    @Test public void aRunThatDiedOnScreenDoesNotCountAsOnScreen() throws Exception {
        File dir = tmp.newFolder();
        Files.write(new File(dir, "in-front").toPath(), "4242".getBytes()); // left behind: it never got to say it left
        for (int died : new int[]{ANR, CRASH, NATIVE, LOW_MEMORY})
            assertFalse("ended by " + died + ", then another app was used", ReopenAfterUpdate.onScreenWhenUpdated(dir, died));
    }

    @Test public void itsOwnUpdateReopensItEvenWithTheInstallerInFront() throws Exception {
        File dir = tmp.newFolder();
        long now = System.currentTimeMillis();
        assertFalse(ReopenAfterUpdate.ownUpdate(dir, now));
        ReopenAfterUpdate.updating(dir);
        assertTrue("About & updates started it", ReopenAfterUpdate.ownUpdate(dir, now));
        assertFalse("never finished (the TV turned off at the question): not counted hours later",
                ReopenAfterUpdate.ownUpdate(dir, now + ReopenAfterUpdate.UPDATE_WAITS_MS + 1000));
        ReopenAfterUpdate.notUpdating(dir);
        assertFalse("cancelled or failed", ReopenAfterUpdate.ownUpdate(dir, now));
    }

    @Test public void theMarksFollowRewindAndItsUpdates() throws Exception {
        String app = Sources.main("App.java");
        assertTrue("shown", Sources.method(app, "private static void show(Activity a)").contains("ReopenAfterUpdate.mark(a.getFilesDir(), true);"));
        assertTrue("to the background", app.contains("ReopenAfterUpdate.mark(Provider.app.getFilesDir(), false);"));
        assertTrue("a crash closed it", Sources.main("Crashes.java").contains("ReopenAfterUpdate.mark(c.getFilesDir(), false);"));
        String up = Sources.main("Updater.java");
        assertTrue("marked before the installer takes over", up.indexOf("ReopenAfterUpdate.updating(") > 0
                && up.indexOf("ReopenAfterUpdate.updating(") < up.indexOf("session.commit("));
        assertTrue("unmarked when it fails or is cancelled", up.contains("ReopenAfterUpdate.notUpdating("));
    }
}
