package app.rewind;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * The last ids shown or counted, so the same one coming again (a list read twice, a feed opened again after a pause,
 * an alert sent two ways) is taken once. Bounded: past {@code most}, the oldest are forgotten. Any thread.
 */
final class Seen {
    private final LinkedHashSet<String> ids = new LinkedHashSet<>();
    private final int most;

    Seen(int most) {
        this.most = Math.max(1, most);
    }

    /** True the first time an id comes (it's remembered); an empty id can't be told apart, so it is always new. */
    synchronized boolean first(String id) {
        if (id == null || id.isEmpty()) return true;
        if (!ids.add(id)) return false;
        if (ids.size() > most) {
            java.util.Iterator<String> it = ids.iterator();
            it.next();
            it.remove();
        }
        return true;
    }

    synchronized boolean has(String id) {
        return id != null && ids.contains(id);
    }

    synchronized boolean isEmpty() {
        return ids.isEmpty();
    }

    synchronized void clear() {
        ids.clear();
    }

    /** The ids remembered, oldest first. */
    synchronized List<String> ids() {
        return new ArrayList<>(ids);
    }
}
