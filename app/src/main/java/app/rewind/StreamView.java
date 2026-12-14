package app.rewind;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.widget.FrameLayout;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One stream on the player screen, live or past, with everything that goes with it: its player,
 * bars, chat, options and saving. The player screen ({@link MultiView}) holds one to four of these;
 * a single stream is simply one of them filling the screen, so a stream works the same however many
 * are showing.
 */
abstract class StreamView {
    /** The player screen around the streams. */
    interface Host {
        /** How many streams are showing. */
        int count();

        /** The highlighted stream: the one with the sound, the keys and the chat. */
        boolean isActive(StreamView s);

        /** Closes this stream (the last one closes the player). */
        void closeStream(StreamView s);

        /** Back with nothing left to hide: with several streams, keeps this one; else leaves. */
        void back(StreamView s);

        /** Rows for the whole screen that go at the top of a stream's options. */
        void topRows(StreamView s, List<Sheet.Row> rows);

        /** Rows for the whole screen that go at the end of a stream's options. */
        void bottomRows(StreamView s, List<Sheet.Row> rows);

        /** Picks a stream to add beside this one. */
        void addStream(StreamView s);

        /** The picture height for this stream when nobody chose one for it. */
        int autoQuality(StreamView s);

        /** Something the badges show changed (title, quality). */
        void changed(StreamView s);

        /** Plays this live channel in this stream's place (its stream ended). */
        void switchTo(StreamView s, Channel c);
    }

    /**
     * Opens the right kind of stream view: the app's own player for BitChute, Kick, Odysee, Rumble and Vaughn live, the
     * site's player for Twitch and YouTube.
     */
    static StreamView create(Activity a, Host host, FrameLayout box, Store store, Channel c, Video v, long startMs, boolean atLive) {
        Service s = v != null ? v.service : c.service;
        StreamView view = s == Service.BITCHUTE || s == Service.KICK || s == Service.RUMBLE || s == Service.ODYSEE || (s == Service.VAUGHN && v == null)
                ? new NativeStream(a, host, box, store, c, v, startMs)
                : new WebStream(a, host, box, store, c, v, startMs, atLive);
        if (v == null) {
            ON_SCREEN.add(view);
            view.main.postDelayed(view.endCheck, 5000);
        }
        return view;
    }

    final Activity a;
    final Host host;
    /** The pane the stream draws into. */
    final FrameLayout box;
    final Store store;
    final Handler main = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newSingleThreadExecutor();
    boolean released;
    boolean muted;
    /** True once the stream's recording has taken over from this live stream (its live spot isn't saved then). */
    boolean handedOff;
    /** -1: automatic (Settings → Highest quality alone; shared with the others when several show); else a height, 0 = best. */
    int qualityOverride = -1;

    StreamView(Activity a, Host host, FrameLayout box, Store store) {
        this.a = a;
        this.host = host;
        this.box = box;
        this.store = store;
    }

    // ---------------- when a live stream ends ----------------

    /** How often a live stream on screen checks that it's still live; a "no" is checked again sooner. */
    private static final long END_CHECK_MS = 60_000, RECHECK_MS = 15_000;
    private int notLive;
    private boolean endSeen, checkedOnce;
    private final Runnable endCheck = this::checkLiveEnd;
    /** Streams that may be showing, for raid news. */
    private static final java.util.Set<StreamView> ON_SCREEN = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** A raid was just seen: a live stream on screen whose streamer raided moves on now. */
    static void raidSeen() {
        for (StreamView s : new java.util.ArrayList<>(ON_SCREEN)) {
            Channel c = s.channel();
            if (!s.released && c != null && s.video() == null && Raids.target(c) != null) s.liveEnded();
        }
    }

    /**
     * Asks the service whether the live channel is still live: two "no"s in a row and it has ended. (A player
     * can't always tell: a site's player may just show its own offline screen.) Only while Rewind is on screen.
     */
    private void checkLiveEnd() {
        if (released || endSeen) return;
        final Channel c = channel();
        String mode = store.liveEnd();
        if (c == null || !c.live || !a.hasWindowFocus() || LiveEnd.OFF.equals(mode)) {
            notLive = 0;
            main.postDelayed(endCheck, END_CHECK_MS);
            return;
        }
        if (LiveEnd.RAID.equals(mode) || LiveEnd.ASK.equals(mode)) Raids.watch(c);
        if (!checkedOnce) {
            checkedOnce = true;
            // The first look comes early only for Twitch (a small request), so its raid can be heard from the start.
            if (c.service != Service.TWITCH) {
                main.postDelayed(endCheck, checkEvery(c));
                return;
            }
        }
        io.execute(() -> {
            boolean live;
            try {
                Channel now = Provider.of(c.service).channel(c.id);
                live = now == null || now.live;
            } catch (Exception e) {
                live = true; // couldn't tell: ask again later
            }
            final boolean stillLive = live;
            main.post(() -> {
                if (released || endSeen || channel() != c) {
                    if (!released && !endSeen) main.postDelayed(endCheck, checkEvery(c));
                    return;
                }
                notLive = stillLive ? 0 : notLive + 1;
                if (notLive >= 2) liveEnded();
                else main.postDelayed(endCheck, notLive > 0 ? RECHECK_MS : checkEvery(c));
            });
        });
    }

