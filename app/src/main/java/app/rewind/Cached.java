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
    /** How many times {@link #forget} was called: a fetch it overtook isn't kept. */
    private volatile int changes;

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
            int before = stamp();
            v = fetch.get();
            put(v, before); // not one that changed while it was fetched
            return v;
        }
    }

    /** Taken before measuring something to {@link #put}: a {@link #forget} after it makes that measure too old. */
    int stamp() {
        return changes;
    }

    /** Keeps a value measured since {@code since} (a {@link #stamp}), as if just fetched: not if it changed meanwhile. */
    synchronized void put(T value, int since) {
        if (since == changes) held = new Held<>(value, System.currentTimeMillis());
    }

    /** It has changed: the next {@link #get} fetches again. */
    synchronized void forget() {
        changes++;
        held = null;
    }
}
