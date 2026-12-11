package app.rewind;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** While Rewind is on screen: a short pop-up when a channel you follow goes live. */
final class Alerts {
    private static final long EVERY_MIN = 3;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static ScheduledExecutorService timer;
    /** null until the first check, so channels already live don't pop up when Rewind opens. */
    private static volatile Set<String> wasLive;

    private Alerts() {
    }

    static boolean enabled() {
        return Provider.app.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("liveAlerts", false);
    }

    static void setEnabled(boolean on) {
        Provider.app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("liveAlerts", on).apply();
        wasLive = null; // start fresh: no pop-ups for channels that were already live
    }

    static synchronized void start() {
        if (timer != null) return;
        timer = Executors.newSingleThreadScheduledExecutor();
        timer.scheduleWithFixedDelay(Alerts::check, 20, EVERY_MIN * 60, TimeUnit.SECONDS);
    }

    static synchronized void stop() {
        if (timer != null) timer.shutdownNow();
        timer = null;
    }

    private static void check() {
        if (!enabled()) return;
        Store store = new Store(Provider.app);
        Map<Service, List<Store.Followed>> by = new EnumMap<>(Service.class);
        for (Store.Followed f : store.allFollowed()) {
            if (!Provider.usable(f.service)) continue;
            List<Store.Followed> l = by.get(f.service);
            if (l == null) by.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        Set<String> before = wasLive;
        Set<String> live = new HashSet<>();
        List<Channel> fresh = new ArrayList<>();
        for (Map.Entry<Service, List<Store.Followed>> e : by.entrySet()) {
            try {
                for (Channel c : Provider.of(e.getKey()).refresh(e.getValue())) {
                    if (c.live) {
                        live.add(c.key().toLowerCase(java.util.Locale.ROOT));
                        fresh.add(c);
                    }
                }
            } catch (Exception ignored) {
                // Keep previously known live keys for this service so a transient error doesn't cause false pop-ups later.
                if (before != null) {
                    String pfx = (e.getKey().name() + ":").toLowerCase(java.util.Locale.ROOT);
                    for (String k : before) if (k.startsWith(pfx)) live.add(k);
                }
            }
        }
        wasLive = live;
        if (before == null) return;
        for (Channel c : fresh) if (!before.contains(c.key().toLowerCase(java.util.Locale.ROOT))) main.post(() -> show(c));
    }

    private static void show(Channel c) {
        if (!App.visible()) return;
        Context ctx = Provider.app;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(0xF2121619, Ui.dp(ctx, 12)));
        int p = Ui.dp(ctx, 14);
        box.setPadding(p, p, p, p);
        LinearLayout top = new LinearLayout(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.serviceChip(ctx, c.service, 12));
        TextView name = Ui.text(ctx, "  🔴 " + c.name + " is live", 16, Ui.TEXT, true);
        top.addView(name);
        box.addView(top);
        if (!c.liveTitle.isEmpty()) {
            TextView t = Ui.text(ctx, c.liveTitle, 13, Ui.MUTED, false);
            t.setMaxLines(2);
            t.setPadding(0, Ui.dp(ctx, 4), 0, 0);
            box.addView(t);
        }
        Toast toast = new Toast(ctx);
        toast.setView(box);
        toast.setDuration(Toast.LENGTH_LONG);
        toast.setGravity(Gravity.TOP | Gravity.END, Ui.dp(ctx, 24), Ui.dp(ctx, 24));
        toast.show();
    }
}
