package app.rewind;

import android.app.Activity;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * What a past stream's seek bar shows besides the time, for both players: the hype map above the bar (how busy
 * chat was: Kick, YouTube) and, hanging under it, where people clipped (Kick, Twitch) or YouTube's Most replayed.
 * Each has a list in the options to jump from. Only pictures and lists: the bar's keys work the same without them.
 */
final class SeekMaps {
    interface Player {
        long pos();

        void jump(long ms);

        SeekBar bar();

        /** Back to the options menu, on the row starting with this. */
        Runnable back(String rowStart);
    }

    private final Activity a;
    private final Store store;
    private final Video video;
    private final ChatSource chatSrc;
    private final Player p;
    private boolean released;

    private Hype.Map hype;
    private boolean hypeNone;
    private final List<Runnable> hypeWaiting = new ArrayList<>();

    private List<Clips.Clip> clips;
    private Hype.Map clipGraph;
    private final List<Runnable> clipsWaiting = new ArrayList<>();

    private Hype.Map replays;
    private boolean replaysNone;
    private final List<Runnable> replaysWaiting = new ArrayList<>();

    SeekMaps(Activity a, Store store, Video video, ChatSource chatSrc, Player p) {
        this.a = a;
        this.store = store;
        this.video = video;
        this.chatSrc = chatSrc;
        this.p = p;
    }

    /** Opened from a link, a video's length is known only once its player says: until then nothing is worked out. */
    private boolean waitingForLength;

    /** Works out what's switched on (each once), drawing it as it arrives. */
    void start() {
        if (video.durationMs <= 0) {
            waitingForLength = true;
            return;
        }
        if (store.hypeMap()) withHype(this::apply);
        if (store.clipsShown()) withClips(this::apply);
        if (store.replaysShown()) withReplays(this::apply);
        apply();
    }

    private Runnable cancelHype, cancelReplays;

    void release() {
        released = true;
        if (cancelHype != null) cancelHype.run();
        if (cancelReplays != null) cancelReplays.run();
    }

    /** The player found out how long the video is: starts what was waiting for that. */
    void duration(long dur) {
        if (!waitingForLength || dur <= 0) return;
        waitingForLength = false;
        video.durationMs = dur;
        start();
    }

    void apply() {
        SeekBar b = p.bar();
        if (b == null) return;
        b.setHype(store.hypeMap() ? hype : null);
        b.setBelow(Clips.possible(video) ? (store.clipsShown() ? clipGraph : null) : store.replaysShown() ? replays : null);
    }

    // ---------------- loading (one at a time each, for the bar and the lists alike) ----------------

    private boolean hypePossible() {
        return !hypeNone && Hype.possible(video, chatSrc);
    }

    private void withHype(Runnable then) {
        if (hype != null || !hypePossible()) {
            if (hype == null) hypeNone = true;
            then.run();
            return;
        }
        hypeWaiting.add(then);
        if (hypeWaiting.size() > 1) return;
        cancelHype = Hype.load(a, video, chatSrc, m -> {
            if (released) return;
            hype = m;
            hypeNone = m == null;
            runAll(hypeWaiting);
        });
    }

    private void withClips(Runnable then) {
        if (clips != null || !Clips.possible(video)) {
            then.run();
            return;
        }
        clipsWaiting.add(then);
        if (clipsWaiting.size() > 1) return;
        Clips.load(video, list -> {
            if (released) return;
            clips = list;
            clipGraph = Clips.graph(list, video.durationMs);
            runAll(clipsWaiting);
        });
    }

    private void withReplays(Runnable then) {
        if (replays != null || replaysNone || !Hype.replaysPossible(video)) {
            if (replays == null) replaysNone = true;
            then.run();
            return;
        }
        replaysWaiting.add(then);
        if (replaysWaiting.size() > 1) return;
        cancelReplays = Hype.loadReplays(a, video, m -> {
            if (released) return;
            replays = m;
            replaysNone = m == null;
            runAll(replaysWaiting);
        });
    }

    private static void runAll(List<Runnable> waiting) {
        List<Runnable> run = new ArrayList<>(waiting);
        waiting.clear();
        for (Runnable r : run) r.run();
    }

    // ---------------- the options menu ----------------

    /** The rows for the options menu: each only when there can be something in it. */
    void rows(List<Sheet.Row> rows) {
        if (hype != null ? !hype.moments(video.durationMs).isEmpty() : hypePossible()) {
            rows.add(new Sheet.Row("🔥  Hype moments", hype != null
                    ? I18n.f("%d busy moments in chat", hype.moments(video.durationMs).size())
                    : I18n.t("Jump to chat's busiest moments"), this::hypeMoments, false));
        }
        if (Clips.possible(video) && (clips == null || !clips.isEmpty())) {
            rows.add(new Sheet.Row("🎬  Clips", clips != null ? I18n.f("%d clips from this stream", clips.size())
                    : I18n.t("Jump to the moments people clipped"), this::clipList, false));
        }
        if (Hype.replaysPossible(video) && (replays != null ? !replays.moments(video.durationMs).isEmpty() : !replaysNone)) {
            rows.add(new Sheet.Row("🔁  Most replayed", I18n.t("Jump to the parts people watch again most"), this::replayMoments, false));
        }
    }

