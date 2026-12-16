package app.rewind;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The one look-up a screen (or a stream) is waiting on before it opens something ("Checking the stream…"): asking
 * again for the same thing doesn't start another, and an answer that is no longer the one waited for opens nothing.
 */
final class Pending {
    private static final class Ask {
        final String what;

        Ask(String what) {
            this.what = what;
        }
    }

    /** By who is waiting; forgotten with it (a closed screen). */
    private final Map<Object, Ask> asked = new WeakHashMap<>();

    /**
     * {@code who} starts waiting for {@code what}. Null when it already is (press OK again: nothing more to do);
     * else the ticket to hand to {@link #answered}. Asking for something else takes over from what was asked before.
     */
    synchronized Object ask(Object who, String what) {
        Ask now = asked.get(who);
        if (now != null && now.what.equals(what)) return null;
        Ask mine = new Ask(what);
        asked.put(who, mine);
        return mine;
    }

    /** The answer came: true when it's still the one {@code who} waits for (and the wait is over), false to drop it. */
    synchronized boolean answered(Object who, Object ticket) {
        if (ticket == null || asked.get(who) != ticket) return false;
        asked.remove(who);
        return true;
    }

    /** {@code who} went on to something else: an answer still on its way opens nothing. */
    synchronized void forget(Object who) {
        asked.remove(who);
    }
}