    /** YouTube's check reads the channel's page, so it's done less often. */
    private static long checkEvery(Channel c) {
        return c.service == Service.YOUTUBE ? 3 * END_CHECK_MS : END_CHECK_MS;
    }

    /** The live stream on screen has ended (the player saw it, or the check did): what's next, once. */
    void liveEnded() {
        Channel c = channel();
        if (released || endSeen || c == null || video() != null) return;
        endSeen = true;
        main.removeCallbacks(endCheck);
        LiveEnd.offer(this, c);
    }

    // ---------------- what each kind of stream provides ----------------

    /** The live channel, or null for a past stream. */
    abstract Channel channel();

    /** The past stream (or recording), or null when live. */
    abstract Video video();

    /** Starts loading and playing. */
    abstract void begin();

    /** The screen came back: carry on. */
    abstract void resume();

    /** The screen went away: save and pause. */
    abstract void pause();

    /** Saves, stops and frees everything. */
    abstract void release();

    /** Keys for this stream; false lets the screen handle it. */
    abstract boolean key(KeyEvent e);

    abstract void setMuted(boolean m);

    /** Applies {@link #quality()} to the player. */
    abstract void refreshChatFilters();

    abstract void applyQuality();

    /** Opens this stream's options menu again (the one last shown: live or past), focused on a row. */
    abstract void reopenMenu(String rowStart);

    /** Shows its bar (title, position) for a moment. */
    abstract void showOverlay();

    /** Hides its bars (it is no longer highlighted). */
    abstract void hideOverlays();

    /** True while its own bar takes this arrow key (seeking, buttons, page pointer); otherwise arrows move between streams. */
    abstract boolean usesArrow(int keyCode);

    static boolean sideways(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
    }

    /** Chat, layout or highlight changed: places chat again (only the highlighted stream shows chat when several show). */
    abstract void relayout();

    /** It has a timeline to move through: a past stream, a recording, or a live stream that can be rewound. */
    boolean canSeek() {
        return video() != null;
    }

    /** Goes to where the stream is now, for a live stream that's behind; null when it's at live or not live. */
    Runnable liveJump() {
        return null;
    }

    /** Chat that is part of the stream's own page (Twitch past streams), so it can't sit in multi-view's chat column. */
    boolean chatInPage() {
        return false;
    }

    /** Tells the phone page what's on. */
    abstract void reportNow();

    /** True when it should be playing right now (not paused by you, not ended, not waiting on you). */
    abstract boolean expectPlaying();

    /** Reloads it where it was (it stopped moving). */
    abstract void recover();

    // ---------------- pausing live ----------------

    /** Paused by you while live; playing again carries on from there. */
    boolean livePaused;
    /** When it was paused (clock time), and where in the stream (ms from its start; -1 = not known). */
    long livePausedWall, livePausedAt = -1;
    /** How far behind its usual distance from live it plays, from earlier pauses. */
    long liveLagMs;
    /** The recording is being fetched, to carry on from the pause. */
    boolean carryingOn;

    /** Where the recording carries on: a moment before the pause, so nothing is missed. */
    long carryOnAt() {
        return Math.max(0, livePausedAt - 2000);
    }

    /** How far behind live the picture is because of pausing. */
    long behindFromPause() {
        return liveLagMs + (livePaused ? Math.max(0, System.currentTimeMillis() - livePausedWall) : 0);
    }

