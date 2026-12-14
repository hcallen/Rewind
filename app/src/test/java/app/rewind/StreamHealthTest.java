package app.rewind;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StreamHealthTest {
    @Test public void smoothPlaybackWithEarlierDrops() {
        assertEquals("83 (0.0/s)", StreamHealth.droppedFrames(83, 83, 1000));
        assertEquals("86 (2.0/s)", StreamHealth.droppedFrames(86, 83, 1500));
    }

    @Test public void noRateAcrossMissingSamplesResetsOrGaps() {
        assertEquals("83", StreamHealth.droppedFrames(83, -1, 1000));
        assertEquals("1", StreamHealth.droppedFrames(1, 83, 1000));
        assertEquals("90", StreamHealth.droppedFrames(90, 83, 4000));
        assertEquals("90", StreamHealth.droppedFrames(90, 83, 0));
    }
}
