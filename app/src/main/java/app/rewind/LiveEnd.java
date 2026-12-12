package app.rewind;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * When a live stream ends: where to go next, as Settings → Live streams says. A raid (when the streamer sent
 * their viewers to another channel and the service says where), or else another live channel you follow, chosen
 * after a 10-second countdown, or the choices with no countdown, or nothing at all.
 */
final class LiveEnd {
    static final String RAID = "raid", NEXT = "next", ASK = "ask", OFF = "off";
    static final String[] MODES = {RAID, NEXT, ASK, OFF};
    private static final long AFTER_MS = 10_000;
    /** How many of your live channels the choices list. */
    private static final int MAX_FOLLOWED = 4;

    private LiveEnd() {
    }

    static String label(String mode) {
        switch (mode) {
            case NEXT:
                return "Next live channel you follow";
            case ASK:
                return "Show the choices";
            case OFF:
                return "Do nothing";
            default:
                return "Follow the raid";
        }
    }

    /** The live stream `s` was showing (`ended`) is over. */
    static void offer(StreamView s, Channel ended) {
        final String mode = s.store.liveEnd();
        if (OFF.equals(mode) || !s.leads()) return;
        s.io.execute(() -> {
            Channel raid = null;
            if (RAID.equals(mode) || ASK.equals(mode)) {
                String to = Raids.target(ended);
                if (to != null) {
                    try {
                        Channel c = Provider.of(ended.service).channel(to);
                        if (c != null && c.live) raid = c;
                    } catch (Exception ignored) {
                    }
                }
            }
            List<Channel> mine = liveFollowed(s.store, ended, raid);
            final Channel r = raid;
            s.main.post(() -> show(s, ended, mode, r, mine));
        });
    }

    /** Channels you follow that are live now (not the one that ended, nor hidden ones), most watched first. */
    private static List<Channel> liveFollowed(Store store, Channel ended, Channel raid) {
        Map<Service, List<Store.Followed>> by = new EnumMap<>(Service.class);
        for (Store.Followed f : store.allFollowed()) {
            if (!Provider.usable(f.service)) continue;
            List<Store.Followed> l = by.get(f.service);
            if (l == null) by.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        String gone = ended.key().toLowerCase(Locale.ROOT), raided = raid == null ? "" : raid.key().toLowerCase(Locale.ROOT);
        List<Channel> out = new ArrayList<>();
        Workers.Batch batch = Workers.batch();
        try {
            List<java.util.concurrent.Future<List<Channel>>> requests = new ArrayList<>();
            for (Map.Entry<Service, List<Store.Followed>> e : by.entrySet()) {
                requests.add(batch.submit(() -> Provider.of(e.getKey()).refresh(e.getValue())));
            }
            for (java.util.concurrent.Future<List<Channel>> request : requests) {
                try {
                    for (Channel c : request.get()) {
                        String k = c.key().toLowerCase(Locale.ROOT);
                        if (c.live && !k.equals(gone) && !k.equals(raided)) out.add(c);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return new ArrayList<>();
                } catch (Exception ignored) {
                    // A failed service doesn't hide the others.
                }
            }
        } finally {
            batch.shutdownNow();
        }
        out = Store.dropHidden(out);
        java.util.Collections.sort(out, (x, y) -> Long.compare(y.viewers, x.viewers));
        return out.size() > MAX_FOLLOWED ? new ArrayList<>(out.subList(0, MAX_FOLLOWED)) : out;
    }

    private static void show(StreamView s, Channel ended, String mode, Channel raid, List<Channel> mine) {
        if (s.isFinishing() || !s.leads() || !mode.equals(s.store.liveEnd())) return;
        if (raid == null && mine.isEmpty()) return; // nowhere to go: the player already says the stream ended
        if (!s.a.hasWindowFocus() || Sheet.isOpen(s.a)) {
            // A different menu may be open while the provider requests finish.
            s.main.postDelayed(() -> show(s, ended, mode, raid, mine), 1000);
            return;
        }
        final Channel auto = RAID.equals(mode) ? (raid != null ? raid : mine.isEmpty() ? null : mine.get(0))
                : NEXT.equals(mode) ? (mine.isEmpty() ? null : mine.get(0)) : null;
        final boolean[] done = {false};
        java.util.function.Consumer<Channel> go = c -> {
            if (done[0] || s.isFinishing()) return;
            done[0] = true;
            Sheet.close(s.a);
            if (s.leads() && s.a.hasWindowFocus() && mode.equals(s.store.liveEnd())) s.host.switchTo(s, c);
        };
        Runnable start = () -> go.accept(auto);
        // keepOpen lets go close the sheet itself. Otherwise dismiss runs onClose before the row action.
        String countdown = I18n.t("Starts in 10 seconds · OK goes now");
        Sheet.show(s.a, I18n.f("%s's stream has ended", ended.name), rows -> {
            if (raid != null) {
                String why = I18n.f("%s sent their viewers here", ended.name);
                rows.add(new Sheet.Row("➜  " + I18n.f("Follow the raid to %s", raid.name),
                        raid == auto ? why + " · " + countdown : why, () -> go.accept(raid), true));
            }
            for (Channel c : mine) {
                String about = c.liveCategory.isEmpty() ? I18n.t(c.service.label) : c.liveCategory + " · " + I18n.t(c.service.label);
                if (c.viewers > 0) about += " · " + I18n.f("%s watching", Ui.count(c.viewers));
                rows.add(new Sheet.Row("▶  " + c.name, c == auto ? about + " · " + countdown : about, () -> go.accept(c), true));
            }
            rows.add(new Sheet.Row("✕  " + I18n.t("Stay here"), null, () -> done[0] = true, false));
        }).onClose(() -> {
            done[0] = true;
            s.main.removeCallbacks(start);
        });
        if (auto != null) s.main.postDelayed(start, AFTER_MS);
    }
}
