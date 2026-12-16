package app.rewind;

/**
 * What a longer job (an import, a transfer between TVs) says when it ends, already in the TV's
 * language, and whether it changed anything. Callers check {@link #ok} rather than the words.
 */
final class Outcome {
    final String text;
    final boolean ok;

    private Outcome(String text, boolean ok) {
        this.text = text;
        this.ok = ok;
    }

    static Outcome done(String text) {
        return new Outcome(text, true);
    }

    static Outcome failed(String text) {
        return new Outcome(text, false);
    }

    /** The same result with a sentence added after it ("Not found on Twitch: …"). */
    Outcome plus(String more) {
        return more == null || more.isEmpty() ? this : new Outcome(text + " " + more, ok);
    }

    @Override
    public String toString() {
        return text;
    }
}
