package app.rewind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What each row on the home screen was last drawn from, so a row that would come out the same isn't built again.
 * Text is compared by what it says; anything else (a channel from the last live check) has to be the very same object,
 * as the tiles act on it. Every live check brings new ones, so rows are still redrawn after each.
 */
final class RowKeys<R> {
    private final Map<R, List<Object>> drawn = new WeakHashMap<>();

    /** Remembers what the row is drawn from now; true when that's what it already shows. */
    boolean same(R row, List<Object> now) {
        List<Object> was = drawn.put(row, new ArrayList<>(now));
        if (was == null || was.size() != now.size()) return false;
        for (int i = 0; i < now.size(); i++) {
            Object a = was.get(i), b = now.get(i);
            if (a != b && !(a instanceof String && a.equals(b))) return false;
        }
        return true;
    }

    /** The row was emptied or filled with something else. */
    void forget(R row) {
        drawn.remove(row);
    }
}
