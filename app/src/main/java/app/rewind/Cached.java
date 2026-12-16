package app.rewind;

import java.io.IOException;

/**
 * Something fetched and kept for a while (a service's list of who's live). One fetch at a time: screens asking
 * together (home, Search, the pop-ups) wait for the same answer instead of each starting their own.
 */
final class Cached<T> {
    interface Fetch<T> {
        T get() throws IOException;
    }

    private static final class Held<T> {
        final T value;
        final long at;

        Held(T value, long at) {
            this.value = value;
            this.at = at;
        }
    }

    private final long keepMs;
    private final Object fetching = new Object();
    private volatile Held<T> held;

    Cached(long keepMs) {
        this.keepMs = keepMs;
    }

    /** What's kept, or null when there's nothing or it is too old. Never waits. */
    T peek() {
        Held<T> h = held;
        long age = h == null ? 0 : System.currentTimeMillis() - h.at;
        return h != null && age >= 0 && age < keepMs ? h.value : null;
    }

    /** What's kept, fetched first when there's nothing or it is too old. A fetch that fails keeps nothing. */
    T get(Fetch<T> fetch) throws IOException {
        T v = peek();
        if (v != null) return v;
        synchronized (fetching) {
            v = peek(); // someone else fetched it while this waited
            if (v != null) return v;
            v = fetch.get();
            held = new Held<>(v, System.currentTimeMillis());
            return v;
        }
    }
}
