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
    private static final int MAX_LINES = 40;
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
    private int generation;
    private boolean fetching;
    private final TextView empty;
    /** The channel's emote words (Twitch / 7TV), loaded with the first batch. */
    private Service emoteService;
    private String emoteChannel = "";
    private volatile java.util.Map<String, String> emoteWords;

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
        removeAllViews();
        addView(empty);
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
                    parts = Emotes.withWords(parts, words);
                    m.rendered = Emotes.render(parts, true, Badges.resolve(m.badges, emoteChannel));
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

    private void show(ChatSource.Message m) {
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
        LiveChat.tag(t, m.user, m.emoteOnly, LiveChat.isBot(m.user, m.text), store);
        addView(t);
        trim(MAX_LINES, MAX_LINES * 4);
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
                for (ChatSource.Message m : list) {
                    if (Thread.currentThread().isInterrupted()) return;
                    List<Emotes.Part> parts = m.parts != null ? m.parts : java.util.Collections.singletonList(new Emotes.Part(m.text, null));
                    m.rendered = Emotes.render(Emotes.withWords(parts, words), true, Badges.resolve(m.badges, emoteChannel));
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

    /** After a seek: the page starts its chat over, so this does too. */
    void clearLines() {
        reset(0);
    }

    private int shownFilters;

    private int filters() {
        return (store.hideEmoteOnly() ? 1 : 0) | (store.hideBots() ? 2 : 0) | (store.chatBadges() ? 4 : 0);
    }

    /** Shows or hides the filtered lines already on screen (after a filter setting changes). */
    void applyEmoteOnly() {
        shownFilters = filters();
        LiveChat.applyFilters(this, store);
    }

    /** After the text size changes: resize the lines already shown. */
    void applyTextSize() {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v instanceof TextView && v != empty) ((TextView) v).setTextSize(store.chatSize());
        }
    }

    private boolean clear;

    /** Clear: translucent over the video with a text shadow; solid dark panel when beside the video. */
    void setClear(boolean on) {
        clear = on;
        boolean side = ChatLayout.isSide(store.chatPosition());
        if (!side) {
            setBackground(Ui.rounded(0x940E0E10, Ui.dp(getContext(), 12)));
        } else if (on) {
            android.graphics.drawable.GradientDrawable.Orientation dir = store.chatPosition().equals("left")
                    ? android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT
                    : android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT;
            setBackground(new android.graphics.drawable.GradientDrawable(dir, new int[]{0x66000000, 0x00000000}));
        } else {
            setBackground(null);
            setBackgroundColor(0xF0101315);
        }
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof TextView) shadow((TextView) getChildAt(i));
    }

    private void shadow(TextView t) {
        if (clear) t.setShadowLayer(Ui.dp(getContext(), 3), 0, Ui.dp(getContext(), 1), 0xFF000000);
        else t.setShadowLayer(0, 0, 0, 0);
    }

    /** Very dark name colours are hard to read on the dark panel. */
    private static int readable(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, bl = c & 0xFF;
        return (r * 299 + g * 587 + bl * 114) / 1000 < 90 ? 0xFFB0B8BD : (c | 0xFF000000);
    }

    void release() {
        generation++;
        io.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