    /**
     * Paused for longer than the live player can go back: the stream's own recording carries on from there.
     * {@code known} is the recording found earlier, for when the stream has ended meanwhile; {@code none} runs
     * when there is no recording.
     */
    void carryOnFromPause(Channel c, Video known, Runnable none) {
        if (carryingOn) return;
        carryingOn = true;
        final long at = carryOnAt();
        android.widget.Toast.makeText(a, I18n.t("Carrying on from where you paused…"), android.widget.Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            Video rec = null;
            try {
                rec = Provider.of(c.service).liveRecording(c);
            } catch (Exception ignored) {
            }
            final Video v = rec != null ? rec : known;
            main.post(() -> {
                carryingOn = false;
                if (isFinishing() || !livePaused || !host.isActive(this)) return; // still paused: OK tries again
                if (v == null) {
                    none.run();
                    return;
                }
                handedOff = true;
                Ui.startVideo(a, v, at);
            });
        });
    }

    // ---------------- stall watchdog ----------------

    /** When the position last moved (uptime ms). */
    long progressAt = android.os.SystemClock.uptimeMillis();
    private long lastPos = Long.MIN_VALUE;
    /** When it was last reloaded for stalling, and how many times in a row without it moving since. */
    long recoveredAt;
    int recoveries;

    /** Called with the current position as it plays; a change counts as progress. */
    void noteProgress(long posMs) {
        if (posMs != lastPos) {
            lastPos = posMs;
            progressAt = android.os.SystemClock.uptimeMillis();
            recoveries = 0;
        }
    }

    /** Waiting is expected (loading, paused): the clock restarts. */
    void resetProgress() {
        progressAt = android.os.SystemClock.uptimeMillis();
    }

    /** Saving a live stream's spot and Up next belong to the highlighted stream. */
    boolean leads() {
        return host.count() <= 1 || host.isActive(this);
    }

    // ---------------- shared ----------------

    boolean isFinishing() {
        return released || a.isFinishing();
    }

    boolean isDestroyed() {
        return released || a.isDestroyed();
    }

    /** Closes this stream. */
    void finish() {
        host.closeStream(this);
    }

    /** In multi-view with other streams (some options then sit with the ones for all streams). */
    boolean several() {
        return host.count() > 1;
    }

    /** Chat shows for a single stream, or for the highlighted one of several. */
    boolean chatHere() {
        return host.count() <= 1 || host.isActive(this);
    }

    /** Whether this stream's chat has badges before names (see {@link Badges}). */
    boolean hasBadges() {
        return service() == Service.KICK || service() == Service.TWITCH || service() == Service.RUMBLE;
    }

    Service service() {
        Video v = video();
        return v != null ? v.service : channel().service;
    }

    String name() {
        Video v = video();
        if (v != null) return J.first(v.channelName, v.channelLogin);
        Channel c = channel();
        return c == null ? "" : c.name;
    }

    /** The channel, also for a past stream (for line-ups and badges). */
    Channel channelForLineup() {
        Video v = video();
        return v != null ? Ui.channelOf(v) : channel();
    }

    /** What the stream is, for telling streams apart in pickers. */
    String key() {
        Video v = video();
        return (v != null ? v.key() : channel().key()).toLowerCase(java.util.Locale.ROOT);
    }

    /** The picture height to play at; 0 = best available. */
    int quality() {
        if (audioOnly) return AUDIO_ONLY_HEIGHT;
        if (qualityOverride >= 0) return qualityOverride;
        if (host.count() <= 1) return Math.max(0, store.maxQuality());
        int chosen = store.multiQuality();
        return chosen >= 0 ? chosen : host.autoQuality(this);
    }

    private static final int[] QUALITIES = {-1, 0, 1080, 720, 480, 360};

    /** Audio only: a black screen, and the picture at its lowest so little data is used. */
    static final int AUDIO_ONLY_HEIGHT = 160;
    boolean audioOnly;

    void setAudioOnly(boolean on) {
        if (audioOnly == on) return;
        audioOnly = on;
        applyQuality();
    }

    /** False where the stream comes in one quality only, or the site's player can't be told which. */
    boolean qualityAdjustable() {
        return service() != Service.VAUGHN;
    }

    /** The Audio only row; it saves data only where the quality can be lowered. */
    Sheet.Row audioOnlyRow(Runnable on) {
        return new Sheet.Row("🎧  Audio only", qualityAdjustable() ? "Black screen and the lowest picture quality, to save data" : "Black screen, sound only", on, false);
    }

    Sheet.Row qualityRow() {
        String value = qualityOverride < 0 ? I18n.t("Auto") + " · " + MultiView.qualityName(quality()) : MultiView.qualityName(qualityOverride);
        return new Sheet.Row("🎚  Quality", value, () -> {
            int now = 0;
            for (int k = 0; k < QUALITIES.length; k++) if (QUALITIES[k] == qualityOverride) now = k;
            String[] names = new String[QUALITIES.length];
            for (int k = 0; k < names.length; k++) {
                int q = QUALITIES[k];
                names[k] = q < 0 ? I18n.t("Auto") + " · " + MultiView.qualityName(autoQuality()) : MultiView.qualityName(q);
            }
            Ui.choiceSheet(a, "Quality", names, now, i -> {
                qualityOverride = QUALITIES[i];
                applyQuality();
                host.changed(this);
            }, () -> reopenMenu("🎚"));
        }, false);
    }

    /** The quality "Auto" picks here. */
    private int autoQuality() {
        int keep = qualityOverride;
        qualityOverride = -1;
        int q = quality();
        qualityOverride = keep;
        return q;
    }

    /** The rows for the whole screen at the top of the options. */
    void topRows(List<Sheet.Row> rows) {
        host.topRows(this, rows);
    }

    void bottomRows(List<Sheet.Row> rows) {
        host.bottomRows(this, rows);
    }

    static final float[] SPEEDS = {1f, 1.25f, 1.5f, 1.75f, 2f};

    static String[] speedNames() {
        String[] out = new String[SPEEDS.length];
        for (int i = 0; i < out.length; i++) out[i] = SPEEDS[i] == 1f ? "Normal" : speedLabel(SPEEDS[i]);
        return out;
    }

    static int speedIndex(float s) {
        for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - s) < 0.01f) return i;
        return 0;
    }

    static float nextSpeed(float s) {
        float[] steps = {1f, 1.25f, 1.5f, 1.75f, 2f};
        for (int i = 0; i < steps.length; i++) if (Math.abs(steps[i] - s) < 0.01f) return steps[(i + 1) % steps.length];
        return 1f;
    }

    static String speedLabel(float s) {
        return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "×";
    }
}
