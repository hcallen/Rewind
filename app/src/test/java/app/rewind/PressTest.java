package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

/** OK / BACK acted on when let go, only for a press that began on this screen or menu. */
public class PressTest {
    private static final boolean DOWN = true, UP = false;

    @Test public void releaseOfThePressThatOpenedTheMenuDoesNothing() {
        Press p = new Press();
        assertFalse(p.released(UP, 0, false));
        // Its held-down repeats arrived before the menu opened, or arrive now: none of them count as a fresh press.
        assertFalse(p.released(DOWN, 3, false));
        assertFalse(p.released(UP, 0, false));
    }

    @Test public void aPressThatBeganHereActsOnceOnRelease() {
        Press p = new Press();
        assertFalse(p.released(DOWN, 0, false));
        assertTrue(p.released(UP, 0, false));
        assertFalse("only once", p.released(UP, 0, false));
        assertFalse(p.released(DOWN, 0, false));
        assertFalse(p.released(DOWN, 1, false));
        assertTrue("a long press still acts when let go", p.released(UP, 0, false));
    }

    @Test public void cancelledPressDoesNothing() {
        Press p = new Press();
        p.released(DOWN, 0, false);
        assertFalse(p.released(UP, 0, true));
        assertFalse(p.released(UP, 0, false));
    }

    @Test public void holdingActsOnceAndThenTheReleaseDoesNothing() {
        Press p = new Press();
        assertFalse(p.held(DOWN, 1));
        p.released(DOWN, 0, false);
        assertFalse("not on the first down", p.held(DOWN, 0));
        assertTrue(p.held(DOWN, 1));
        assertFalse(p.held(DOWN, 2));
        assertFalse(p.released(UP, 0, false));
    }

    @Test public void resetForgetsAPressInProgress() {
        Press p = new Press();
        p.released(DOWN, 0, false);
        p.reset();
        assertFalse(p.released(UP, 0, false));
    }
}
