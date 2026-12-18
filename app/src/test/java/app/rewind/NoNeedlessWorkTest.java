package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

/** Screens do no work nobody sees: no asking a service from a hidden screen, no redrawing what didn't change. */
public class NoNeedlessWorkTest {

    @Test public void theSignInScreenStopsAskingTwitchWhileOffScreen() throws Exception {
        String s = Sources.main("CodeLogin.java");
        String stop = Sources.method(s, "protected void onStop()");
        assertTrue("leaving the screen sets it stopped", stop.contains("stopped = true;"));
        assertTrue("and drops the next question", stop.contains("main.removeCallbacks(pollRun);"));
        String poll = Sources.method(s, "private void poll()");
        assertTrue("a question already queued does nothing while stopped",
                poll.contains("if (done || stopped || asking || isFinishing() || code == null) return;"));
        assertTrue("the next question is only queued while on screen", poll.contains("if (!stopped) main.postDelayed(pollRun,"));
        String start = Sources.method(s, "protected void onStart()");
        assertTrue("back on screen it asks at once", start.contains("main.post(pollRun);"));
        assertEquals("every question goes through the one runnable (so stopping can drop it)", 0, Sources.count(s, "this::poll)"));
    }

    @Test public void homesClockOnlySetsItsTextWhenTheWordsChange() throws Exception {
        String ui = Sources.method(Sources.main("Ui.java"), "static boolean setText(TextView t, CharSequence s)");
        assertTrue(ui.contains("if (android.text.TextUtils.equals(t.getText(), s)) return false;"));
        String clock = Sources.method(Sources.main("MainActivity.java"), "private void showLiveClock()");
        assertTrue(clock.contains("Ui.setText(liveClock, "));
        assertFalse("not straight to setText: that lays Home out again every 30 s", clock.contains("liveClock.setText("));
    }

    @Test public void aHeldArrowInSettingsBuildsOnlyTheSectionItStopsOn() throws Exception {
        String s = Sources.main("SettingsActivity.java");
        String nav = Sources.method(s, "private View navItem(String id, String icon, String label)");
        assertTrue("held: built a moment later, replaced by the next step", nav.contains("if (held) main.postDelayed(buildPane, 150);"));
        assertTrue("one step: built at once", nav.contains("else buildPane.run();"));
        assertFalse("never built straight from a focus change", nav.contains("build(true)"));
        String keys = Sources.method(s, "public boolean dispatchKeyEvent(KeyEvent e)");
        assertTrue(keys.contains("held = down && e.getRepeatCount() > 0;"));
        String compact = keys.replaceAll("\\s+", "");
        assertTrue("release cancels the delayed build and builds the selected section immediately",
                compact.contains("if(!down){main.removeCallbacks(buildPane);buildPane.run();}"));
        assertTrue("vertical navigation uses the bounded menu step",
                compact.contains("SideBar.nextEntry(i,nav.getChildCount(),k==KeyEvent.KEYCODE_DPAD_DOWN)"));
        assertTrue("▶ or OK first builds the section", Sources.method(s, "private void focusPane()").contains("buildPane.run();"));
    }
}
