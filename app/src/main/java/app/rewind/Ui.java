package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Shared look: colours, cards and rows built in code (no XML layouts). */
final class Ui {
    static final int BG = 0xFF0E1012;
    static final int CARD = 0xFF1B1F22;
    static final int CARD_FOCUS = 0xFF2A3035;
    static final int ACCENT = 0xFF5EE37A;
    static final int TEXT = 0xFFF2F4F5;
    static final int MUTED = 0xFF9AA3A8;
    static final int LIVE = 0xFFE5383B;

    static final int WIDE_W = 216; // dp, 16:9 cards
    static final int CHANNEL_W = 136; // dp, round avatar cards

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        return rawText(c, I18n.t(s), sp, color, bold);
    }

    /** Like {@link #text}, without translating — for user-authored names and stream titles. */
    static TextView rawText(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TriText(c);
        t.setText(s == null ? "" : s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** What the remote's keys do here, each key as a keycap ({@link KeyHints}). */
    static TextView keys(Context c, String hint, float sp, int color, boolean bold) {
        TextView t = rawText(c, "", sp, color, bold);
        t.setText(KeyHints.of(hint));
        return t;
    }

    static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    /** Card background that shows an accent ring when focused. */
    static StateListDrawable cardBg(Context c) {
        GradientDrawable focused = rounded(CARD_FOCUS, dp(c, 10));
        focused.setStroke(dp(c, 3), ACCENT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, rounded(CARD, dp(c, 10)));
        return s;
    }

    static void makeFocusable(View v) {
        v.setFocusable(true);
        v.setFocusableInTouchMode(false);
        v.setClickable(true);
        // Focus often moves several times during layout or a held arrow. Only start the
        // marquee after it settles, and avoid measuring short lines a second time.
        Runnable marquee = () -> {
            if (v.isFocused() && v.isShown()) scrollLines(v, true);
        };
        v.setOnFocusChangeListener((view, has) -> {
            view.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(120).start();
            view.removeCallbacks(marquee);
            if (has) view.postDelayed(marquee, 500);
            else scrollLines(view, false);
        });
    }

    private static final Object SCROLLS = "scrolls";

    /** Times a long title scrolls by: enough to read it. Going on for good would redraw the whole screen for good. */
    static final int SCROLL_TIMES = 3;

    /** A one-line text that, when its card is focused, scrolls sideways so all of it can be read. */
    static void scrollWhenFocused(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMarqueeRepeatLimit(SCROLL_TIMES);
        t.setTag(SCROLLS);
    }

    /** Keeps every line the same height: emoji and other scripts would otherwise make a tile taller than its neighbours. */
    private static void evenLines(TextView t) {
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setFallbackLineSpacing(false);
    }

    private static void scrollLines(View v, boolean on) {
        if (v.getTag() == SCROLLS && v instanceof TextView) {
            TextView t = (TextView) v;
            android.text.Layout layout = t.getLayout();
            if (on && layout != null && layout.getLineCount() == 1 && layout.getEllipsisCount(0) == 0
                    && layout.getLineWidth(0) <= t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight()) return;
            t.setEllipsize(on ? TextUtils.TruncateAt.MARQUEE : TextUtils.TruncateAt.END);
            t.setSelected(on); // a marquee runs while selected
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) scrollLines(g.getChildAt(i), on);
        }
    }

    static TextView button(Context c, String label) {
        TextView b = text(c, label, 14, TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 18), dp(c, 8), dp(c, 18), dp(c, 8));
        GradientDrawable focused = rounded(ACCENT, dp(c, 22));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, rounded(0xFF2A3035, dp(c, 22)));
        b.setBackground(s);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnFocusChangeListener((v, has) -> ((TextView) v).setTextColor(has ? 0xFF0B0D0E : TEXT));
        return b;
    }

    /** A button with a small icon before its label; the icon turns dark with the text when focused. */
    static TextView button(Context c, String label, int icon) {
        TextView b = button(c, label);
        android.graphics.drawable.Drawable d = c.getDrawable(icon);
        if (d == null) return b;
        d = d.mutate();
        int s = dp(c, 18);
        d.setBounds(0, 0, s, s);
        b.setCompoundDrawablesRelative(d, null, null, null);
        b.setCompoundDrawablePadding(dp(c, 7));
        b.setCompoundDrawableTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0D0E, TEXT}));
        b.setPadding(dp(c, 14), dp(c, 8), dp(c, 18), dp(c, 8));
        return b;
    }

    /** A titled horizontal row. Cards go into the returned LinearLayout. */
    static LinearLayout row(Context c, LinearLayout parent, String title) {
        TextView t = text(c, title, 18, TEXT, true);
        t.setPadding(dp(c, 22), dp(c, 12), 0, dp(c, 2));
        parent.addView(t);
        final int pad = dp(c, 16);
        final int breathe = dp(c, 24);
        HorizontalScrollView hs = new HorizontalScrollView(c) {
            @Override
            protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) {
                if (getChildCount() == 0) return 0;
                int width = getWidth();
                int screenLeft = getScrollX() + pad;
                int screenRight = getScrollX() + width - pad;
                if (rect.left <= pad + breathe) return -getScrollX(); // snap cleanly all the way to the first tile
                if (rect.right > screenRight && rect.left > screenLeft) {
                    return Math.min(rect.right - screenRight + breathe, rect.left - screenLeft);
                }
                if (rect.left < screenLeft && rect.right < screenRight) {
                    return -Math.min(screenLeft - rect.left + breathe, screenRight - rect.right);
                }
                return 0;
            }
        };
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        hs.setPadding(pad, dp(c, 6), dp(c, 36), dp(c, 6));
        LinearLayout items = new LinearLayout(c);
        items.setOrientation(LinearLayout.HORIZONTAL);
        items.setClipChildren(false);
        hs.addView(items);
        parent.addView(hs);
        items.setTag(t); // title, so callers can hide an empty row
        return items;
    }

    static void setRowVisible(LinearLayout items, boolean visible) {
        int vis = visible ? View.VISIBLE : View.GONE;
        ((View) items.getParent()).setVisibility(vis);
        if (items.getTag() instanceof View) ((View) items.getTag()).setVisibility(vis);
    }

    static LinearLayout.LayoutParams cardParams(Context c, int widthDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, widthDp), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
        return lp;
    }

    /** One picture, badge and text layout for live, recorded and partially watched streams. */
    private static LinearLayout streamCard(Context c, int width, ImageLoader images, Service service,
                                           String thumbnail, String title, String channel, String details,
                                           boolean live, long duration, float progress, boolean started) {
        String heading = title == null ? "" : title.trim();
        if (heading.isEmpty()) heading = channel;
        String subtitle = heading.equalsIgnoreCase(channel) ? details
                : channel.isEmpty() ? details : details.isEmpty() ? channel : channel + " · " + details;
        LinearLayout card = wideCard(c, width, images, thumbnail == null ? "" : thumbnail,
                live ? "LIVE" : clock(duration), live ? LIVE : 0xCC000000, progress, heading, subtitle);
        return inProgress(tag(card, service), started);
    }

    static LinearLayout liveCard(Context c, int width, ImageLoader images, Channel ch, Store store) {
        return streamCard(c, width, images, ch.service, ch.thumbUrl(), ch.liveTitle, J.first(ch.name, ch.login),
                liveDetails(ch), true, 0, 0, store.liveProgressFor(ch) != null);
    }

    /** The line under a live stream's title. */
    static String liveDetails(Channel ch) {
        return join(ch.viewers > 0 ? I18n.f("%s watching", count(ch.viewers)) : null, liveFor(ch), ch.liveCategory);
    }

    static LinearLayout videoCard(Context c, int width, ImageLoader images, Video v, Store.Progress p) {
        return streamCard(c, width, images, v.service, v.thumb, v.title, J.first(v.channelName, v.channelLogin),
                videoSubtitle(c, v, p), v.live, v.durationMs, p == null ? 0 : p.fraction(), started(p));
    }

    static LinearLayout resumeCard(Context c, ImageLoader images, Store.Progress p, String details) {
        Video v = p.video;
        return streamCard(c, WIDE_W, images, v.service, v.thumb, v.title, J.first(v.channelName, v.channelLogin),
                details, p.live, p.durationMs, p.fraction(), started(p));
    }

    /** 16:9 card: picture, optional badge, optional progress bar, a title and a line under it (each scrolls while focused if too long). */
    static LinearLayout wideCard(Context c, ImageLoader images, String imageUrl, String badge, int badgeColor,
                                 float progress, String title, String subtitle) {
        return wideCard(c, WIDE_W, images, imageUrl, badge, badgeColor, progress, title, subtitle);
    }

    static LinearLayout wideCard(Context c, int widthDp, ImageLoader images, String imageUrl, String badge, int badgeColor,
                                 float progress, String title, String subtitle) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBg(c));
        card.setPadding(dp(c, 5), dp(c, 5), dp(c, 5), dp(c, 8));
        makeFocusable(card);

        int w = dp(c, widthDp - 10);
        if (imageUrl == null) {
            // Text-only card (hints, "More").
            card.setMinimumHeight(dp(c, 90));
            card.setGravity(Gravity.CENTER_VERTICAL);
        } else {
        FrameLayout pic = new FrameLayout(c);
        pic.setBackground(rounded(0xFF101315, dp(c, 6)));
        pic.setClipToOutline(true);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.addView(iv, new FrameLayout.LayoutParams(w, w * 9 / 16));
        if (!imageUrl.isEmpty()) images.load(imageUrl, iv, dp(c, 240));
        if (badge != null && !badge.isEmpty()) {
            TextView b = text(c, badge, 10, Color.WHITE, true);
            b.setBackground(rounded(badgeColor, dp(c, 4)));
            b.setPadding(dp(c, 6), dp(c, 2), dp(c, 6), dp(c, 2));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            lp.setMargins(0, 0, dp(c, 6), dp(c, 8));
            pic.addView(b, lp);
        }
        if (progress > 0) {
            View track = new View(c);
            track.setBackgroundColor(0x99000000);
            pic.addView(track, new FrameLayout.LayoutParams(w, dp(c, 5), Gravity.BOTTOM));
            View bar = new View(c);
            bar.setBackgroundColor(ACCENT);
            pic.addView(bar, new FrameLayout.LayoutParams(Math.max(dp(c, 4), Math.round(w * Math.min(1f, progress))), dp(c, 5), Gravity.BOTTOM | Gravity.START));
        }
        card.addView(pic);
        }

        TextView t = imageUrl == null ? text(c, title, 13, TEXT, true) : rawText(c, title, 13, TEXT, true);
        // One line each, and always both on picture tiles, so every tile is the same size; long ones scroll.
        scrollWhenFocused(t);
        evenLines(t);
        t.setPadding(dp(c, 4), dp(c, 8), dp(c, 4), 0);
        card.addView(t, new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (imageUrl != null || (subtitle != null && !subtitle.isEmpty())) {
            TextView s = imageUrl == null ? text(c, subtitle, 11, MUTED, false) : rawText(c, subtitle, 11, MUTED, false);
            scrollWhenFocused(s);
            evenLines(s);
            s.setPadding(dp(c, 4), dp(c, 2), dp(c, 4), 0);
            card.addView(s, new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return card;
    }

    /** Round avatar (or initial) with a name and a status line. */
    /** Round channel card with the service's badge under the picture. */
    static LinearLayout channelCard(Context c, ImageLoader images, Service s, String name, String avatar, boolean live, String status) {
        LinearLayout card = channelCard(c, images, name, avatar, live, status);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 6);
        card.addView(serviceChip(c, s, 9), 1, lp);
        return card;
    }

    static LinearLayout channelCard(Context c, ImageLoader images, String name, String avatar, boolean live, String status) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(cardBg(c));
        card.setPadding(dp(c, 8), dp(c, 14), dp(c, 8), dp(c, 12));
        makeFocusable(card);
        card.addView(avatarView(c, images, name, avatar, 80, live));
        TextView n = rawText(c, name, 13, TEXT, true);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        evenLines(n);
        n.setPadding(0, dp(c, 10), 0, 0);
        card.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView s = text(c, status, 11, live ? LIVE : MUTED, live);
        s.setGravity(Gravity.CENTER);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    static FrameLayout avatarView(Context c, ImageLoader images, String name, String avatar, int sizeDp, boolean liveRing) {
        int size = dp(c, sizeDp);
        FrameLayout f = new FrameLayout(c);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(0xFF2D3439);
        if (liveRing) ring.setStroke(dp(c, 3), LIVE);
        f.setBackground(ring);
        int pad = liveRing ? dp(c, 5) : 0;
        f.setPadding(pad, pad, pad, pad);
        TextView initial = text(c, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT), sizeDp / 2.6f, TEXT, true);
        initial.setGravity(Gravity.CENTER);
        f.addView(initial, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        iv.setClipToOutline(true);
        f.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (avatar != null && !avatar.isEmpty()) images.load(avatar, iv, size);
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return f;
    }

    static TextView message(Context c, String s) {
        TextView t = text(c, s, 14, MUTED, false);
        t.setPadding(dp(c, 48), dp(c, 8), dp(c, 48), dp(c, 8));
        return t;
    }

    // ---------------- formatting ----------------

    static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(Locale.US, "%d:%02d", m, sec);
    }

    static String count(long n) {
        if (n >= 1_000_000) return String.format(Locale.US, "%.1fM", n / 1e6);
        if (n >= 10_000) return (n / 1000) + "K";
        if (n >= 1000) return String.format(Locale.US, "%.1fK", n / 1e3);
        return String.valueOf(n);
    }

    static String when(Context c, long epochMs) {
        if (epochMs <= 0) return "";
        // Calendar days between then and today, in Rewind's menu language (not the TV's).
        java.util.Calendar a = java.util.Calendar.getInstance(), b = java.util.Calendar.getInstance();
        a.setTimeInMillis(epochMs);
        int days = 0;
        if (a.before(b)) {
            while (days < 8 && (a.get(java.util.Calendar.YEAR) != b.get(java.util.Calendar.YEAR)
                    || a.get(java.util.Calendar.DAY_OF_YEAR) != b.get(java.util.Calendar.DAY_OF_YEAR))) {
                a.add(java.util.Calendar.DAY_OF_YEAR, 1);
                days++;
            }
        }
        if (days == 0) return I18n.t("Today");
        if (days == 1) return I18n.t("Yesterday");
        if (days < 7) return I18n.f("%d days ago", days);
        java.util.Locale loc = I18n.locale();
        String pattern = android.text.format.DateFormat.getBestDateTimePattern(loc, "MMMd");
        return new java.text.SimpleDateFormat(pattern, loc).format(new java.util.Date(epochMs));
    }

    static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(I18n.t(p));
        }
        return b.toString();
    }

    /** Subtitle under a past-stream card, including where you left off. */
    static String videoSubtitle(Context c, Video v, Store.Progress p) {
        if (v.live) {
            return p != null && p.resumable() ? join("Live now", I18n.f("you\'re at %s", clock(p.positionMs))) : join("Live now · joins where it is now", v.category);
        }
        if (p != null && p.finished()) return join("Watched", when(c, v.startedAt), v.category);
        if (p != null && p.resumable()) return join(I18n.f("%s left", clock(p.durationMs - p.positionMs)), when(c, v.startedAt));
        // Not opened yet and from the last day.
        boolean fresh = p == null && v.startedAt > 0 && System.currentTimeMillis() - v.startedAt < 86_400_000L;
        return join(fresh ? "🆕 NEW" : "", when(c, v.startedAt), v.category);
    }

    // ---------------- service badges ----------------

    static TextView serviceChip(Context c, Service s, float sp) {
        TextView t = text(c, s.label, sp, s.textColor, true);
        t.setBackground(rounded(s.color, dp(c, 4)));
        t.setPadding(dp(c, 6), dp(c, 1), dp(c, 6), dp(c, 1));
        return t;
    }

    /** Puts the service's badge in the top-left corner of a card's picture. */
    static <T extends View> T tag(T card, Service s) {
        if (!(card instanceof ViewGroup) || ((ViewGroup) card).getChildCount() == 0) return card;
        View first = ((ViewGroup) card).getChildAt(0);
        if (!(first instanceof FrameLayout)) return card;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        lp.setMargins(dp(card.getContext(), 4), dp(card.getContext(), 4), 0, 0);
        ((FrameLayout) first).addView(serviceChip(card.getContext(), s, 9), lp);
        return card;
    }

    static LinearLayout.LayoutParams gap(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 12);
        return lp;
    }

    // ---------------- playing ----------------

    /** Opens a video; if there is a saved position, asks whether to resume. */
    static void openVideo(Activity a, Video v, Store store) {
        Store.Progress p = store.get(v);
        if (v.live && v.startedAt > 0 && !v.liveChecked) {
            // Saved as live: check it still is (it may have ended since), then open it.
            android.widget.Toast.makeText(a, I18n.t("Checking the stream…"), android.widget.Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                boolean live = true;
                long dur = v.durationMs;
                try {
                    // The channel first: a list asked for without knowing who's live shows every stream as past.
                    Provider pr = Provider.of(v.service);
                    Channel ch = pr.channel(v.service == Service.KICK ? J.first(v.channelLogin, v.channelId) : v.channelId);
                    if (ch != null && !ch.live) live = false;
                    if (ch != null) {
                        for (Video x : pr.videos(ch)) {
                            if (x.id.equals(v.id)) {
                                if (ch.live) live = x.live;
                                dur = Math.max(dur, x.durationMs);
                                break;
                            }
                        }
                    }
                } catch (Exception ignored) { // unknown: treated as still live
                }
                final boolean stillLive = live;
                final long d = dur;
                a.runOnUiThread(() -> {
                    if (a.isFinishing()) return;
                    if (!stillLive) {
                        store.markEnded(v, d);
                        v.live = false;
                        v.durationMs = d;
                    }
                    v.liveChecked = true;
                    openVideo(a, v, store);
                });
            }, "live-check").start();
            return;
        }
        if (v.live && v.startedAt > 0) {
            // Still live: join where the stream is now; once you've started it, your place and the start are offered too.
            v.liveChecked = false;
            if (p != null && p.positionMs > 0) liveChoices(a, v.title, () -> startVideoAtLive(a, v), v, p);
            else startVideoAtLive(a, v);
            return;
        }
        openFromStart(a, v, store);
    }

    /** From the beginning, or where you left off (asks which). Also for "From the start" on a live stream. */
    static void openFromStart(Activity a, Video v, Store store) {
        openFromStart(a, v, store, null);
    }

    static void openFromStart(Activity a, Video v, Store store, Runnable opened) {
        Store.Progress p = store.get(v);
        if (p != null && p.resumable()) {
            Sheet.show(a, v.title.isEmpty() ? "Video" : v.title, rows -> {
                rows.add(new Sheet.Row("▶  Resume", I18n.f("From %s", clock(p.positionMs)), () -> {
                    startVideo(a, v, p.positionMs);
                    if (opened != null) opened.run();
                }, false));
                rows.add(new Sheet.Row("⏮  Start from the beginning", null, () -> {
                    startVideo(a, v, 0);
                    if (opened != null) opened.run();
                }, false));
            });
        } else {
            startVideo(a, v, 0);
            if (opened != null) opened.run();
        }
    }

    /** A stream that's still live, from its newest point (the player's options can go back to the start). */
    static void startVideoAtLive(Activity a, Video v) {
        if (v.service == Service.KICK || v.service == Service.TWITCH) {
            // Kick's recording is a snapshot that ends short of live, and Twitch's plays its chat replay, not live
            // chat: the live stream itself is "now" (with live chat).
            Channel c = channelOf(v);
            c.live = true;
            openLive(a, c);
            return;
        }
        play(a, null, v, Math.max(0, System.currentTimeMillis() - v.startedAt - LiveScrub.MIN_BEHIND_MS), true);
    }

    /** A past stream (or a live stream's recording) from a spot. */
    static void startVideo(Activity a, Video v, long startMs) {
        play(a, null, v, startMs, false);
    }

    /** A live stream. */
    /** "Live for 2 h 13 min", or null when the start isn't known. */
    static String liveFor(Channel c) {
        if (c == null || !c.live || c.liveStartedAt <= 0) return null;
        long min = Math.max(1, (System.currentTimeMillis() - c.liveStartedAt) / 60_000);
        if (min > 7 * 24 * 60) return null; // a 24/7 channel's old start time says nothing
        String d = min < 60 ? min + " min" : min % 60 == 0 ? (min / 60) + " h" : (min / 60) + " h " + (min % 60) + " min";
        return I18n.f("Live for %s", d);
    }

    static void openLive(Activity a, Channel c) {
        play(a, c, null, 0, false);
    }

    /** A live channel picked from a list: when you've started its stream, asks live, your place, or the start. */
    static void openLive(Activity a, Channel c, Store store) {
        Store.Progress p = store.liveProgressFor(c);
        if (p == null) {
            openLive(a, c);
            return;
        }
        Video v = p.video;
        v.live = true;
        liveChoices(a, J.first(c.liveTitle, v.title, c.name), () -> openLive(a, c), v, p);
    }

    /** Watch live, Resume where you left off, or Watch from the start, for a live stream you've started. */
    private static void liveChoices(Activity a, String title, Runnable live, Video v, Store.Progress p) {
        Sheet.show(a, title.isEmpty() ? "Live stream" : title, rows -> {
            rows.add(new Sheet.Row("🔴  Watch live", "Where the stream is now", live, false));
            rows.add(new Sheet.Row("▶  Resume", I18n.f("From %s", clock(p.positionMs)), () -> startVideo(a, v, p.positionMs), false));
            rows.add(new Sheet.Row("⏮  Watch from the start", null, () -> startVideo(a, v, 0), false));
        });
    }

    /** Menu on a card does what holding OK does (its options). True when handled. */
    static boolean menuKey(Activity a, android.view.KeyEvent e) {
        if (e.getKeyCode() != android.view.KeyEvent.KEYCODE_MENU) return false;
        View f = a.getCurrentFocus();
        if (f == null || !f.isLongClickable()) return false;
        if (e.getAction() == android.view.KeyEvent.ACTION_UP) f.performLongClick();
        return true;
    }

    /** Puts an "In progress" badge in the top-right corner of a card's picture: a stream you've started. */
    static <T extends View> T inProgress(T card, boolean on) {
        if (!on || !(card instanceof ViewGroup) || ((ViewGroup) card).getChildCount() == 0) return card;
        View first = ((ViewGroup) card).getChildAt(0);
        if (!(first instanceof FrameLayout)) return card;
        Context c = card.getContext();
        TextView t = text(c, "In progress", 9, 0xFF0A0D0F, true);
        t.setBackground(rounded(ACCENT, dp(c, 4)));
        t.setPadding(dp(c, 6), dp(c, 1), dp(c, 6), dp(c, 1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.setMargins(0, dp(c, 4), dp(c, 4), 0);
        ((FrameLayout) first).addView(t, lp);
        return card;
    }

    /** Started and not finished. */
    static boolean started(Store.Progress p) {
        return p != null && p.resumable();
    }

    /** From inside the player, the highlighted stream changes in place; elsewhere the player opens. */
    private static void play(Activity a, Channel c, Video v, long startMs, boolean atLive) {
        if (a instanceof MultiView && !a.isFinishing()) ((MultiView) a).playHere(c, v, startMs, atLive);
        else MultiView.play(a, c, v, startMs, atLive);
    }

    /** Fetches the recording of a live stream and opens it from the start (or where you left off). */
    static void watchFromStart(Activity a, Channel c, Store store, java.util.concurrent.ExecutorService io, android.os.Handler main) {
        watchFromStart(a, c, store, io, main, null);
    }

    /** {@code opened} runs once the recording's player has been started (a live player closes itself then). */
    static void watchFromStart(Activity a, Channel c, Store store, java.util.concurrent.ExecutorService io, android.os.Handler main,
                               Runnable opened) {
        io.execute(() -> {
            Video rec = null;
            try {
                rec = Provider.of(c.service).liveRecording(c);
            } catch (Exception ignored) {
            }
            final Video v = rec;
            main.post(() -> {
                if (a.isFinishing()) return;
                if (v == null) {
                    android.widget.Toast.makeText(a, I18n.t("This stream's recording isn't available."), android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                openFromStart(a, v, store, opened);
            });
        });
    }

    static Channel channelOf(Video v) {
        Channel c = new Channel();
        c.service = v.service;
        c.id = v.channelId;
        c.login = v.channelLogin;
        c.name = v.channelName;
        c.avatar = v.avatar;
        return c;
    }

    /** Hold OK on a video: start over, watch later, mark watched, forget position, open channel. */
    static void videoOptions(Activity a, Video v, Store store, Runnable changed) {
        Sheet.show(a, v.title.isEmpty() ? "Video" : v.title, rows -> {
            Store.Progress p = store.get(v);
            if (v.live && v.startedAt > 0) rows.add(new Sheet.Row("🔴  Watch live", "Where the stream is now", () -> startVideoAtLive(a, v), false));
            rows.add(new Sheet.Row("⏮  Play from the beginning", null, () -> startVideo(a, v, 0), false));
            if (p != null && p.resumable()) rows.add(new Sheet.Row("▶  Resume", I18n.f("From %s", clock(p.positionMs)), () -> startVideo(a, v, p.positionMs), false));
            boolean queued = store.inWatchLater(v);
            if (!v.live) rows.add(new Sheet.Row(queued ? "✓  Remove from Watch later" : "🕒  Add to Watch later",
                    queued ? "In your Watch later row on home" : "Save to Watch later on home", () -> {
                if (queued) store.removeWatchLater(v);
                else store.addWatchLater(v);
                changed.run();
            }, false));
            if (p == null || !p.finished()) rows.add(new Sheet.Row("✓  Mark as watched", null, () -> {
                store.markWatched(v);
                changed.run();
            }, false));
            if (p != null) rows.add(new Sheet.Row("✕  Forget my position", null, () -> {
                store.clear(v);
                changed.run();
            }, false));
            rows.add(new Sheet.Row("👤  " + v.channelName, "Open the channel", () -> ChannelActivity.open(a, channelOf(v)), false));
            rows.add(hideRow(a, store, channelOf(v), changed));
        });
    }

    /** "Hide channel" for a tile's hold-OK menu: it's no longer suggested or shown in live lists and past streams. */
    static Sheet.Row hideRow(Activity a, Store store, Channel c, Runnable changed) {
        return new Sheet.Row("🚫  " + I18n.t("Hide channel"), I18n.t("Not shown in live lists, past streams or zapping · Settings ▶ Watching to show again"), () -> {
            store.setHidden(c, true);
            android.widget.Toast.makeText(a, I18n.f("%s is hidden", c.name == null || c.name.isEmpty() ? c.id : c.name), android.widget.Toast.LENGTH_LONG).show();
            if (changed != null) changed.run();
        }, false);
    }

    /** Pure-black OLED-friendly dim screen overlay for audio-only listening; any key wakes it. */
    static FrameLayout dimOverlay(Context c, String label) {
        FrameLayout f = new FrameLayout(c);
        f.setBackgroundColor(0xFF000000);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = label == null || label.isEmpty() ? text(c, "Audio playing", 18, 0xFF555E66, true)
                : rawText(c, label, 18, 0xFF555E66, true);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(title);
        TextView hint = text(c, "Audio only · lowest picture quality · press any key for the picture", 13, 0xFF3E464D, false);
        hint.setPadding(0, dp(c, 8), 0, 0);
        box.addView(hint);
        f.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        f.setVisibility(View.GONE);
        return f;
    }

    /**
     * A past stream's bookmarks: add one here, jump to one, hold OK on one to delete it, or delete them all.
     * Back returns to {@code back} (the options menu).
     */
    static void bookmarksSheet(Activity a, Video v, Store store, java.util.function.LongSupplier now,
                               java.util.function.LongConsumer onJump, Runnable onChanged, Runnable back) {
        Runnable reopen = () -> bookmarksSheet(a, v, store, now, onJump, onChanged, back);
        Sheet.show(a, "Bookmarks", rows -> {
            long at = now.getAsLong();
            rows.add(new Sheet.Row("🔖  Bookmark this spot", "Save " + clock(at), () -> {
                store.addBookmark(v, at);
                if (onChanged != null) onChanged.run();
                android.widget.Toast.makeText(a, I18n.f("Bookmarked at %s", clock(at)), android.widget.Toast.LENGTH_SHORT).show();
            }, true));
            java.util.List<Long> bms = store.bookmarks(v);
            for (Long ms : bms) {
                rows.add(new Sheet.Row(I18n.f("📍  Jump to %s", clock(ms)), null, () -> onJump.accept(ms), false)
                        .hold(() -> Sheet.show(a, I18n.f("Bookmark at %s", clock(ms)), del -> {
                            del.add(new Sheet.Row("🗑  Delete", null, () -> {
                                store.removeBookmark(v, ms);
                                if (onChanged != null) onChanged.run();
                                reopen.run();
                            }, false));
                            del.add(new Sheet.Row("Cancel", null, reopen, false));
                        }).onBack(reopen)));
            }
            if (!bms.isEmpty()) {
                rows.add(new Sheet.Row("🗑  Delete all bookmarks", I18n.bookmarks(bms.size()), () ->
                        Sheet.show(a, "Delete all bookmarks?", del -> {
                            del.add(new Sheet.Row("🗑  Delete all", I18n.bookmarks(store.bookmarks(v).size()), () -> {
                                store.clearBookmarks(v);
                                if (onChanged != null) onChanged.run();
                                reopen.run();
                            }, false));
                            del.add(new Sheet.Row("Cancel", null, reopen, false));
                        }).onBack(reopen), false));
            }
        }).hint("OK  choose  ·  Hold OK  delete  ·  BACK  options").onBack(back);
    }

    /**
     * A setting with several choices as a sub-menu: every choice listed, the current one ticked. Choosing one
     * applies it and goes {@code back} (to the options menu), as Back does.
     */
    static void choiceSheet(Activity a, String title, String[] labels, int current, java.util.function.IntConsumer pick, Runnable back) {
        Sheet.show(a, title, rows -> {
            for (int i = 0; i < labels.length; i++) {
                final int k = i;
                rows.add(new Sheet.Row((i == current ? "✓  " : "     ") + I18n.t(labels[i]), null, () -> {
                    pick.accept(k);
                    back.run();
                }, false));
            }
        }).onBack(back).focusRow("✓");
    }

    /** Follow / Following button. */
    static TextView followButton(Activity a, Store store, Channel c, Runnable onChange) {
        TextView b = button(a, "");
        Runnable label = () -> b.setText(I18n.t(store.isFollowed(c) ? "Following ✓" : "Follow"));
        label.run();
        b.setOnClickListener(v -> {
            if (store.isFollowed(c)) store.unfollow(c);
            else store.follow(c);
            label.run();
            if (onChange != null) onChange.run();
        });
        return b;
    }



    /** Assign a channel to follow groups, create new groups, or delete empty/old ones. */
    static void groupSheet(Activity a, Store store, Channel c, Runnable onChange) {
        final String[] typed = {""};
        final Sheet[] ref = {null};
        ref[0] = Sheet.show(a, "Groups · " + c.name, rows -> {
            String q = typed[0].trim();
            java.util.List<Store.Group> all = store.groups();
            java.util.List<Store.Followed> followed = store.allFollowed();
            boolean exists = false;
            for (Store.Group g : all) if (g.name.equalsIgnoreCase(q)) exists = true;
            if (!q.isEmpty() && !exists) {
                rows.add(new Sheet.Row("➕  Create \"" + q + "\"", "Adds " + c.name + " to a new home row", () -> {
                    store.addGroup(q);
                    store.toggleGroup(q, c);
                    typed[0] = "";
                    if (onChange != null) onChange.run();
                }, false));
            }
            for (Store.Group g : all) {
                boolean in = store.inGroup(g.name, c);
                rows.add(new Sheet.Row((in ? "☑  " : "☐  ") + g.name, I18n.channels(Store.countIn(g, followed)), () -> {
                    store.toggleGroup(g.name, c);
                    if (onChange != null) onChange.run();
                }, true));
            }
            if (all.isEmpty() && q.isEmpty()) {
                rows.add(new Sheet.Row("📁  No groups yet", "Type a name above (or from your phone) to create one", () -> {}, true));
            }
            if (!all.isEmpty()) {
                rows.add(new Sheet.Row("🗑  Delete a group", null, () -> deleteGroupSheet(a, store, onChange), false));
            }
        }).search("New group name (or type from phone)", text -> {
            typed[0] = text;
            if (ref[0] != null) ref[0].refresh();
        });
    }

    private static void deleteGroupSheet(Activity a, Store store, Runnable onChange) {
        Sheet.show(a, "Delete group", rows -> {
            java.util.List<Store.Followed> followed = store.allFollowed();
            for (Store.Group g : store.groups()) {
                rows.add(new Sheet.Row("🗑  " + g.name, I18n.channels(Store.countIn(g, followed)), () -> {
                    store.deleteGroup(g.name);
                    if (onChange != null) onChange.run();
                }, true));
            }
        });
    }

    static void fullScreenBg(Activity a) {
        a.getWindow().setBackgroundDrawable(new ColorDrawable(BG));
    }
}
