package app.rewind;

import android.app.Activity;
import android.os.Handler;

import java.util.List;
import java.util.concurrent.ExecutorService;

/** When a past stream ends: offers the channel's next stream and starts it after a few seconds. */
final class Next {
    private static final long AFTER_MS = 10_000;

    private Next() {
    }

    static void offer(Activity a, Video done, Store store, ExecutorService io, Handler main) {
        io.execute(() -> {
            Video next = null;
            try {
                List<Video> list = Provider.of(done.service).videos(Ui.channelOf(done));
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i).id.equals(done.id)) {
                        // Newest first: the next stream is the one before it in the list.
                        for (int j = i - 1; j >= 0; j--) if (!list.get(j).live) {
                            next = list.get(j);
                            break;
                        }
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
            final Video v = next;
            if (v == null) return;
            main.post(() -> {
                if (a.isFinishing() || Sheet.isOpen(a)) return;
                final boolean[] cancelled = {false};
                Runnable play = () -> {
                    if (cancelled[0] || a.isFinishing()) return;
                    cancelled[0] = true;
                    Sheet.close(a);
                    Store.Progress p = store.get(v);
                    a.finish();
                    Ui.startVideo(a, v, p != null && p.resumable() ? p.positionMs : 0);
                };
                Sheet.show(a, "Up next from " + v.channelName, rows -> {
                    rows.add(new Sheet.Row("▶  " + v.title, "Starts in 10 seconds · OK plays now", () -> {
                        cancelled[0] = false; // closing the panel cancels; choosing this plays
                        play.run();
                    }, false));
                    rows.add(new Sheet.Row("✕  Don't play it", null, () -> cancelled[0] = true, false));
                }).onClose(() -> cancelled[0] = true);
                main.postDelayed(play, AFTER_MS);
            });
        });
    }
}
