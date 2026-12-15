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

        /** This stream is being moved through from its options (Rewind & fast-forward): ◀ ▶ are its own. */
        boolean seeking(StreamView s);

        /** The picture height for this stream when nobody chose one for it. */
        int autoQuality(StreamView s);

        /** Several streams with their chats merged into one: that chat, which every stream's lines go to; else null. */
        ChatLines mergedChat();

        /** In the merged chat, the start of this stream's handle that tells it from the others ({@link ChatLines#shortHandles}). */
        String chatLetters(StreamView s);

        /** Something the badges show changed (title, quality). */
        void changed(StreamView s);

        /** Plays this live channel in this stream's place (its stream ended). */
        void switchTo(StreamView s, Channel c);

        /** Tells the phone page what's on: every stream, the highlighted one marked. */
        void reportNow();
    }

    /**
     * Opens the right kind of stream view: the app's own player for BitChute, Kick, Odysee, Rumble and Vaughn live, the
     * site's player for Twitch and YouTube.
     */
    static StreamView create(Activity a, Host host, FrameLayout box, Store store, Channel c, Video v, long startMs, boolean atLive) {
        Service s = v != null ? v.service : c.service;
        StreamView view = s == Service.BITCHUTE || s == Service.KICK || s == Service.RUMBLE || s == Service.ODYSEE || (s == Service.VAUGHN && v == null)
                ? new NativeStream(a, host, box, store, c, v, startMs, atLive)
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

    /**
     * The waits this stream put on its screen's pill: ended when it closes (its threads stop, so their own end never
     * comes; in multi-view the screen stays).
     */
    final void endWaits() {
        ProgressPill p = ProgressPill.of(a);
        p.end(ProgressPill.key("carryOn", this));
        p.end(Ui.fromStartWait(io));
    }

    /** Keys for this stream; false lets the screen handle it. */
    abstract boolean key(KeyEvent e);

    abstract void setMuted(boolean m);

    abstract void refreshChatFilters();

    abstract void applyQuality();

    /**
     * A past stream's own synchronized chat replay, if its service has one (Kick): the same set-up in every player.
     * {@code place} keeps and places the panel before it starts looking for chat; {@code relayout} runs once it knows.
     */
    final ChatPanel replayChat(Video video, java.util.function.Consumer<ChatPanel> place, Runnable relayout) {
        ChatSource src = Provider.of(video.service).chat(video);
        if (src == null || video.startedAt <= 0) return null;
        ChatPanel p = new ChatPanel(a, src, store);
        p.emotesFor(video.service, J.first(video.channelLogin, video.channelId));
        place.accept(p);
        p.lookForChat(video.startedAt, video.live ? System.currentTimeMillis() - video.startedAt : video.durationMs, relayout);
        return p;
    }

    /** Chat replay's width beside a past stream, dp. */
    static final int CHAT_W = 300;
    /** How long the live bar stays up after a key. */
    static final long LIVE_OVERLAY_MS = 6000;
    /** The keys under a past stream's seek bar. */
    static final String SEEK_HINT = "OK  pause  ·  ◀ ▶  seek  ·  Hold OK  options";
    /** With several streams ◀ ▶ move between them, as for live ones: Rewind & fast-forward is in the options. */
    static final String MULTI_SEEK_HINT = "OK  pause  ·  Hold OK  options";
    static final String SEEKING_HINT = "◀ ▶  move"; // the banner above says OK finishes

    /** The keys under this past stream's bar, as things are now. */
    String seekHint() {
        return seekHint(host.seeking(this), several());
    }

    static String seekHint(boolean seeking, boolean several) {
        return seeking ? SEEKING_HINT : several ? MULTI_SEEK_HINT : SEEK_HINT;
    }

    /**
     * With several streams, whether an arrow moves between them: yes unless the stream's own bar uses it (buttons,
     * going back in a live one), and ◀ ▶ never seek a past stream (as for live ones: Rewind & fast-forward in its options).
     */
    static boolean arrowMovesBetween(int keyCode, boolean streamTakes, boolean past) {
        return !streamTakes || (past && sideways(keyCode));
    }
    /** A jump still loading after this long shows "Jumping to …" (a quick one shows nothing). */
    static final long JUMP_PILL_AFTER_MS = 500;

    /** A jump that has waited this long shows "Jumping to …"; a quicker one shows nothing. */
    static boolean jumpPillDue(long waitedMs) {
        return waitedMs >= JUMP_PILL_AFTER_MS;
    }

    /**
     * The options menu's "Open on your phone" row: a QR code for the live channel ({@code posMs} null) or for the past
     * stream at that moment, shown the same way as every other QR code; Back returns to the menu, on this row.
     */
    final Sheet.Row phoneRow(Long posMs) {
        Video v = video();
        boolean past = posMs != null && v != null;
        return new Sheet.Row("📱  Open on your phone", past ? "A QR code for this stream at this moment" : "A QR code for this channel", () -> {
            Channel c = channel();
            if (past) Sheet.qr(a, "Open on your phone", v.title, SiteLinks.link(v, posMs), () -> reopenMenu("📱"));
            else Sheet.qr(a, "Open on your phone", c.name, SiteLinks.link(c), () -> reopenMenu("📱"));
        }, false);
    }

    /** The Chat menu, the same in every player. */
    final ChatMenu chatMenu = new ChatMenu(this);

    /** Its live chat panel, if it has one. */
    LiveChat liveChatView() {
        return null;
    }

    /** Its chat stats, if any. */
    ChatStats chatStatsView() {
        return null;
    }

    /** A chat replay shows (or can show) for this past stream. */
    boolean replayChatHere() {
        return false;
    }

    /** The chat replay is the app's own panel (not a page's), so all its filters work. */
    boolean ownReplayPanel() {
        return true;
    }

    /** Where the chat replay comes from, for chat stats. */
    ChatSource replayChatSource() {
        return null;
    }

    /** Chat replay shown or hidden. */
    void toggleReplayChat() {
        toggleChat(false);
    }

    /** Live chat's place or look changed. */
    void applyLiveChat() {
        LiveChat lc = liveChatView();
        if (lc != null) lc.relayout();
    }

    /** The chat replay's place or look changed. */
    void applyReplayChat() {
        relayout();
    }

    /** The chat text size changed. */
    void chatTextSizeChanged() {
    }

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

    /** This stream's panels (Stream health; the screen's Device status when its corner holds it). */
    abstract StreamHealth health();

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

    /** Tells the phone page what's on (every stream on the screen). */
    final void reportNow() {
        host.reportNow();
    }

    /** Where a past stream plays now (ms), for its link on the phone page. */
    abstract long playedMs();

    /** This stream for the phone page; null before it's known. */
    final NowOnTv.Now now() {
        Video v = video();
        if (v != null) return new NowOnTv.Now(J.first(v.title, v.channelName), v.channelName, v.service.label, v.live, SiteLinks.link(v, playedMs()));
        Channel c = channel();
        return c == null ? null : new NowOnTv.Now(J.first(c.liveTitle, c.name), c.name, c.service.label, c.live, SiteLinks.link(c));
    }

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
        ProgressPill.of(a).begin(ProgressPill.key("carryOn", this), I18n.t("Carrying on from where you paused…"));
        io.execute(() -> {
            Video rec = null;
            try {
                rec = Provider.of(c.service).liveRecording(c);
            } catch (Exception ignored) {
            }
            final Video v = rec != null ? rec : known;
            main.post(() -> {
                carryingOn = false;
                ProgressPill.of(a).end(ProgressPill.key("carryOn", this));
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

    /** Chat runs for a single stream, for the highlighted one of several, or for every one while their chats are merged. */
    /** Chat stats counts this stream's chat even while its lines don't show (the rule live chat follows: {@link LiveChat#runs}). */
    final boolean statsCount() {
        return LiveChat.runs(false, chatHere(), true, several(), store.chatStats(), store.chatStatsPanel());
    }

    boolean chatHere() {
        return host.count() <= 1 || host.isActive(this) || merging();
    }

    /** Several streams with their chats merged into one: this stream's lines go there, not to its own chat. */
    boolean merging() {
        return host.count() > 1 && host.mergedChat() != null;
    }

    /** With chats merged: this stream's own choice to show its chat there (null: as the setting says). */
    private Boolean ownChat;

    /** Its chat is wanted: with chats merged, this stream's own choice; else the setting for live chat or chat replay. */
    boolean chatWanted(boolean live) {
        return wantedChat(merging(), ownChat, live ? store.liveChat() : store.chatVisible());
    }

    static boolean wantedChat(boolean merging, Boolean own, boolean setting) {
        return merging && own != null ? own : setting;
    }

    /** Shows or hides its chat: with chats merged, only this stream's (in the merged chat); else the setting. */
    void toggleChat(boolean live) {
        boolean on = !chatWanted(live);
        if (merging()) ownChat = on;
        else if (live) store.setLiveChat(on);
        else store.setChatVisible(on);
        relayout();
        host.changed(this);
    }

    /** This stream's own chat panels (live chat, chat replay, a page's lines read into one); none may be null. */
    abstract java.util.List<ChatLines> chatPanels();

    /** Its chat panels send their lines to the merged chat (when merging and its chat is wanted), or keep them. */
    void routeChat() {
        if (released) { // closing (pausing on the way can lay it out again): it never joins the merged chat again
            leaveMergedChat();
            return;
        }
        boolean can = chatCanShow();
        if (couldChat != null && couldChat != can) host.changed(this); // chat came (or went): the column comes or goes
        couldChat = can;
        ChatLines to = merging() && can && chatWanted(video() == null) ? host.mergedChat() : null;
        CharSequence mark = to == null ? null : chatMark();
        for (ChatLines p : chatPanels()) p.mergeInto(to, mark);
    }

    /** Whether its chat could show when last routed (null: not yet). */
    private Boolean couldChat;

    /** It has a chat to show: a live stream on a service with live chat, or a past stream with its chat replay. */
    boolean chatCanShow() {
        Video v = video();
        if (v != null) return replayChatHere();
        Channel c = channel(); // a live stream (its live mark may come later) on a service with live chat
        return c != null && c.service.liveChat();
    }

    /** Shows again what the arrows do (one stream, or several), if its bar is up. */
    void rehint() {
    }

    /** Its mark in the merged chat, and what it was made from. */
    private CharSequence chatMark;
    private String chatMarkKey = "";

    /**
     * The mark before its lines in the merged chat: the streamer's profile picture, small and round, or without one (or
     * until it loads) a circle with the start of their handle ({@link Host#chatLetters}) in a colour of its own.
     */
    private CharSequence chatMark() {
        String pic = picture();
        String letters = host.chatLetters(this);
        int color = LiveChat.nameColor("", name());
        float textPx = store.chatSize() * a.getResources().getDisplayMetrics().scaledDensity;
        int size = Math.round(textPx * 1.3f), gap = Math.round(textPx * 0.35f);
        String key = pic + "|" + letters + "|" + color + "|" + size;
        if (key.equals(chatMarkKey)) return chatMark;
        chatMarkKey = key;
        Emotes.Pic got = Emotes.cached(pic.isEmpty() ? Badges.drawnText(letters, color) : pic); // letters: drawn at once
        chatMark = got == null || got.still == null ? ChatLines.mark(letters, color) : ChatLines.mark(Emotes.round(a, got.still, size), gap);
        return chatMark;
    }

    /** Pictures asked for (each loaded once). */
    private final java.util.Set<String> picturesAsked = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** The streamer's profile picture once it's in memory (its address), else "" (see {@link #loaded}). */
    String picture() {
        Video v = video();
        Channel c = channel();
        String pic = loaded(J.first(v != null ? v.avatar : "", c != null ? c.avatar : ""));
        if (!pic.equals(pictureShown)) { // known later (a stream opened from a link) or already in memory: the mark follows
            pictureShown = pic;
            main.post(() -> {
                if (!released) routeChat();
            });
        }
        return pic;
    }

    /** The picture {@link #picture} last gave. */
    private volatile String pictureShown = "";

    /**
     * A picture's address once it's in memory, else "": it starts loading (once, off the main thread), and the merged
     * chat's mark and the panels show it from then on.
     */
    private String loaded(String pic) {
        if (pic == null || !pic.startsWith("https://")) return "";
        Emotes.Pic got = Emotes.cached(pic);
        if (got != null && got.still != null) return pic;
        if (!picturesAsked.add(pic)) return "";
        try {
            io.execute(() -> {
                if (Emotes.fetch(pic) != null) main.post(() -> {
                    if (!released) routeChat();
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
        return "";
    }

    /** Its lines leave the merged chat (the stream is closing). */
    void leaveMergedChat() {
        for (ChatLines p : chatPanels()) p.mergeInto(null, null);
    }

    /** Whether this stream's chat has badges before names (see {@link Badges}). */
    boolean hasBadges() {
        return service() == Service.KICK || service() == Service.TWITCH || service() == Service.RUMBLE;
    }

    /** Chats that show who's talking with their profile picture. */
    boolean hasAvatars() {
        return avatarsIn(service());
    }

    static boolean avatarsIn(Service s) {
        return s == Service.YOUTUBE || s == Service.RUMBLE;
    }

    /** Whether any service that's shown has profile pictures in its chat (the setting shows only then). */
    static boolean avatarsShown() {
        for (Service s : Service.values()) if (avatarsIn(s) && Provider.shown(s)) return true;
        return false;
    }

    Service service() {
        Video v = video();
        return v != null ? v.service : channel().service;
    }

    /** Whose stream this is, for its panels: "Name · Service". */
    String whoLabel() {
        Video v = video();
        Channel c = channel();
        if (v == null && c == null) return "";
        if (host.count() <= 1) return ""; // one stream: whose it is is plain
        return StreamHealth.who(name(), picture(), service(), loaded(SiteLinks.favicon(service())));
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
        if (dropCapFor != host.count()) dropCap = 0; // lowered for dropping frames at another number of streams: fresh
        if (host.count() <= 1) return capped(Math.max(0, store.maxQuality()), dropCap);
        int chosen = store.multiQuality();
        return capped(chosen >= 0 ? chosen : host.autoQuality(this), dropCap);
    }

    // ---------------- Auto quality steps down when the picture keeps dropping frames ----------------

    /** The quality Auto was lowered to here for dropping frames (0: not lowered), and at how many streams on screen. */
    private int dropCap, dropCapFor;
    private final FrameDrops drops = new FrameDrops();

    /** {@code q} (0: best), kept to {@code cap} (0: none). */
    static int capped(int q, int cap) {
        return cap > 0 && (q <= 0 || q > cap) ? cap : q;
    }

    /** The next quality down from {@code height} (0 or less: from the best); 0 when there's none lower. */
    static int lower(int height) {
        for (int q : DROP_STEPS) if (height <= 0 || q < height) return q;
        return 0;
    }

    private static final int[] DROP_STEPS = {1080, 720, 480, 360};

    /** Quality is left to Rewind here (Auto, or Best available on its own): only then does it go down by itself. */
    private boolean autoQualityHere() {
        if (audioOnly || qualityOverride >= 0 || !qualityAdjustable()) return false;
        return host.count() <= 1 ? store.maxQuality() <= 0 : store.multiQuality() < 0;
    }

    /** Auto chosen again (here, or for all streams): it starts from the full Auto quality. */
    final void clearDropCap() {
        dropCap = 0;
        drops.reset();
    }

    /** Whether the player's dropped-frame count is worth reading now (every few seconds, with Auto quality). */
    final boolean dropsDue() {
        return autoQualityHere() && drops.due(android.os.SystemClock.uptimeMillis());
    }

    /**
     * The player's dropped-frame count so far (-1: unknown) and the picture's height now (0: unknown). Too many for a
     * while: one step lower, said in a notice.
     */
    final void noteDrops(long total, boolean playing, int height) {
        if (!autoQualityHere()) {
            drops.reset();
            return;
        }
        if (!drops.sample(total, playing, android.os.SystemClock.uptimeMillis())) return;
        int now = quality();
        if (now <= 0 && height <= 0) return; // the best, at a size it doesn't say: no step that would surely be lower
        int next = lower(now > 0 ? now : height);
        if (next <= 0) return; // already at the lowest
        dropCap = next;
        dropCapFor = host.count();
        applyQuality();
        host.changed(this);
        Ui.notice(a, I18n.f("%s was dropping frames: lowered to %s", name(), Options.qualityName(next)));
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
        String value = qualityOverride < 0 ? I18n.t("Auto") + " · " + Options.qualityName(quality()) : Options.qualityName(qualityOverride);
        return new Sheet.Row("🎚  Quality", value, () -> {
            int now = 0;
            for (int k = 0; k < QUALITIES.length; k++) if (QUALITIES[k] == qualityOverride) now = k;
            String[] names = new String[QUALITIES.length];
            for (int k = 0; k < names.length; k++) {
                int q = QUALITIES[k];
                names[k] = q < 0 ? I18n.t("Auto") + " · " + Options.qualityName(autoQuality()) : Options.qualityName(q);
            }
            Ui.choiceSheet(a, "Quality", names, now, i -> {
                qualityOverride = QUALITIES[i];
                if (qualityOverride < 0) clearDropCap();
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
    /**
     * The order of a stream's own rows in its options menu, most used first, the same on every player, live or past
     * (by each row's icon). The screen's rows (Add stream, Change stream, and multi-view's) stay where they are.
     */
    static final String[] MENU_ORDER = {
            "🔴", // Jump to live
            "💬", // Chat
            "🎚", // Quality
            "⏩", // Speed
            "🏃", // Catch up to live
            "⏮", // Watch from the start / Start from the beginning
            "📑", // Bookmarks
            "🎬", "🔥", "🔁", "⏳", // Clips, Hype moments, Most replayed (and while they load)
            "☆", "★", // Follow / Unfollow
            "🎞", // Past streams
            "👤", // The channel
            "🎧", // Audio only
            "🔤", // Closed captions
            "🌙", // Sleep timer
            "📱", // Open on your phone
            "📊", // Stream health
            "✓", // Mark as watched and close
    };

    /** Where a row goes in {@link #MENU_ORDER}; one it doesn't name goes after them, in the order it was added. */
    static int menuRank(String title) {
        for (int i = 0; i < MENU_ORDER.length; i++) if (title != null && title.startsWith(MENU_ORDER[i])) return i;
        return MENU_ORDER.length;
    }

    /** An options menu: the screen's rows first and last, this stream's own ({@code own}) between, most used first. */
    void menuRows(List<Sheet.Row> rows, java.util.function.Consumer<List<Sheet.Row>> own) {
        host.topRows(this, rows);
        List<Sheet.Row> mine = new java.util.ArrayList<>();
        own.accept(mine);
        mostUsedFirst(mine);
        rows.addAll(mine);
        host.bottomRows(this, rows);
    }

    /** A stream's own rows in {@link #MENU_ORDER}; the sort is stable, so rows of one kind keep their order. */
    static void mostUsedFirst(List<Sheet.Row> rows) {
        rows.sort(java.util.Comparator.comparingInt(r -> menuRank(r.title)));
    }

    /** The web players (Twitch's, YouTube's) draw their video 16:9 in their page. */
    static final float WEB_RATIO = 16f / 9;

    /** The video's box in a view {@code w} × {@code h} at its shape ({@code ratio}: width / height), as big as fits: {left, top, width, height}. */
    static int[] fit(int w, int h, float ratio) {
        int vw = w, vh = Math.round(w / ratio);
        if (vh > h) {
            vh = h;
            vw = Math.round(h * ratio);
        }
        return new int[]{(w - vw) / 2, (h - vh) / 2, vw, vh};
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
        for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - s) < 0.01f) return SPEEDS[(i + 1) % SPEEDS.length];
        return 1f;
    }

    static String speedLabel(float s) {
        return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "×";
    }
}
