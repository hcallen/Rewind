package app.rewind;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Background threads shared by every screen: reused instead of started for each refresh, and gone when idle. */
final class Workers {
    /** Lists, channels and pages fetched in parallel. */
    private static final ExecutorService NET = make(6, "fetch");
    /** Pictures for cards and logos. */
    static final ExecutorService IMAGES = make(4, "images");

    private Workers() {
    }

    private static ExecutorService make(int n, String name) {
        ThreadPoolExecutor p = new ThreadPoolExecutor(n, n, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
        p.allowCoreThreadTimeOut(true);
        return p;
    }

    /** One fetch on the shared threads. */
    static void run(Runnable r) {
        NET.execute(r);
    }

    /** One refresh's fetches on the shared threads; shutdownNow() cancels only these. */
    static Batch batch() {
        return new Batch();
    }

    static final class Batch {
        private final List<Future<?>> started = new ArrayList<>();

        synchronized <T> Future<T> submit(Callable<T> task) {
            Future<T> f = NET.submit(task);
            started.add(f);
            return f;
        }

        synchronized void shutdownNow() {
            for (Future<?> f : started) f.cancel(true);
            started.clear();
        }
    }

    /** What {@link #asTheyFinish} hands over each time a task finishes. */
    interface Each<T> {
        /**
         * {@code sofar}: every result in the tasks' order, null where a task hasn't finished or failed; {@code failures}:
         * how many failed; {@code last}: all have finished. Returns false to stop (what's left is cancelled).
         */
        boolean got(List<T> sofar, int failures, boolean last);
    }

    /**
     * Runs the tasks at once, on the shared threads, and hands over the results so far each time one finishes, so a
     * slow one (a service taking half a minute) doesn't hold back the others. Waits here until all have finished; false
     * when stopped or interrupted.
     */
    static <T> boolean asTheyFinish(List<Callable<T>> tasks, Each<T> each) {
        Batch pool = batch();
        LinkedBlockingQueue<Object[]> done = new LinkedBlockingQueue<>();
        int n = tasks.size();
        try {
            for (int i = 0; i < n; i++) {
                final int k = i;
                final Callable<T> t = tasks.get(i);
                pool.submit(() -> {
                    Object r;
                    try {
                        r = t.call();
                    } catch (Throwable e) {
                        r = e;
                    }
                    done.add(new Object[]{k, r});
                    return null;
                });
            }
            List<T> sofar = new ArrayList<>(java.util.Collections.nCopies(n, (T) null));
            if (n == 0) return each.got(sofar, 0, true);
            int failures = 0;
            for (int got = 0; got < n; got++) {
                Object[] d = done.take();
                if (d[1] instanceof Throwable) failures++;
                else {
                    @SuppressWarnings("unchecked") T r = (T) d[1];
                    sofar.set((Integer) d[0], r);
                }
                if (!each.got(new ArrayList<>(sofar), failures, got == n - 1)) return false;
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            pool.shutdownNow();
        }
    }
}
