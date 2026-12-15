package app.rewind;

import static org.junit.Assert.assertEquals;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

/**
 * Found on Lofi Girl's channel page (2026-12-15): two past streams that ran for years showed "0:00" and "Dec 15",
 * as if from this week. YouTube writes their lengths as "20,772:51:34" and dated them "Streamed 4 years ago".
 */
public class LongStreamsTest {
    @Test
    public void yearsLongStreamsKeepTheirLength() {
        assertEquals(74_782_294_000L, J.clock("20,772:51:34")); // the real one: 20,772 h 51 min 34 s
        assertEquals(4_442_400_000L, J.clock("1,234:00:00"));
        assertEquals(359_999_000L, J.clock("99:59:59"));
        assertEquals(0, J.clock("1,234,567:00:00")); // not a length
    }

    @Test
    public void anotherYearsDateSaysTheYear() {
        Calendar now = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        now.set(2026, Calendar.DECEMBER, 15, 12, 0, 0);
        Calendar then = (Calendar) now.clone();
        then.set(2022, Calendar.DECEMBER, 15);
        assertEquals("yMMMd", Ui.dateSkeleton(then.getTimeInMillis(), now));
        then.set(2026, Calendar.JANUARY, 2);
        assertEquals("MMMd", Ui.dateSkeleton(then.getTimeInMillis(), now));
        then.set(2025, Calendar.DECEMBER, 31); // last year, only two weeks ago: still says the year
        assertEquals("yMMMd", Ui.dateSkeleton(then.getTimeInMillis(), now));
    }
}
