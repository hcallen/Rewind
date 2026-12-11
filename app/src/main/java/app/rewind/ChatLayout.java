package app.rewind;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Where chat sits and how much room it takes. At the left or right side the video gets narrower
 * to make room; in a corner the chat floats over the video.
 */
final class ChatLayout {
    /** The choices in the Chat position list: a side beside or over ("-over") the video, or a corner (always over it). */
    static final String[] PLACES = {"right", "right-over", "left", "left-over", "top-right", "bottom-right", "top-left", "bottom-left"};
    static final float[] WIDTH = {0.20f, 0.25f, 0.32f, 0.40f};
    static final float CORNER_HEIGHT = 0.50f;

    private ChatLayout() {
    }

    /** The saved position and background as one of {@link #PLACES}. */
    static String place(Store store) {
        String pos = store.chatPosition();
        return isSide(pos) && store.chatClear() ? pos + "-over" : pos;
    }

    /** Saves one of {@link #PLACES}. */
    static void setPlace(Store store, String place) {
        boolean over = place.endsWith("-over");
        String pos = over ? place.substring(0, place.length() - "-over".length()) : place;
        store.setChatPosition(pos);
        if (isSide(pos)) store.setChatClear(over);
    }

    static String label(String place) {
        switch (place) {
            case "right-over": return "Right side, over the video";
            case "left": return "Left side, beside the video";
            case "left-over": return "Left side, over the video";
            case "top-right": return "Top right, over the video";
            case "bottom-right": return "Bottom right, over the video";
            case "top-left": return "Top left, over the video";
            case "bottom-left": return "Bottom left, over the video";
            default: return "Right side, beside the video";
        }
    }

    static String sizeLabel(int s) {
        return s <= 0 ? "Small" : s == 1 ? "Medium" : s == 2 ? "Large" : "Extra large";
    }

    /** Every place's label, in {@link #PLACES} order. */
    static String[] labels() {
        String[] out = new String[PLACES.length];
        for (int i = 0; i < out.length; i++) out[i] = label(PLACES[i]);
        return out;
    }

    static int indexOf(String place) {
        return Math.max(0, java.util.Arrays.asList(PLACES).indexOf(place));
    }

    /** Every chat size's label, in {@link #WIDTH} order. */
    static String[] sizeLabels() {
        String[] out = new String[WIDTH.length];
        for (int i = 0; i < out.length; i++) out[i] = sizeLabel(i);
        return out;
    }

    static boolean isSide(String pos) {
        return pos.equals("left") || pos.equals("right");
    }

    private static boolean side(String pos) {
        return isSide(pos);
    }

    private static int width(Context c, int size) {
        return Math.round(c.getResources().getDisplayMetrics().widthPixels * WIDTH[Math.max(0, Math.min(3, size))]);
    }

    /** The chat's width inside `within` (a pane beside other streams keeps chat to part of the pane). */
    static int widthIn(View within, Store store) {
        Context c = within.getContext();
        int w = width(c, store.chatArea());
        int pw = within.getWidth();
        if (pw > 0 && pw < c.getResources().getDisplayMetrics().widthPixels * 0.9f) w = Math.min(w, Math.round(pw * 0.4f));
        return w;
    }

    /** A corner chat's height: half of what it sits in (in multi-view, its pane, not the whole screen). */
    private static int height(Context c, View parent) {
        int h = c.getResources().getDisplayMetrics().heightPixels;
        if (parent != null && parent.getHeight() > 0) h = Math.min(h, parent.getHeight() - parent.getPaddingTop() - parent.getPaddingBottom());
        return Math.round(h * CORNER_HEIGHT);
    }

    /**
     * Places `chat` in its FrameLayout. When it's shown at a side and not over the video, `video`
     * gets a margin on that side.
     */
    static void place(View chat, View video, boolean on, boolean overVideo, Store store) {
        Context c = chat.getContext();
        String pos = store.chatPosition();
        View parent = chat.getParent() instanceof View ? (View) chat.getParent() : null;
        int w = parent != null ? widthIn(parent, store) : width(c, store.chatArea()), m = Ui.dp(c, 18);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) chat.getLayoutParams();
        if (lp == null) lp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.width = w;
        if (side(pos)) {
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = (pos.equals("left") ? Gravity.START : Gravity.END) | Gravity.TOP;
            lp.setMargins(0, 0, 0, 0);
        } else {
            lp.height = height(c, parent);
            lp.gravity = (pos.startsWith("top") ? Gravity.TOP : Gravity.BOTTOM) | (pos.endsWith("left") ? Gravity.START : Gravity.END);
            lp.setMargins(m, m, m, m);
        }
        chat.setLayoutParams(lp);
        chat.setAlpha(side(pos) || overVideo ? 1f : 0.92f);
        if (video != null) {
            ViewGroup.MarginLayoutParams v = (ViewGroup.MarginLayoutParams) video.getLayoutParams();
            boolean push = on && !overVideo && side(pos);
            v.leftMargin = push && pos.equals("left") ? w : 0;
            v.rightMargin = push && pos.equals("right") ? w : 0;
            video.setLayoutParams(v);
        }
    }

    /** {left, right} margins for bars along the bottom, so they stay clear of the chat. */
    static int[] barMargins(View within, Store store, boolean on) {
        if (!on) return new int[]{0, 0};
        Context c = within.getContext();
        String pos = store.chatPosition();
        int w = widthIn(within, store) + (side(pos) ? 0 : Ui.dp(c, 18));
        boolean bottomOrSide = side(pos) || pos.startsWith("bottom");
        if (!bottomOrSide) return new int[]{0, 0};
        return pos.endsWith("left") ? new int[]{w, 0} : new int[]{0, w};
    }
}