    /** A list that's still being worked out: a waiting row, then the list itself once it's there. */
    private void waitFor(String title, String what, java.util.function.Consumer<Runnable> with, Runnable list, Runnable back) {
        Sheet waiting = Sheet.show(a, title, rows -> rows.add(new Sheet.Row("⏳  " + what, "This takes a few seconds the first time", () -> {
        }, true))).onBack(back);
        with.accept(() -> {
            apply();
            if (Sheet.current(a) == waiting) list.run();
        });
    }

    /** Chat's busiest moments, busiest first, under the Hype map switch. */
    private void hypeMoments() {
        Runnable back = p.back("🔥  Hype moments");
        if (hype == null && !hypeNone) {
            waitFor("Hype moments", "Finding chat's busiest moments…", this::withHype, this::hypeMoments, back);
            return;
        }
        List<long[]> ms = hype == null ? new ArrayList<>() : hype.moments(video.durationMs);
        if (ms.isEmpty()) {
            Sheet.close(a);
            Toast.makeText(a, I18n.t("Chat was too steady here to pick out hype moments"), Toast.LENGTH_LONG).show();
            return;
        }
        momentSheet("Hype moments", "🔥", ms, "Busiest", "%d%% as busy", () -> new Sheet.Row("🔥  Hype map", store.hypeMap() ? "Shown" : "Hidden", () -> {
            store.setHypeMap(!store.hypeMap());
            apply();
        }, true), back);
    }

    /** YouTube's most replayed parts, most first, under the Most replayed switch. */
    private void replayMoments() {
        Runnable back = p.back("🔁  Most replayed");
        if (replays == null && !replaysNone) {
            waitFor("Most replayed", "Finding the most replayed parts…", this::withReplays, this::replayMoments, back);
            return;
        }
        List<long[]> ms = replays == null ? new ArrayList<>() : replays.moments(video.durationMs);
        if (ms.isEmpty()) {
            Sheet.close(a);
            Toast.makeText(a, I18n.t("YouTube doesn't show most replayed parts for this video yet"), Toast.LENGTH_LONG).show();
            return;
        }
        momentSheet("Most replayed", "🔁", ms, "Most replayed", "%d%% as often", () -> new Sheet.Row("🔁  Show on the seek bar",
                store.replaysShown() ? "Shown" : "Hidden", () -> {
            store.setReplaysShown(!store.replaysShown());
            apply();
        }, true), back);
    }

    private void momentSheet(String title, String icon, List<long[]> ms, String first, String others,
                             java.util.function.Supplier<Sheet.Row> toggle, Runnable back) {
        Sheet.show(a, title, rows -> {
            rows.add(toggle.get());
            long now = p.pos();
            int k = 0;
            for (long[] m : ms) {
                long at = m[0];
                String how = k++ == 0 ? I18n.t(first) : I18n.f(others, m[1]);
                boolean here = now >= at && now < m[2];
                rows.add(new Sheet.Row((here ? "▶  " : icon + "  ") + Ui.clock(at), here ? I18n.t("You're here") + " · " + how : how,
                        () -> p.jump(at), false));
            }
        }).hint("OK  jump there  ·  ◀ or BACK  options").onBack(back);
    }

    /** The stream's clips, most watched first: where it is, its name, how long, views, who made it and when. */
    private void clipList() {
        Runnable back = p.back("🎬  Clips");
        if (clips == null) {
            waitFor("Clips", "Finding this stream's clips…", this::withClips, this::clipList, back);
            return;
        }
        if (clips.isEmpty()) {
            Sheet.close(a);
            Toast.makeText(a, I18n.t("Nobody clipped this stream"), Toast.LENGTH_LONG).show();
            return;
        }
        List<Clips.Clip> byViews = new ArrayList<>(clips);
        java.util.Collections.sort(byViews, (x, y) -> Long.compare(y.views, x.views));
        Sheet.show(a, "Clips", rows -> {
            rows.add(new Sheet.Row("🎬  Clips on the seek bar", store.clipsShown() ? "Shown" : "Hidden", () -> {
                store.setClipsShown(!store.clipsShown());
                if (store.clipsShown()) withClips(this::apply);
                else apply();
            }, true));
            long now = p.pos();
            for (Clips.Clip c : byViews) {
                boolean here = now >= c.atMs && now < c.atMs + Math.max(1000, c.lengthMs);
                String name = c.title.isEmpty() ? I18n.t("Untitled clip") : c.title;
                List<String> about = new ArrayList<>();
                if (here) about.add(I18n.t("You're here"));
                if (c.lengthMs > 0) about.add(I18n.f("%s long", Ui.clock(c.lengthMs)));
                about.add(I18n.f("%s views", Ui.count(c.views)));
                if (!c.by.isEmpty()) about.add(I18n.f("by %s", c.by));
                if (c.madeAt > 0) about.add(MainActivity.since(c.madeAt));
                rows.add(new Sheet.Row((here ? "▶  " : "🎬  ") + Ui.clock(c.atMs) + "  ·  " + name, String.join(" · ", about),
                        () -> p.jump(c.atMs), false));
            }
        }).hint("OK  jump there  ·  ◀ or BACK  options").onBack(back);
    }
}
