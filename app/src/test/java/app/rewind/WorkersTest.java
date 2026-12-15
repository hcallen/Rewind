package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;

/** Services asked at once: each one's answer is handed over as it comes, so a slow one doesn't hold back the rest. */
public class WorkersTest {
    /** A fast answer arrives while a slow service is still busy; a failed one is counted and left null. */
    @Test(timeout = 15_000) // a broken version hangs: fails instead
    public void fastAnswersDoNotWaitForSlowOnes() {
        CountDownLatch slowMayFinish = new CountDownLatch(1);
        List<Callable<String>> tasks = Arrays.asList(
                () -> {
                    assertTrue(slowMayFinish.await(5, TimeUnit.SECONDS)); // only once the fast answer was handed over
                    return "slow";
                },
                () -> "fast",
                () -> {
                    throw new java.io.IOException("down");
                });
        List<String> seen = new ArrayList<>();
        boolean finished = Workers.asTheyFinish(tasks, (sofar, failures, last) -> {
            seen.add(sofar + " " + failures + " " + last);
            if (sofar.get(1) != null) slowMayFinish.countDown();
            return true;
        });
        assertTrue(finished);
        assertEquals(3, seen.size());
        assertTrue(seen.get(0) + " / " + seen.get(1), seen.get(0).startsWith("[null, fast, null]") || seen.get(1).startsWith("[null, fast, null]"));
        assertEquals("[slow, fast, null] 1 true", seen.get(2));
    }

    /** Stopping (a newer search started) cancels the rest and says so. */
    @Test(timeout = 15_000) // a broken version hangs: fails instead
    public void stopsWhenAsked() {
        CountDownLatch never = new CountDownLatch(1);
        List<Callable<String>> tasks = Arrays.asList(() -> "a", () -> {
            never.await(); // cancelled, not waited for
            return "b";
        });
        List<List<String>> seen = new ArrayList<>();
        long t0 = System.nanoTime();
        assertFalse(Workers.asTheyFinish(tasks, (sofar, failures, last) -> {
            seen.add(sofar);
            return false;
        }));
        assertTrue(System.nanoTime() - t0 < TimeUnit.SECONDS.toNanos(3));
        assertEquals(1, seen.size());
        assertEquals("a", seen.get(0).get(0));
        assertNull(seen.get(0).get(1));
    }

    /** Nothing to ask: handed over once, empty and last. */
    @Test(timeout = 15_000) // a broken version hangs: fails instead
    public void noTasks() {
        List<String> seen = new ArrayList<>();
        assertTrue(Workers.<String>asTheyFinish(new ArrayList<>(), (sofar, failures, last) -> {
            seen.add(sofar.size() + " " + failures + " " + last);
            return true;
        }));
        assertEquals(Arrays.asList("0 0 true"), seen);
    }

    /** Search, its live list and the multi-view picker all use it, and none waits on every service in turn any more. */
    @Test
    public void searchesUseIt() throws Exception {
        assertTrue(DriftTest.src("SearchActivity.java").split("Workers.asTheyFinish\\(asks", -1).length - 1 == 2);
        assertTrue(DriftTest.src("MultiView.java").contains("Workers.asTheyFinish(asks"));
        assertFalse(DriftTest.src("MultiView.java").contains("fut.get(6, java.util.concurrent.TimeUnit.SECONDS)"));
    }
}
