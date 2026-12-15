package app.rewind;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Chat replay beside a past stream: messages appear as the video reaches the moment they were sent.
 * Fetches a little ahead of the playback position, and starts over after a seek.
 */
final class ChatPanel extends ChatLines {
    private static final long CONTEXT_MS = 30_000; // after a seek, show the half minute before it
    private static final long AHEAD_MS = 20_000;

    private final ChatSource source;
    private final Store store;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<ChatSource.Message> pending = new ArrayDeque<>();
    private final java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
    private static final int MAX_SEEN = 5000;
    private long fetchedUntil = -1;
    private long lastNow = -1;
    private volatile int generation;
    private boolean fetching;
    private final TextView empty;
    /** The channel's emote words (Twitch / 7TV), loaded with the first batch. */
    private Service emoteService;
    private String emoteChannel = "";
    private volatile java.util.Map<String, String> emoteWords;

    /** Where its messages come from (null for a feed a page fills). */
    ChatSource source() {
        return source;
    }

    ChatPanel(Context c, ChatSource source, Store store) {
        super(c);
        this.source = source;
        this.store = store;
        setOrientation(VERTICAL);
        setGravity(Gravity.BOTTOM);
        setBackgroundColor(0xF0101315);
        setPadding(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12));
        empty = Ui.text(c, "Chat replay", 13, Ui.MUTED, true);
        addView(empty);
    }

    /** Whose emotes to show as pictures: Twitch's numeric user id, or Kick's channel slug. */
    void emotesFor(Service service, String channel) {
        emoteService = service;
        emoteChannel = channel == null ? "" : channel;
        emoteWords = null;
        cheers = null;
        Emotes.preload(service, emoteChannel);
    }

    private boolean available;
    private Runnable onAvailable;

    /** Whether this stream has any recorded chat, as far as is known (see {@link #lookForChat}). */
    boolean available() {
        return available;
    }

    private void setAvailable() {
        if (available) return;
        available = true;
        if (onAvailable != null) onAvailable.run();
    }

    /**
     * Some past streams have no recorded chat at all. Looks for a message at moments spread over the stream and
     * runs {@code found} on the main thread at the first one (or when the site can't be asked: better to offer
     * chat than to hide it). Nothing happens when there's none.
     */
    void lookForChat(long startMs, long durMs, Runnable found) {
        onAvailable = found;
        final int points = 24;
        io.execute(() -> {
            int failed = 0;
            boolean any = false;
            for (int i = 0; i < points && !any && !Thread.currentThread().isInterrupted(); i++) {
                long at = startMs + Math.round(durMs * ((0.1 + i * 0.618) % 1) * 0.98); // evenly spread, in a mixed order
                try {
                    any = !source.after(at).isEmpty();
                } catch (Exception e) {
                    if (++failed >= 3) any = true;
                }
            }
            if (any) main.post(() -> {
                if (!io.isShutdown()) setAvailable();
            });
        });
    }

    /** Call about once a second with the moment being watched (epoch ms). */
    void update(long nowMs) {
        if (nowMs <= 0) return;
        if (fetchedUntil < 0 || nowMs < lastNow - 5000 || nowMs > lastNow + 90_000) reset(nowMs - CONTEXT_MS);
        lastNow = nowMs;
        if (filters() != shownFilters) applyEmoteOnly();
        while (!pending.isEmpty() && pending.peekFirst().at <= nowMs) show(pending.pollFirst());
        if (!fetching && pending.size() < 40 && fetchedUntil < nowMs + AHEAD_MS) fetch();
    }

    private void reset(long from) {
        generation++;
        fetching = false;
        pending.clear();
        seen.clear();
        startOver(empty);
        fetchedUntil = Math.max(0, from);
    }

    private void fetch() {
        if (io.isShutdown()) return;
        fetching = true;
        final int gen = generation;
        final long from = fetchedUntil;
        io.execute(() -> {
            List<ChatSource.Message> got = null;
            try {
                got = source.after(from);
            } catch (Exception ignored) {
            }
            if (got != null) {
                java.util.Map<String, String> words = emoteWords;
                if (words == null && emoteService != null) emoteWords = words = Emotes.words(emoteService, emoteChannel);
                for (ChatSource.Message m : got) {
                    if (Thread.currentThread().isInterrupted()) break;
                    List<Emotes.Part> parts = m.parts != null ? m.parts : java.util.Collections.singletonList(new Emotes.Part(m.text, null));
                    m.rendered = rendered(Emotes.withWords(parts, words), m);
                    m.emoteOnly = m.rendered.emoteOnly;
                }
            }
            final List<ChatSource.Message> list = got;
            main.post(() -> {
                if (gen != generation) return;
                fetching = false;
                if (list == null) {
                    fetchedUntil = from + 5000; // skip ahead a little after an error
                    return;
                }
                long last = from;
                for (ChatSource.Message m : list) {
                    if (m.at > last) last = m.at;
                    if (m.id.isEmpty() || seen.add(m.id)) {
                        pending.addLast(m);
                        if (seen.size() > MAX_SEEN) {
                            java.util.Iterator<String> it = seen.iterator();
                            if (it.hasNext()) {
                                it.next();
                                it.remove();
                            }
                        }
                    }
                }
                // An empty answer means a quiet stretch; a batch stuck on one second moves on by a second.
                fetchedUntil = list.isEmpty() ? from + 15_000 : (last <= from ? from + 1000 : last);
            });
        });
    }

    /** Counts the replay for Chat stats as it plays (set by the stream view; may be null). */
    ChatStats stats;

    private void show(ChatSource.Message m) {
        ChatStats cs = stats;
        if (cs != null) {
            if (m.support != LiveChat.SUPPORT_ONLY) cs.message(m.user, m.roles, m.at); // a cheer alone is support, not a message
            if (m.rendered != null) cs.emotes(m.rendered.parts);
        }
        setAvailable();
        if (empty.getParent() != null) removeView(empty);
        SpannableStringBuilder b;
        if (m.rendered != null) {
            b = Emotes.spannable(getContext(), m.user, readable(m.color), m.rendered, store);
        } else {
            b = new SpannableStringBuilder();
            b.append(m.user);
            b.setSpan(new ForegroundColorSpan(readable(m.color)), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new StyleSpan(Typeface.BOLD), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.append("  ").append(m.text);
        }
        TextView t = new TextView(getContext());
        t.setText(b);
        t.setTextColor(Ui.TEXT);
        t.setTextSize(store.chatSize());
        t.setPadding(0, Ui.dp(getContext(), 3), 0, Ui.dp(getContext(), 3));
        shadow(t);
        // Filtered lines stay in the list, hidden, so switching a setting applies at once both ways.
        LiveChat.tag(t, m.user, m.emoteOnly, LiveChat.isBot(m.user, m.text), m.support, store, emoteService);
        addLine(t);
    }

    /**
     * Messages read off a page that plays its own chat replay in step (Twitch past streams in multi-view):
     * shown as they come, in this panel's look, with emotes as pictures and the chat filters applied.
     */
    void push(List<ChatSource.Message> list) {
        if (list.isEmpty() || io.isShutdown()) return;
        final int gen = generation;
        try {
            io.execute(() -> {
                java.util.Map<String, String> words = emoteWords;
                if (words == null && emoteService != null) emoteWords = words = Emotes.words(emoteService, emoteChannel);
                java.util.Set<String> cheers = this.cheers;
                if (cheers == null && emoteService == Service.TWITCH) this.cheers = cheers = Emotes.cheerNames(emoteChannel);
                for (ChatSource.Message m : list) {
                    if (Thread.currentThread().isInterrupted()) return;
                    List<Emotes.Part> parts = m.parts != null ? m.parts : java.util.Collections.singletonList(new Emotes.Part(m.text, null));
                    Support.countPage(stats, m.user, m.text, parts, cheers);
                    // A sub, resub or gift: Twitch's page writes it as a line from the person, starting with their own name.
                    // It says it as live chat does ("⭐ Resubscribed · 39 months · Tier 1"), the name only once.
                    if (cheers != null && Support.pageNotice(m.user, m.text)) {
                        int[] kind = new int[1];
                        m.text = Support.pageSub(m.user, m.text);
                        parts = Support.line(m.text, null, kind);
                        m.support = kind[0];
                    } else if (cheers != null) { // Twitch's page writes a cheer as words: shown as support, like live chat
                        List<List<Emotes.Part>> said = new java.util.ArrayList<>();
                        long bits = Support.pageCheers(parts, cheers, said);
                        if (bits > 0) {
                            int[] kind = new int[1];
                            m.text = LiveChat.textOf(said.get(0)).trim();
                            parts = Support.line(Support.bits(bits), said.get(0).isEmpty() ? null : said.get(0), kind);
                            m.support = kind[0];
                        }
                    }
                    m.rendered = rendered(Emotes.withWords(parts, words), m);
                    m.emoteOnly = m.rendered.emoteOnly;
                }
                main.post(() -> {
                    if (gen != generation) return;
                    if (filters() != shownFilters) applyEmoteOnly();
                    for (ChatSource.Message m : list) show(m);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    /** The channel's cheer names (Twitch only), loaded with its emotes. */
    private volatile java.util.Set<String> cheers;

    /** After a seek: the page starts its chat over, so this does too. */
    void clearLines() {
        reset(0);
    }

    /** A line's pictures loaded (off the main thread): its emotes, badges, and the channel's own pictures in its support. */
    private Emotes.Rendered rendered(List<Emotes.Part> parts, ChatSource.Message m) {
        return Emotes.render(Support.pictured(parts, emoteService, emoteChannel), true, Badges.resolve(m.badges, emoteChannel));
    }

    private int shownFilters;

    private int filters() {
        return (store.hideEmoteOnly() ? 1 : 0) | (store.hideBots() ? 2 : 0) | (store.chatBadges() ? 4 : 0) | (store.showSupport() ? 8 : 0)
                | (store.chatAvatars() ? 16 : 0);
    }

    /** Shows or hides the filtered lines already on screen (after a filter setting changes). */
    void applyEmoteOnly() {
        shownFilters = filters();
        LiveChat.applyFilters(lines(), store, emoteService);
    }

    /** After the text size changes: resize the lines already shown. */
    void applyTextSize() {
        ChatLines at = lines();
        for (int i = 0; i < at.getChildCount(); i++) {
            View v = at.getChildAt(i);
            if (v instanceof TextView && v != empty) ((TextView) v).setTextSize(store.chatSize());
        }
    }

    private boolean clear;

    /** Clear: transparent over the video with a text shadow; solid dark panel when beside the video. */
    void setClear(boolean on) {
        clear = on;
        ChatLayout.background(this, on);
        ChatLines at = lines();
        for (int i = 0; i < at.getChildCount(); i++) if (at.getChildAt(i) instanceof TextView) shadow((TextView) at.getChildAt(i));
    }

    private void shadow(TextView t) {
        if (clear) t.setShadowLayer(Ui.dp(getContext(), 3), 0, Ui.dp(getContext(), 1), 0xFF000000);
        else t.setShadowLayer(0, 0, 0, 0);
    }

    /** Very dark name colours are hard to read on the dark panel. */
    void release() {
        generation++;
        io.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
