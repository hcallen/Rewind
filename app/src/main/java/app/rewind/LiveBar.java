package app.rewind;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Bottom bar over a live stream: who's live, and From the start · Past streams · Follow. */
final class LiveBar extends LinearLayout {
    private final Activity a;
    private final ImageLoader images;
    private final Store store;
    private final Runnable fromStart, touched, multi;
    private TextView first;

    LiveBar(Activity a, ImageLoader images, Store store, Runnable fromStart, Runnable multi, Runnable touched) {
        super(a);
        this.a = a;
        this.images = images;
        this.store = store;
        this.fromStart = fromStart;
        this.touched = touched;
        this.multi = multi;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Ui.dp(a, 48), Ui.dp(a, 36), Ui.dp(a, 48), Ui.dp(a, 32));
        setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
    }

    void show(Channel c) {
        removeAllViews();
        addView(Ui.avatarView(a, images, c.name, c.avatar, 72, c.live));
        LinearLayout info = new LinearLayout(a);
        info.setOrientation(VERTICAL);
        info.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), 0);
        LinearLayout name = new LinearLayout(a);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.addView(Ui.text(a, c.name, 24, Ui.TEXT, true));
        name.addView(Ui.serviceChip(a, c.service, 11), Ui.gap(a));
        info.addView(name);
        if (!c.liveTitle.isEmpty()) {
            TextView t = Ui.text(a, c.liveTitle, 16, Ui.TEXT, false);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(t);
        }
        info.addView(Ui.text(a, Ui.join(c.live ? "LIVE" : "Offline", c.liveCategory,
                c.live && c.viewers > 0 ? Ui.count(c.viewers) + " watching" : null), 14, c.live ? Ui.LIVE : Ui.MUTED, false));
        addView(info, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        first = null;
        if (c.live) {
            TextView start = Ui.button(a, "From the start");
            start.setOnClickListener(v -> fromStart.run());
            addView(start);
            first = start;
        }
        TextView past = Ui.button(a, "Past streams");
        past.setOnClickListener(v -> ChannelActivity.open(a, c));
        addView(past, first == null ? new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT) : Ui.gap(a));
        if (first == null) first = past;
        addView(Ui.followButton(a, store, c, touched), Ui.gap(a));
        if (c.live) {
            TextView mv = Ui.button(a, "Multi-view");
            mv.setOnClickListener(v -> multi.run());
            addView(mv, Ui.gap(a));
        }
    }

    void focusFirst() {
        if (first != null) first.requestFocus();
    }
}
