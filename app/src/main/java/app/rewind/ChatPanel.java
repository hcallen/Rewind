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
final class ChatPanel extends LinearLayout {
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

    /** Call about once a second with the moment being watched (epoch ms). */
    void update(long nowMs) {
        if (nowMs <= 0) return;
        if (fetchedUntil < 0 || nowMs < lastNow - 5000 || nowMs > lastNow + 90_000) reset(nowMs - CONTEXT_MS);
        lastNow = nowMs;
        boolean hide = store.hideEmoteOnly();
        while (!pending.isEmpty() && pending.peekFirst().at <= nowMs) {
            ChatSource.Message m = pending.pollFirst();
            if (hide && m.emoteOnly) continue;
            show(m);
        }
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
        if (empty.getParent() != null) removeView(empty);
        SpannableStringBuilder b = new SpannableStringBuilder();
        b.append(m.user);
        b.setSpan(new ForegroundColorSpan(readable(m.color)), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new StyleSpan(Typeface.BOLD), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append("  ").append(m.text);
        TextView t = new TextView(getContext());
        t.setText(b);
        t.setTextColor(Ui.TEXT);
        t.setTextSize(store.chatSize());
        t.setPadding(0, Ui.dp(getContext(), 3), 0, Ui.dp(getContext(), 3));
        shadow(t);
        addView(t);
        while (getChildCount() > MAX_LINES) removeViewAt(0);
    }

    /** After the text size changes: resize the lines already shown. */
    void applyTextSize() {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v instanceof TextView && v != empty) ((TextView) v).setTextSize(store.chatSize());
        }
    }

    private boolean clear;

    /** Clear: no background, text with a shadow so it reads over the video. */
    void setClear(boolean on) {
        clear = on;
        setBackground(on ? new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT,
                new int[]{0x66000000, 0x00000000}) : null);
        if (!on) setBackgroundColor(0xF0101315);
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
