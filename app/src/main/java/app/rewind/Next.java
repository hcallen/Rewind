package app.rewind;

import android.app.Activity;
import android.os.Handler;

import java.util.List;
import java.util.concurrent.ExecutorService;

/** When a past stream ends: offers the channel's next stream and starts it after a few seconds. */
final class Next {
    private static final long AFTER_MS = 10_000;

    static boolean eligible(boolean finished, boolean active, boolean focused) {
        return !finished && active && focused;
    }

    private Next() {
    }

    static void offer(StreamView source, Video done, Store store, ExecutorService io, Handler main) {
        Activity a = source.a;
        io.execute(() -> {
            Video chanNext = null;
            try {
                List<Video> list = Provider.of(done.service).videos(Ui.channelOf(done));
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i).id.equals(done.id)) {
                        // Newest first: the next stream is the one before it in the list.
                        for (int j = i - 1; j >= 0; j--) if (!list.get(j).live) {
                            chanNext = list.get(j);
                            break;
                        }
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
            Video wlNext = null;
            for (Video w : store.watchLater()) {
                if (!w.key().equalsIgnoreCase(done.key()) && (chanNext == null || !w.key().equalsIgnoreCase(chanNext.key()))) {
                    wlNext = w;
                    break;
                }
            }
            final Video primary = chanNext != null ? chanNext : wlNext;
            final Video secondary = chanNext != null ? wlNext : null;
            final boolean primaryFromWl = chanNext == null;
            if (primary == null) return;
            main.post(() -> {
                if (!eligible(source.isFinishing(), source.leads(), a.hasWindowFocus()) || Sheet.isOpen(a)) return;
                final boolean[] cancelled = {false};
                java.util.function.Consumer<Video> open = v -> {
                    if (!eligible(source.isFinishing(), source.leads(), a.hasWindowFocus())) return;
                    cancelled[0] = true;
                    Sheet.close(a);
                    Store.Progress p = store.get(v);
                    Ui.startVideo(a, v, p != null && p.resumable() ? p.positionMs : 0);
                };
                Runnable autoPlay = () -> {
                    if (cancelled[0] || !eligible(source.isFinishing(), source.leads(), a.hasWindowFocus())) return;
                    open.accept(primary);
                };
                String heading = primaryFromWl ? "Up next in Watch later" : I18n.f("Up next from %s", primary.channelName);
                Sheet.show(a, heading, rows -> {
                    rows.add(new Sheet.Row("▶  " + primary.title,
                            (primaryFromWl ? primary.channelName + " · " : "") + I18n.t("Starts in 10 seconds · OK plays now"),
                            () -> open.accept(primary), false));
                    if (secondary != null) {
                        rows.add(new Sheet.Row(I18n.f("🕒  Watch later: %s", secondary.title), secondary.channelName,
                                () -> open.accept(secondary), false));
                    }
                    rows.add(new Sheet.Row("✕  Don't play it", null, () -> cancelled[0] = true, false));
                }).onClose(() -> cancelled[0] = true);
                main.postDelayed(autoPlay, AFTER_MS);
            });
        });
    }
}
