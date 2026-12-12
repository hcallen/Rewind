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
}
