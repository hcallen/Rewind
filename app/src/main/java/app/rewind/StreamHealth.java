package app.rewind;

import android.content.Context;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Pattern;

/** Per-pane diagnostics. Only samples while visible, on the player's normal update cycle. */
final class StreamHealth {
    enum State {
        LOADING("Loading…", 0xFFEBC16B), PLAYING("Playing", Ui.ACCENT),
        BUFFERING("Buffering", 0xFFFFB454), PAUSED("Paused", 0xFF9CCEFF),
        ENDED("The stream has ended.", Ui.MUTED), ERROR("Playback error", 0xFFFF7878);

        final String label;
        final int color;

        State(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    private static final Pattern RESOLUTION = Pattern.compile("[1-9][0-9]{0,4}x[1-9][0-9]{0,4}");
    private final TextView panel;
    private State previous;
    private long lastSample, bufferedMs;

    StreamHealth(FrameLayout root) {
        Context c = root.getContext();
        panel = Ui.text(c, "", 12, 0xFFE6EDF3, false);
        panel.setBackground(Ui.rounded(0x800D1117, Ui.dp(c, 8)));
        panel.setVisibility(View.GONE);
        root.addView(panel, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        place(false, 0, 0);
    }

    void place(boolean small, int left, int top) {
        Context c = panel.getContext();
        int pad = Ui.dp(c, small ? 8 : 20);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        lp.setMargins(left + pad, Math.max(top + pad, small ? Ui.dp(c, 54) : 0), pad, 0);
        panel.setLayoutParams(lp);
        panel.setTextSize(TypedValue.COMPLEX_UNIT_SP, small ? 10 : 12);
        int p = Ui.dp(c, small ? 8 : 12), q = Ui.dp(c, small ? 5 : 8);
        panel.setPadding(p, q, p, q);
    }

    boolean shown() {
        return panel.getVisibility() == View.VISIBLE;
    }

    Sheet.Row row() {
        return new Sheet.Row("📊  Stream health", shown() ? "Shown" : "Hidden", () -> {
            if (shown()) panel.setVisibility(View.GONE);
            else {
                previous = null;
                bufferedMs = 0;
                panel.setVisibility(View.VISIBLE);
                render(State.LOADING, "", -1, -1, -1);
            }
        }, true);
    }

    void suspend() {
        previous = null;
    }

    static String format(String resolution, double fps, double kbps) {
        StringBuilder b = new StringBuilder(resolution);
        if (fps > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(Math.round(fps)).append(" fps");
        }
        if (kbps > 0) {
            if (b.length() > 0) b.append(" · ");
            b.append(String.format(Locale.ROOT, "%.2f Mbps", kbps / 1000));
        }
        return b.toString();
    }

    void web(State state, JSONObject stats, boolean live) {
        if (stats == null) {
            render(state, "", -1, -1, -1);
            return;
        }
        String resolution = stats.optString("videoResolution", "");
        if (!RESOLUTION.matcher(resolution).matches()) resolution = "";
        String info = format(resolution.replace('x', '×'), stats.optDouble("fps", -1), stats.optDouble("playbackRate", -1));
        double speed = stats.optDouble("speed", -1);
        if (speed > 0) info += (info.isEmpty() ? "" : "\n") + I18n.t("Speed") + "  " + StreamView.speedLabel((float) speed);
        render(state, info, stats.optDouble("bufferSize", -1),
                live ? stats.optDouble("hlsLatencyBroadcaster", -1) : -1, stats.optLong("skippedFrames", -1));
    }

    void render(State state, String info, double buffer, double delay, long drops) {
        long now = SystemClock.uptimeMillis();
        // Ignore gaps from a suspended player or WebView. Buffering time starts when the panel opens.
        if (previous == State.BUFFERING && now - lastSample <= 2500) bufferedMs += now - lastSample;
        previous = state;
        lastSample = now;
        String title = "●  " + I18n.t(state.label);
        StringBuilder b = new StringBuilder(title);
        if (!info.isEmpty()) b.append('\n').append(info);
        if (buffer >= 0) line(b, "Buffer", buffer);
        if (delay >= 0) line(b, "Live delay", delay);
        if (drops >= 0) b.append('\n').append(I18n.t("Dropped frames")).append("  ").append(drops);
        line(b, "Time buffering", bufferedMs / 1000.0);
        if (b.toString().contentEquals(panel.getText())) return;
        SpannableString text = new SpannableString(b);
        text.setSpan(new ForegroundColorSpan(state.color), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        panel.setText(text);
    }

    private static void line(StringBuilder b, String label, double seconds) {
        b.append('\n').append(I18n.t(label)).append(String.format(Locale.ROOT, "  %.1f s", seconds));
    }
}
