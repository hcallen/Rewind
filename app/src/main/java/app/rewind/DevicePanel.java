package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;

import java.util.Map;

/**
 * Device status: the TV's own state (memory, CPU, network…), one panel for the whole player screen. It sits in one
 * stream's corner with that stream's other panels: in multi-view, the stream at that corner of the screen, so it's
 * never shown twice. It samples only while shown and the screen is in front.
 */
final class DevicePanel {
    static final long EVERY_MS = 2000;
    private final Activity a;
    private final Store store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Diagnostics.Device device = new Diagnostics.Device();
    final LinearLayout panel;
    private final InfoPanel view;
    /** The stream whose corner holds it now; null while there's none. */
    private StreamHealth host;
    private boolean started;
    /** Notified when it's shown, hidden or moved (the screen then finds its corner's stream). */
    private final Runnable moved;

    DevicePanel(Activity a, Store store, Runnable moved) {
        this.a = a;
        this.store = store;
        this.moved = moved;
        panel = StreamHealth.box(a);
        view = new InfoPanel(panel, null, () -> host == null ? 0 : host.roomPx());
        a.getSharedPreferences("settings", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(prefs);
    }

    /** Held here: preferences keep listeners only weakly. */
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener prefs = (sp, key) -> {
        if ("deviceShown".equals(key) || "devicePosition".equals(key)) main.post(this::sync);
    };

    /** Puts it in this stream's corner (null: none), taking it from the one before. */
    void hostIn(StreamHealth h) {
        if (h == host) return;
        if (host != null) host.dropDevice(panel);
        host = h;
        if (h != null) h.holdDevice(panel);
        sync();
    }

    /** The screen came to the front or went behind: sampling follows. */
    void started(boolean on) {
        started = on;
        sync();
    }

    /** Shows or hides it, and samples, as the setting and the screen say. */
    private void sync() {
        boolean want = store.deviceShown() && host != null;
        panel.setVisibility(want ? View.VISIBLE : View.GONE);
        main.removeCallbacks(tick);
        if (want && started) tick.run();
        if (moved != null) moved.run();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            render();
            main.postDelayed(this, EVERY_MS);
        }
    };

    private void render() {
        device.sample(a);
        view.begin();
        int s = device.state;
        view.title(I18n.t("Device status"), "●  " + I18n.t(Diagnostics.Device.STATES[s]), Diagnostics.Device.STATE_COLORS[s]);
        for (Map.Entry<String, String> r : device.rows.entrySet()) view.row(r.getKey(), r.getValue());
        view.end(host != null && host.small());
    }

    /** The screen is closing. */
    void release() {
        main.removeCallbacks(tick);
        a.getSharedPreferences("settings", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(prefs);
        if (host != null) host.dropDevice(panel);
        host = null;
    }

    /** The options row: its own page (show it, and where it sits); {@code back} returns to the options. */
    static Sheet.Row row(Activity a, Store store, Runnable back) {
        return StreamHealth.panelRow(a, "🖥", "Device status", "Show device status", store::deviceShown, store::setDeviceShown, store::devicePosition, store::setDevicePosition, back);
    }

    /** Which pane's corner is nearest the screen's {@code corner} (an index into {@link StreamHealth#CORNERS}); panes as {left, top, width, height}. */
    static int cornerPane(int[][] panes, int corner, int width, int height) {
        int x = corner % 2 == 0 ? 0 : width, y = corner < 2 ? 0 : height, best = -1;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < panes.length; i++) {
            int[] r = panes[i];
            long dx = (corner % 2 == 0 ? r[0] : r[0] + r[2]) - x, dy = (corner < 2 ? r[1] : r[1] + r[3]) - y, d = dx * dx + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }
}
