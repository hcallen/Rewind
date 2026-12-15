package app.rewind;

import java.io.IOException;
import java.util.List;

/** Chat messages of a past stream, fetched in order from a point in time. */
interface ChatSource {
    final class Message {
        String id = "";
        long at; // epoch ms
        String user = "";
        int color = 0xFFB0B8BD;
        String text = "";
        /** Nothing but emotes and emoji (hidden when that setting is on). */
        boolean emoteOnly;
        /** The message in pieces (text and emote pictures); null: just {@link #text}. */
        java.util.List<Emotes.Part> parts;
        /** Shown before the name (see {@link Badges}); null: none. */
        java.util.List<Emotes.Part> badges;
        /** {@link LiveChat#NO_SUPPORT}, {@link LiveChat#WITH_SUPPORT} or {@link LiveChat#SUPPORT_ONLY} (see {@link Support}). */
        int support;
        /** What the sender's badges say, for Chat stats (see {@link ChatStats}). */
        int roles;
        /** Filled in off the main thread before showing: pieces with their pictures loaded. */
        Emotes.Rendered rendered;
    }

    /** True when the text has no letters or digits once the site's emotes are taken out (only emoji, symbols, spaces). */
    static boolean onlyEmoji(String textWithoutEmotes) {
        String t = textWithoutEmotes;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) return false;
            i += Character.charCount(cp);
        }
        return true;
    }

    /** Messages sent at or after {@code fromMs} (epoch ms), oldest first; a small batch per call. */
    List<Message> after(long fromMs) throws IOException;
}
