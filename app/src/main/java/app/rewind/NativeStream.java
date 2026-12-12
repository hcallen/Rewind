package app.rewind;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A Kick or Rumble stream, live or past, in the app's own player (ExoPlayer). A Rumble stream still in
 * progress plays from its recording window, so it can be watched from the start, saved, and followed
 * right up to live; a Kick recording still in progress plays as a snapshot of the stream so far.
 */
final class NativeStream extends StreamView {
    private static final long LIVE_OVERLAY_MS = 6000;
    private static final long OVERLAY_MS = 4000;
    /** While playing (pausing, seeking and leaving save at once): each save rewrites the positions file. */
    private static final long SAVE_EVERY_MS = 15_000;
    private static final long SEEK_APPLY_MS = 700;

    private ImageLoader images;

    private Channel channel; // live mode
    private Video video;     // video mode
    private long startMs;

    private ExoPlayer player;
    private FrameLayout outer;
    private FrameLayout root;
    private SurfaceView surface;
    private ProgressBar spinner;
    private TextView message;
    private LiveBar liveBar;
    /** Highest picture height for this stream; 0 = best available. */
    private int quality;
    private LiveScrub scrub;
    /** Watch time for Settings → Stats. */
    private final Stats.Ticker stats = new Stats.Ticker(new Stats.Source() {
        @Override
        public Stats.Item item() {
            return video != null ? Stats.Item.of(video) : channel != null ? Stats.Item.of(channel, "live") : null;
        }

        @Override
        public boolean playing() {
            return player != null && player.isPlaying() && host.isActive(NativeStream.this);
        }

        @Override
        public long dataWeight() {
            return 0; // counts its own downloads
        }

        @Override
        public long takeBytes() {
            return downloaded.getAndSet(0);
        }
    });
    /** Bytes the player downloaded since the stats ticker last asked. */
    private final java.util.concurrent.atomic.AtomicLong downloaded = new java.util.concurrent.atomic.AtomicLong();
    private SeekBar seekBar;
    private LiveChat liveChat;
    /** Kick past streams: synchronized chat replay. */
    private ChatPanel chat;
    private TextView statsView;
    private boolean showStats;
    private FrameLayout dimOverlay;
    /** Kick past streams: chat activity along the stream (null until worked out). */
    private Hype.Map hypeLoaded;
    /** This stream turned out to have nothing to draw / the map was just switched on from the menu. */
    private boolean hypeNone, hypeAsked;
    private ChatSource chatSrc;
    private static final String SEEK_HINT = "OK pause · ◀ ▶ seek · hold OK for options";

    /** How busy chat was along the stream: a graph over the bar. Only a picture: the keys work the same with or without it. */
    private void loadHype() {
        if (chatSrc == null || !store.hypeMap()) return;
        withHype(this::applyHype);
    }

    /** Waiting for the map to be worked out (one at a time, for the bar and the Hype moments list alike). */
    private final List<Runnable> hypeWaiting = new java.util.ArrayList<>();

    private void withHype(Runnable then) {
        if (hypeLoaded != null || hypeNone || !Hype.possible(video, chatSrc)) {
            if (hypeLoaded == null) hypeNone = true;
            then.run();
            return;
        }
        hypeWaiting.add(then);
        if (hypeWaiting.size() > 1) return; // already being worked out
        Hype.load(a, video, chatSrc, m -> {
            if (released) return;
            hypeLoaded = m;
            hypeNone = m == null;
            List<Runnable> run = new java.util.ArrayList<>(hypeWaiting);
            hypeWaiting.clear();
            for (Runnable r : run) r.run();
        });
    }

    /** Whether this stream can list hype moments: chat replay to read, and (once worked out) some moments. */
    private boolean hypeMomentsPossible() {
        if (hypeLoaded != null) return !hypeLoaded.moments(video.durationMs).isEmpty();
        return !hypeNone && Hype.possible(video, chatSrc);
    }

    /** Chat's busiest moments, busiest first: choosing one jumps there. The bar's keys aren't involved. */
    private void hypeMoments() {
        Runnable back = backTo(false, "🔥  Hype moments");
        if (hypeLoaded == null && !hypeNone) {
            Sheet waiting = Sheet.show(a, "Hype moments", rows ->
                    rows.add(new Sheet.Row("⏳  Finding chat's busiest moments…", "This takes a few seconds the first time", () -> { }, true))).onBack(back);
            withHype(() -> {
                applyHype();
                if (Sheet.current(a) == waiting) hypeMoments();
            });
            return;
        }
        List<long[]> ms = hypeLoaded == null ? new java.util.ArrayList<>() : hypeLoaded.moments(video.durationMs);
        if (ms.isEmpty()) {
            Sheet.close(a);
            Toast.makeText(a, I18n.t("Chat was too steady here to pick out hype moments"), Toast.LENGTH_LONG).show();
            return;
        }
        long now = streamPos();
        Sheet.show(a, "Hype moments", rows -> {
            int k = 0;
            for (long[] m : ms) {
                long at = m[0];
                String how = k++ == 0 ? I18n.t("Busiest") : I18n.f("%d%% as busy", m[1]);
                boolean here = now >= at && now < m[2];
                rows.add(new Sheet.Row((here ? "▶  " : "🔥  ") + Ui.clock(at), here ? I18n.t("You're here") + " · " + how : how, () -> {
                    seekStream(at);
                    player.play();
                    updateSeekBar();
                }, false));
            }
        }).hint("OK  jump there  ·  ◀ or BACK  options").onBack(back);
    }

    private void applyHype() {
        if (seekBar != null) seekBar.setHype(store.hypeMap() ? hypeLoaded : null);
    }
    private VideoSize lastSize;
    private float speed = 1f;
    private boolean catchUp;
    /** Kick: a recording that is still live plays as a snapshot of the stream so far, refreshed when it runs out. */
    private boolean snapshot;
    private long snapshotDur;
    private int retries;

    private boolean startApplied;
    private boolean started;
    private long pendingSeekMs = -1;
    private long lastSave;
    private boolean centerLongPressed;
    private Video liveRec;
    private long livePlayStartMs;
    private final Runnable retryLoad = () -> {
        if (!started || isFinishing() || isDestroyed()) return;
        if (video == null) loadLive();
        else {
            long at = startApplied ? streamPos() : startMs;
            startMs = at;
            startApplied = false;
            playVideo();
        }
    };

    private final Runnable hideOverlay = () -> {
        if (liveBar != null && !livePaused) liveBar.setVisibility(View.GONE);
        if (seekBar != null && player != null && player.getPlayWhenReady() && pendingSeekMs < 0) seekBar.setVisibility(View.GONE);
    };
    private final Runnable applySeek = () -> {
        if (pendingSeekMs < 0) return;
        seekStream(pendingSeekMs);
        pendingSeekMs = -1;
        updateSeekBar();
        scheduleHide();
    };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            main.postDelayed(this, 1000);
            if (player == null) return;
            if (player.isPlaying()) noteProgress(player.getCurrentPosition());
            else if (!expectPlaying()) resetProgress();
            if (showStats && statsView != null) updateStats();
            if (video == null) {
                if (liveRec != null && livePlayStartMs > 0 && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) saveLive();
                return;
            }
            if (startApplied && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) save();
            if (chat != null && startApplied && (chat.getVisibility() == View.VISIBLE || (store.chatVisible() && chatHere()))) chat.update(video.startedAt + streamPos());
            if (catchUp && video.live && reachedLive()) {
                catchUp = false;
                setSpeed(1f);
                Toast.makeText(a, I18n.t("Caught up with live"), Toast.LENGTH_SHORT).show();
            }
            if (seekBar.getVisibility() == View.VISIBLE) updateSeekBar();
        }
    };

    NativeStream(Activity a, Host host, FrameLayout box, Store store, Channel c, Video v, long startMs) {
        super(a, host, box, store);
        images = new ImageLoader();
        channel = v == null ? c : null;
        video = v;
        this.startMs = startMs;

        outer = new FrameLayout(a);
        outer.setBackgroundColor(0xFF000000);
        root = new FrameLayout(a);
        root.setBackgroundColor(0xFF000000);
        root.addOnLayoutChangeListener((vw, l, t, r, bot, ol, ot, or, ob) -> {
            if (lastSize != null && (r - l != or - ol || bot - t != ob - ot)) fitVideo(lastSize);
        });
        outer.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        surface = new SurfaceView(a);
        root.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        spinner = new ProgressBar(a);
        root.addView(spinner, new FrameLayout.LayoutParams(Ui.dp(a, 64), Ui.dp(a, 64), Gravity.CENTER));
        message = Ui.text(a, "", 18, Ui.TEXT, false);
        message.setGravity(Gravity.CENTER);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        if (video == null) {
            liveChat = new LiveChat(a, io, main);
            liveChat.onVisibilityChanged = this::syncLiveBarMargin;
            liveChat.attach(outer, root);
            liveBar = new LiveBar(a, images, store, this::watchFromStart, () -> host.addStream(this), this::showOverlay);
            scrub = new LiveScrub(a, root, store, io, main, () -> {
                handedOff = true;
                finish();
            });
            scrub.behind = this::behindFromPause;
            scrub.channelBar = liveBar;
            liveBar.show(channel);
            liveBar.setVisibility(View.GONE);
            root.addView(liveBar, bottom);
        } else {
            seekBar = new SeekBar(a, video, SEEK_HINT);
            seekBar.setBookmarks(store.bookmarks(video));
            seekBar.setVisibility(View.GONE);
            root.addView(seekBar, bottom);
            // Synchronized chat replay (Kick), with the channel's emotes.
            ChatSource src = Provider.of(video.service).chat(video);
            if (src != null && video.startedAt > 0) {
                chat = new ChatPanel(a, src, store);
                chat.emotesFor(video.service, J.first(video.channelLogin, video.channelId));
                outer.addView(chat, new FrameLayout.LayoutParams(Ui.dp(a, 300), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
                chat.lookForChat(video.startedAt, video.live ? System.currentTimeMillis() - video.startedAt : video.durationMs, this::relayout);
                chatSrc = src;
                loadHype();
            }
        }
        statsView = Ui.text(a, "", 12, 0xFFE6EDF3, false);
        statsView.setBackground(Ui.rounded(0xCC0D1117, Ui.dp(a, 8)));
        statsView.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
        statsView.setVisibility(View.GONE);
        statsView.setHorizontallyScrolling(true); // each line stays whole; new lines only where the text has one
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        slp.setMargins(Ui.dp(a, 20), Ui.dp(a, 20), 0, 0);
        root.addView(statsView, slp);

        dimOverlay = Ui.dimOverlay(a, video != null ? video.title : channel.name);
        outer.addView(dimOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(outer, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ExoPlayer.Builder pb = new ExoPlayer.Builder(a);
        // Data used: the player counts what it downloads as it arrives (the stats ticker collects it).
        androidx.media3.datasource.DefaultHttpDataSource.Factory http = new androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true);
        // Odysee's video servers answer only requests from its own pages.
        if ((video != null ? video.service : channel.service) == Service.ODYSEE)
            http.setDefaultRequestProperties(java.util.Collections.singletonMap("Referer", OdyseeProvider.REFERER));
        pb.setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                new androidx.media3.datasource.DefaultDataSource.Factory(a, http).setTransferListener(new androidx.media3.datasource.TransferListener() {
                    @Override
                    public void onTransferInitializing(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean net) {
                    }

                    @Override
                    public void onTransferStart(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean net) {
                    }

                    @Override
                    public void onBytesTransferred(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean net, int n) {
                        if (net) downloaded.addAndGet(n);
                    }

                    @Override
                    public void onTransferEnd(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean net) {
                    }
                })));
        // Smaller buffers when it joins other streams: several players share a TV with little memory.
        if (host.count() > 1) pb.setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(4000, 15000, 1500, 2500).build());
        player = pb.build();
        applyQuality();
        player.setVolume(muted ? 0f : 1f);
        player.setVideoSurfaceView(surface);
        player.setPlayWhenReady(true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) {
                    retries = 0;
                    player.setVolume(muted ? 0f : 1f);
                    message.setVisibility(View.GONE);
                    if (video == null && livePlayStartMs == 0) {
                        livePlayStartMs = SystemClock.uptimeMillis();
                    }
                    if (video != null && !startApplied) {
                        startApplied = true;
                        long d = player.getDuration();
                        // It was live when it was saved and has ended since: not past its end.
                        long at = NativeStream.this.startMs; // where it was, when this is another try after an error
                        if (startAfterLoad) seekStream(video.live || d == C.TIME_UNSET ? at : Math.min(at, Math.max(0, windowOffset() + d - 10_000)));
                        if (snapshot && d != C.TIME_UNSET && at > d - 10_000) player.seekTo(Math.max(0, d - 10_000));
                        if (!growing() && speed != 1f) setSpeed(speed);
                        showOverlay();
                    }
                }
                if (state == Player.STATE_ENDED) {
                    if (video == null) {
                        showMessage("The stream has ended.");
                        liveEnded();
                    }
                    else if (snapshot && video.live && refreshSnapshot()) save();
                    else if (snapshot && video.live) caughtUpOrEnded();
                    else finished();
                }
            }

            @Override
            public void onTimelineChanged(Timeline timeline, int reason) {
                // Rumble closes the playlist when a stream ends: from then on it's a past stream, with no live to jump to.
                if (video == null || !growing() || timeline.isEmpty()) return;
                Timeline.Window w = timeline.getWindow(player.getCurrentMediaItemIndex(), new Timeline.Window());
                if (w.isPlaceholder || w.isDynamic) return;
                video.live = false;
                if (catchUp) {
                    catchUp = false;
                    setSpeed(1f);
                }
                updateSeekBar();
            }

            @Override
            public void onIsPlayingChanged(boolean playing) {
                if (seekBar == null) return;
                if (!playing) {
                    seekBar.setVisibility(View.VISIBLE);
                    main.removeCallbacks(hideOverlay);
                    updateSeekBar();
                } else scheduleHide();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (livePaused) return; // playing again takes care of it
                // Odysee makes HLS only for some videos; the others are a plain MP4 at the same address.
                if (video != null && video.service == Service.ODYSEE && video.playUrl.endsWith("/master.m3u8")
                        && error.getCause() instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
                        && ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) error.getCause()).responseCode == 404) {
                    video.playUrl = video.playUrl.substring(0, video.playUrl.length() - "/master.m3u8".length()) + ".mp4";
                    main.removeCallbacks(retryLoad);
                    main.post(retryLoad);
                    return;
                }
                // Live playlists sometimes fall behind; reload a few times before giving up.
                if (retries++ < 3) {
                    main.removeCallbacks(retryLoad);
                    main.postDelayed(retryLoad, 1500);
                } else {
                    showMessage("Playback stopped: " + error.getErrorCodeName() + "\nPress OK to try again.");
                }
            }

            @Override
            public void onVideoSizeChanged(VideoSize size) {
                lastSize = size;
                fitVideo(size);
            }
        });
        if (video != null) snapshot = video.live && video.service == Service.KICK;
        relayout();
    }

    @Override
    Channel channel() {
        return channel;
    }

    @Override
    Video video() {
        return video;
    }

    @Override
    void begin() {
        started = true;
        stats.start();
        if (video == null) {
            store.recordWatched(channel);
            loadLive();
        } else {
            store.recordWatched(Ui.channelOf(video));
            playVideo();
        }
        main.postDelayed(tick, 1000);
    }

    @Override
    void setMuted(boolean m) {
        muted = m;
        if (player != null) player.setVolume(m ? 0f : 1f);
    }

    @Override
    void relayout() {
        if (liveChat != null && channel != null && started) liveChat.show(channel, store.liveChat() && chatHere());
        if (chat != null) {
            boolean on = store.chatVisible() && chatHere() && chat.available();
            chat.setVisibility(on ? View.VISIBLE : View.GONE);
            boolean clear = !ChatLayout.isSide(store.chatPosition()) || store.chatClear();
            chat.setClear(clear);
            ChatLayout.place(chat, surfaceHolder(), on, clear, store);
            FrameLayout.LayoutParams olp = (FrameLayout.LayoutParams) seekBar.getLayoutParams();
            int[] bm = ChatLayout.barMargins(box, store, on && clear); // beside the video, the bar moves with it
            olp.leftMargin = bm[0];
            olp.rightMargin = bm[1];
            seekBar.setLayoutParams(olp);
        }
        if (lastSize != null) root.post(() -> fitVideo(lastSize));
    }

    /** Chat over the video: the channel bar stays clear of it. (Beside the video, the bar moves with the video.) */
    private void syncLiveBarMargin() {
        if (liveBar == null) return;
        boolean over = !ChatLayout.isSide(store.chatPosition()) || store.chatClear();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) liveBar.getLayoutParams();
        int[] bm = ChatLayout.barMargins(box, store, liveChat != null && liveChat.visible() && over);
        lp.leftMargin = bm[0];
        lp.rightMargin = bm[1];
        liveBar.setLayoutParams(lp);
    }

    /** What chat beside the video pushes aside. */
    private View surfaceHolder() {
        return root;
    }

    @Override
    boolean expectPlaying() {
        if (!started || player == null || !player.getPlayWhenReady() || player.getPlaybackState() == Player.STATE_ENDED) return false;
        return video != null || (channel != null && channel.live);
    }

    @Override
    void recover() {
        retries = 0;
        main.removeCallbacks(retryLoad);
        retryLoad.run();
    }

    @Override
    Runnable liveJump() {
        if (video != null) return video.live ? this::jumpToLive : null;
        return channel != null && channel.live && behindFromPause() > 8000 ? this::playAtLive : null;
    }

    @Override
    boolean canSeek() {
        return video != null || (channel != null && channel.live && channel.service.liveRecordings() && channel.liveStartedAt > 0);
    }

    @Override
    boolean usesArrow(int keyCode) {
        if (video == null) return (liveBar != null && liveBar.getVisibility() == View.VISIBLE && liveBar.hasButtons())
                || (scrub != null && scrub.active() && sideways(keyCode));
        boolean barUp = pendingSeekMs >= 0 || seekBar.getVisibility() == View.VISIBLE;
        return barUp && sideways(keyCode);
    }

    @Override
    void hideOverlays() {
        main.removeCallbacks(hideOverlay);
        if (liveBar != null) liveBar.setVisibility(View.GONE);
        if (seekBar != null && pendingSeekMs < 0) seekBar.setVisibility(View.GONE);
    }

    // ---------------- live ----------------

    private void loadLive() {
        spinner.setVisibility(View.VISIBLE);
        message.setVisibility(View.GONE);
        livePaused = false;
        liveLagMs = 0;
        liveBar.setPaused(false);
        final Channel c0 = channel;
        io.execute(() -> {
            Channel c = null;
            Exception err = null;
            try {
                c = Provider.of(c0.service).channel(c0.id);
            } catch (Exception e) {
                err = e;
                // The service didn't answer, but the list it came from already gave the stream's address: play that.
                if (c0.live && !c0.playUrl.isEmpty()) c = c0;
            }
            final Channel ch = c;
            final Exception error = err;
            main.post(() -> {
                if (isFinishing()) return;
                if (ch == null) {
                    showMessage("Couldn't load the stream (" + (error == null ? "" : error.getMessage()) + ").\nPress OK to try again.");
                    return;
                }
                channel = ch;
                store.recordWatched(ch);
                reportNow();
                liveBar.show(ch);
                if (liveChat != null) liveChat.show(ch, store.liveChat() && chatHere());
                if (!ch.live || ch.playUrl.isEmpty()) {
                    showMessage(ch.name + " is offline.");
                    showOverlay();
                    if (c0.live && !ch.live) liveEnded(); // it was live a moment ago
                    return;
                }
                player.setMediaItem(mediaItem(ch.playUrl));
                player.prepare();
                if (started) player.play();
                if (retries == 0) showOverlay();
                fetchLiveRec(ch);
            });
        });
    }

    private void toggleLive() {
        if (livePaused) playLive();
        else pauseLive();
    }

    private void pauseLive() {
        if (livePaused || player == null || channel == null || !channel.live || livePlayStartMs == 0) {
            showOverlay();
            return;
        }
        long began = channel.liveStartedAt > 0 ? channel.liveStartedAt : liveRec != null ? liveRec.startedAt : 0;
        long behind = player.getCurrentLiveOffset();
        if (behind == C.TIME_UNSET || behind < 0) behind = 15_000 + liveLagMs;
        livePausedWall = System.currentTimeMillis();
        livePausedAt = began > 0 ? Math.max(0, livePausedWall - began - behind) : -1;
        livePaused = true;
        player.pause();
        saveLive();
        liveBar.setPaused(true);
        showOverlay();
    }

    /** Carries on from the pause: from what the player still has, else from the stream's recording, else at live. */
    private void playLive() {
        if (!livePaused || carryingOn || player == null) return;
        int st = player.getPlaybackState();
        // What comes after the buffered part must still be in the live playlist (it moves on while paused).
        boolean has = (st == Player.STATE_READY || st == Player.STATE_BUFFERING) && player.getBufferedPosition() > 6000;
        if (has) {
            liveLagMs = behindFromPause();
            endPause();
            player.play();
        } else if (livePausedAt >= 0 && channel.service.liveRecordings()) {
            carryOnFromPause(channel, liveRec, this::playAtLive);
        } else playAtLive();
    }

    private void endPause() {
        livePaused = false;
        liveBar.setPaused(false);
        showOverlay();
    }

    private void playAtLive() {
        boolean gone = player.getPlaybackState() == Player.STATE_IDLE;
        liveLagMs = 0;
        endPause();
        Toast.makeText(a, I18n.t("Back to live"), Toast.LENGTH_SHORT).show();
        if (gone) {
            loadLive();
            return;
        }
        player.seekToDefaultPosition();
        player.play();
    }

    /** Fetches the stream's recording metadata so quitting saves your spot to Continue watching. */
    private void fetchLiveRec(Channel ch) {
        if (ch == null) return;
        io.execute(() -> {
            try {
                Video rec = Provider.of(ch.service).liveRecording(ch);
                if (rec != null) main.post(() -> {
                    if (!isFinishing()) liveRec = rec;
                });
            } catch (Exception ignored) {
            }
        });
    }

    private static MediaItem mediaItem(String url) {
        MediaItem.Builder b = new MediaItem.Builder().setUri(Uri.parse(url));
        if (url.contains(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        return b.build();
    }

    /** Live: options panel (Menu or hold OK). */
    private void liveOptions() {
        menuLive = true;
        if (channel == null) return;
        centerLongPressed = false;
        main.removeCallbacks(hideOverlay);
        Sheet.show(a, channel.name, rows -> {
            topRows(rows);
            if (!several() && channel.live && behindFromPause() > 8000) rows.add(new Sheet.Row("🔴  Jump to live", "The stream is still live: go to where it is now", this::playAtLive, false));
            if (channel.live && channel.service.liveRecordings()) rows.add(new Sheet.Row("⏮  Watch from the start", "The stream so far, saved as you go", this::watchFromStart, false));
            if (channel.service.pastStreams()) rows.add(new Sheet.Row("🎞  Past streams", null, () -> ChannelActivity.open(a, channel), false));
            if (qualityAdjustable()) rows.add(qualityRow());
            if (channel.live && channel.service.liveChat()) rows.add(new Sheet.Row("💬  Chat", "Manage chat settings", () -> chatMenu(true), false));
            rows.add(audioOnlyRow(this::audioOnlyOn));
            rows.add(new Sheet.Row("📊  Stream info", showStats ? "Shown" : "Hidden", () -> {
                showStats = !showStats;
                statsView.setVisibility(showStats ? View.VISIBLE : View.GONE);
                if (showStats) updateStats();
            }, true));
            if (!several()) rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), () -> Ui.choiceSheet(a, "Sleep timer", SleepTimer.choices(), SleepTimer.choiceIndex(), SleepTimer::set, backTo(true, "🌙")), false));
            boolean fol = store.isFollowed(channel);
            rows.add(new Sheet.Row(fol ? "★  Unfollow" : "☆  Follow", null, () -> {
                if (store.isFollowed(channel)) store.unfollow(channel);
                else store.follow(channel);
                liveBar.show(channel);
            }, true));
            rows.add(new Sheet.Row("📱  Open on your phone", "A QR code for this channel", () -> QrActivity.open(a, channel.name, QrActivity.link(channel)), false));
            bottomRows(rows);
        });
    }

    /** Emote-only messages, bots and text size (the app's own chat panels). */
    // ---------------- chat sub-menu ----------------

    /** Every chat setting in one sub-menu; Back returns to the options menu, on its Chat row. */
    private void chatMenu(boolean live) {
        Sheet.show(a, live ? "Live chat" : "Chat replay", rows -> {
            if (live) liveChatRows(rows);
            else replayChatRows(rows);
        }).onBack(backTo(live, "💬  Chat"));
    }

    private Runnable backToChat(boolean live, String rowStart) {
        return () -> {
            chatMenu(live);
            Sheet s = Sheet.current(a);
            if (s != null) s.focusRow(rowStart);
        };
    }

    private void liveChatRows(List<Sheet.Row> rows) {
        if (channel.live) rows.add(new Sheet.Row("💬  Live chat", store.liveChat() ? "Shown" : "Hidden", () -> {
            store.setLiveChat(!store.liveChat());
            relayout();
        }, true));
        if (channel.live && store.liveChat()) {
            rows.add(new Sheet.Row("📍  Chat position", ChatLayout.label(ChatLayout.menuPlace(store)), () -> Ui.choiceSheet(a, "Chat position",
                ChatLayout.menuLabels(), ChatLayout.menuIndex(store), i -> {
                ChatLayout.menuSet(store, i);
                liveChat.relayout();
            }, backToChat(true, "📍")), false));
            rows.add(new Sheet.Row("↔  Chat width", ChatLayout.sizeLabel(store.chatArea()), () -> Ui.choiceSheet(a, "Chat width",
                ChatLayout.sizeLabels(), store.chatArea(), i -> {
                store.setChatArea(i);
                liveChat.relayout();
            }, backToChat(true, "↔")), false));
            chatLookRows(rows, true, () -> liveChat.relayout());
        }
        rows.add(new Sheet.Row("💬  Chat on your phone", "A QR code to open the channel and chat there",
                () -> Sheet.qr(a, "Chat on your phone", channel.name, QrActivity.link(channel), backToChat(true, "💬  Chat on your phone")), false));
    }

    private void replayChatRows(List<Sheet.Row> rows) {
        if (chat != null && chat.available()) {
            rows.add(new Sheet.Row("💬  Chat replay", store.chatVisible() ? "Shown" : "Hidden", () -> {
                store.setChatVisible(!store.chatVisible());
                relayout();
            }, true));
            if (store.chatVisible()) {
                rows.add(new Sheet.Row("📍  Chat position", ChatLayout.label(ChatLayout.menuPlace(store)), () -> Ui.choiceSheet(a, "Chat position",
                    ChatLayout.menuLabels(), ChatLayout.menuIndex(store), i -> {
                    ChatLayout.menuSet(store, i);
                    relayout();
                }, backToChat(false, "📍")), false));
                rows.add(new Sheet.Row("↔  Chat width", ChatLayout.sizeLabel(store.chatArea()), () -> Ui.choiceSheet(a, "Chat width",
                    ChatLayout.sizeLabels(), store.chatArea(), i -> {
                    store.setChatArea(i);
                    relayout();
                }, backToChat(false, "↔")), false));
                chatLookRows(rows, false, this::relayout);
            }
        }
        // Only when there is a map to show. Switched off it isn't worked out, so then whenever there could be one.
        if (hypeLoaded != null || (Hype.possible(video, chatSrc) && !hypeNone && (!store.hypeMap() || hypeAsked))) rows.add(new Sheet.Row("🔥  Hype map", store.hypeMap() ? "Shown" : "Hidden", () -> {
            store.setHypeMap(!store.hypeMap());
            hypeAsked = true;
            if (store.hypeMap()) loadHype();
            else applyHype();
        }, true));
    }

    private Sheet.Row textSizeRow(boolean live, Runnable apply) {
        return new Sheet.Row("🔠  Chat text size", SettingsActivity.chatSizeLabel(store.chatSize()), () -> {
            int[] steps = {11, 13, 16, 19};
            int now = 1;
            String[] names = new String[steps.length];
            for (int k = 0; k < steps.length; k++) {
                if (steps[k] == store.chatSize()) now = k;
                names[k] = SettingsActivity.chatSizeLabel(steps[k]);
            }
            Ui.choiceSheet(a, "Chat text size", names, now, i -> {
                store.setChatSize(steps[i]);
                if (chat != null) chat.applyTextSize();
                apply.run();
            }, backToChat(live, "🔠"));
        }, false);
    }

    /** The chat's look, under its position and width. */
    private void chatLookRows(List<Sheet.Row> rows, boolean live, Runnable apply) {
        rows.add(textSizeRow(live, apply));
        rows.add(new Sheet.Row("😀  Emote-only messages", store.hideEmoteOnly() ? "Hidden" : "Shown",
                () -> {
                    store.setHideEmoteOnly(!store.hideEmoteOnly());
                    if (chat != null) chat.applyEmoteOnly();
                    if (liveChat != null) liveChat.applyEmoteOnly();
                }, true));
        rows.add(new Sheet.Row("🤖  Bots & !commands", store.hideBots() ? "Hidden" : "Shown", () -> {
            store.setHideBots(!store.hideBots());
            if (chat != null) chat.applyEmoteOnly();
            if (liveChat != null) liveChat.applyEmoteOnly();
        }, true));
        if (hasBadges()) rows.add(new Sheet.Row("🏷  Chat badges", store.chatBadges() ? "Shown" : "Hidden", () -> {
            store.setChatBadges(!store.chatBadges());
            if (chat != null) chat.applyEmoteOnly();
            if (liveChat != null) liveChat.applyEmoteOnly();
        }, true));
    }

    private void updateStats() {
        if (player == null || statsView == null) return;
        androidx.media3.common.Format vf = player.getVideoFormat();
        androidx.media3.common.Format af = player.getAudioFormat();
        StringBuilder b = new StringBuilder();
        if (vf != null) {
            b.append(vf.width).append('×').append(vf.height);
            if (vf.frameRate > 0) b.append(" · ").append(Math.round(vf.frameRate)).append(" fps");
            if (vf.bitrate > 0) b.append(" · ").append(String.format(java.util.Locale.US, "%.1f Mbps", vf.bitrate / 1_000_000f));
            if (vf.codecs != null && !vf.codecs.isEmpty()) b.append('\n').append("Video: ").append(vf.codecs);
        }
        if (af != null && af.sampleRate > 0) {
            if (b.length() > 0) b.append('\n');
            b.append("Audio: ").append(af.sampleRate / 1000).append(" kHz");
            if (af.bitrate > 0) b.append(" · ").append(af.bitrate / 1000).append(" kbps");
        }
        long bufSec = Math.max(0, (player.getBufferedPosition() - player.getCurrentPosition()) / 1000);
        if (b.length() > 0) b.append('\n');
        b.append("Buffer: ").append(bufSec).append(" s");
        long offset = video == null ? player.getCurrentLiveOffset() : C.TIME_UNSET; // past streams: no live to be behind
        if (offset != C.TIME_UNSET && offset >= 0) b.append(" · Live delay: ").append(offset / 1000).append(" s");
        statsView.setText(b.toString());
    }

    private void watchFromStart() {
        // The recording takes over: stop saving this live position (it would overwrite where you are in
        // the recording, which is the same stream) and close, so Back returns to where you came from.
        Ui.watchFromStart(a, channel, store, io, main, () -> {
            handedOff = true;
            finish();
        });
    }

    // ---------------- video ----------------

    private void playVideo() {
        spinner.setVisibility(View.VISIBLE);
        message.setVisibility(View.GONE);
        if (video.service == Service.KICK) {
            // Kick's recording playlist comes from its video page (video.playUrl holds the channel's number, for chat replay).
            final Video v = video;
            io.execute(() -> {
                String u = null;
                try {
                    u = KickProvider.recordingUrl(v);
                } catch (Exception ignored) {
                }
                final String url = u;
                main.post(() -> {
                    if (isFinishing() || isDestroyed() || player == null || video != v) return;
                    if (url == null) showMessage("This video can't be played.");
                    else start(url);
                });
            });
            return;
        }
        if (video.service == Service.BITCHUTE && video.playUrl.isEmpty()) {
            // A BitChute video's file is looked up when it's played (one request, not one per video listed).
            final Video v = video;
            io.execute(() -> {
                String u = null;
                try {
                    u = BitChuteProvider.mediaUrl(v.id);
                } catch (Exception ignored) {
                }
                final String url = u;
                main.post(() -> {
                    if (isFinishing() || isDestroyed() || player == null || video != v) return;
                    if (url == null) showMessage("This video can't be played.");
                    else {
                        v.playUrl = url;
                        start(url);
                    }
                });
            });
            return;
        }
        if (video.playUrl.isEmpty()) {
            showMessage("This video can't be played.");
            return;
        }
        start(video.playUrl);
    }

    private void start(String url) {
        startAfterLoad = growing();
        if (startAfterLoad) player.setMediaItem(mediaItem(url));
        else player.setMediaItem(mediaItem(url), startMs);
        player.setPlaybackSpeed(speed);
        player.prepare();
        player.play();
    }

    /** The start is set once the playlist is in: only then is it known which part of the stream it holds. */
    private boolean startAfterLoad;

    /** A live stream whose playlist grows as it goes (Rumble); Kick's snapshot plays like a finished recording. */
    private boolean growing() {
        return video.live && !snapshot;
    }

    /** A past stream reached its end: save, then Up next (or the sleep timer) for the highlighted stream. */
    private void finished() {
        save();
        showOverlay();
        if (!leads()) return;
        if (SleepTimer.onVideoEnded(a)) return;
        if (store.autoNext()) Next.offer(a, video, store, io, main);
    }

    /** Kick: the snapshot ran out and nothing newer came. Still live: carry on with the live stream; else it has ended. */
    private void caughtUpOrEnded() {
        final Video v = video;
        io.execute(() -> {
            boolean live;
            try {
                Channel c = Provider.of(Service.KICK).channel(J.first(v.channelLogin, v.channelId));
                live = c != null && c.live;
            } catch (Exception e) {
                live = false;
            }
            final boolean stillLive = live;
            main.post(() -> {
                if (isFinishing() || video != v) return;
                if (stillLive) {
                    Toast.makeText(a, I18n.t("Caught up with live"), Toast.LENGTH_SHORT).show();
                    jumpToLive();
                } else {
                    video.live = false;
                    finished();
                }
            });
        });
    }

    /**
     * Kick: the snapshot ran out while the stream is still going. Fetches a fresh one and carries on from
     * here; false when nothing new came (the stream is over).
     */
    private boolean refreshSnapshot() {
        long d = player.getDuration();
        if (d == C.TIME_UNSET || d <= snapshotDur + 15_000) {
            snapshotDur = Math.max(snapshotDur, d == C.TIME_UNSET ? 0 : d);
            return false;
        }
        snapshotDur = d;
        startMs = Math.max(0, d - 2000);
        startApplied = false;
        playVideo();
        return true;
    }

    private void setSpeed(float s) {
        speed = s;
        if (player != null) player.setPlaybackSpeed(s);
    }

    /** For a stream in progress, or one that has just ended: where the player's window starts, measured from the start of the stream. */
    private long windowOffset() {
        if ((!growing() && !startAfterLoad) || player.getCurrentTimeline().isEmpty()) return 0;
        Timeline.Window w = player.getCurrentTimeline().getWindow(player.getCurrentMediaItemIndex(), new Timeline.Window());
        if (w.windowStartTimeMs != C.TIME_UNSET && video.startedAt > 0) return Math.max(0, w.windowStartTimeMs - video.startedAt);
        if (!growing()) return 0;
        long winDur = w.getDurationMs();
        return winDur == C.TIME_UNSET ? 0 : Math.max(0, liveEdgeMs() - winDur);
    }

    private long liveEdgeMs() {
        if (video.startedAt > 0) return Math.max(0, System.currentTimeMillis() - video.startedAt);
        long d = player.getDuration();
        return d == C.TIME_UNSET ? Math.max(0, video.durationMs) : Math.max(0, d);
    }

    /** Position in the stream (from its start). */
    private long streamPos() {
        return windowOffset() + Math.max(0, player.getCurrentPosition());
    }

    private long streamDur() {
        if (growing()) return Math.max(liveEdgeMs(), streamPos());
        long d = player.getDuration();
        return d == C.TIME_UNSET ? video.durationMs : windowOffset() + d;
    }

    private void seekStream(long ms) {
        long off = windowOffset();
        if (ms < off) {
            Toast.makeText(a, I18n.t("Rumble keeps the last " + Ui.clock(streamDur() - off) + " of a live stream; starting at the earliest point."), Toast.LENGTH_LONG).show();
        }
        player.seekTo(Math.max(0, ms - off));
    }

    /**
     * Catch-up is done once the player is as close to live as it normally plays (the stream's own target
     * distance, plus a little), or it runs out of stream ahead while near it.
     */
    private boolean reachedLive() {
        if (!growing() || !player.isCurrentMediaItemLive()) return false;
        long off = player.getCurrentLiveOffset();
        if (off == C.TIME_UNSET) return false;
        long target = 12_000;
        Timeline tl = player.getCurrentTimeline();
        if (!tl.isEmpty()) {
            Timeline.Window w = tl.getWindow(player.getCurrentMediaItemIndex(), new Timeline.Window());
            if (w.liveConfiguration != null && w.liveConfiguration.targetOffsetMs != C.TIME_UNSET) target = w.liveConfiguration.targetOffsetMs;
        }
        return off <= target + 3000 || (player.getPlaybackState() == Player.STATE_BUFFERING && off <= target + 15_000);
    }

    private boolean atLiveEdge() {
        return growing() && player.isCurrentMediaItemLive() && player.getCurrentLiveOffset() != C.TIME_UNSET
                && player.getCurrentLiveOffset() < 60_000;
    }

    private void save() {
        if (video == null) {
            saveLive();
            return;
        }
        if (!startApplied) return;
        long dur = streamDur();
        if (dur <= 0) return;
        lastSave = SystemClock.uptimeMillis();
        video.durationMs = dur;
        boolean done = player.getPlaybackState() == Player.STATE_ENDED && !video.live;
        if (snapshot && video.live && done) done = false;
        store.save(video, done ? dur : streamPos(), dur);
    }

    /** Saves where you left off in a live stream so Continue watching resumes from that spot. */

    private void saveLive() {
        if (handedOff || !leads()) return;
        if (video != null || liveRec == null || livePlayStartMs == 0) return;
        if (SystemClock.uptimeMillis() - livePlayStartMs < 5_000) return;
        long dur, pos;
        if (liveRec.startedAt > 0) {
            dur = Math.max(0, System.currentTimeMillis() - liveRec.startedAt);
            pos = livePaused && livePausedAt >= 0 ? livePausedAt : Math.max(0, dur - 15_000L - liveLagMs);
        } else {
            long p = player == null ? 0 : Math.max(0, player.getCurrentPosition());
            long d = player == null ? 0 : Math.max(0, player.getDuration());
            dur = Math.max(p, d);
            pos = p;
        }
        if (dur <= 0 || pos < Store.MIN_RESUME_MS) return;
        lastSave = SystemClock.uptimeMillis();
        liveRec.durationMs = dur;
        if (channel != null) {
            if (!channel.liveTitle.isEmpty()) liveRec.title = channel.liveTitle;
            if (!channel.liveThumb.isEmpty() && liveRec.thumb.isEmpty()) liveRec.thumb = channel.liveThumb;
        }
        store.save(liveRec, pos, dur);
    }

    private void updateSeekBar() {
        if (seekBar == null) return;
        long pos = streamPos(), dur = streamDur();
        boolean playing = player.isPlaying();
        String state = pendingSeekMs >= 0 ? (pendingSeekMs > pos ? "▶▶ " : "◀◀ ") + Ui.clock(Math.abs(pendingSeekMs - pos))
                : atLiveEdge() ? "LIVE" : video.live && playing ? "LIVE · " + Ui.clock(Math.max(0, liveEdgeMs() - pos)) + " behind"
                : player.getPlaybackState() == Player.STATE_ENDED ? "FINISHED" : !playing && startApplied ? "PAUSED" : "";
        seekBar.update(pos, pendingSeekMs, dur, state, video.live ? I18n.f("%s so far", Ui.clock(dur)) : Ui.clock(dur));
    }

    private void nudge(long delta) {
        if (!startApplied) return;
        long base = pendingSeekMs >= 0 ? pendingSeekMs : streamPos();
        long max = growing() ? liveEdgeMs() - 10_000 : streamDur() - 1000;
        pendingSeekMs = Math.max(windowOffset(), Math.min(max, base + delta));
        seekBar.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideOverlay);
        updateSeekBar();
        main.removeCallbacks(applySeek);
        main.postDelayed(applySeek, SEEK_APPLY_MS);
    }

    private void togglePlay() {
        if (player.getPlaybackState() == Player.STATE_ENDED) {
            seekStream(0);
            player.play();
            return;
        }
        if (player.getPlayWhenReady()) {
            player.pause();
            save();
        } else player.play();
    }

    /** From a sub-menu: the options menu again, on the Bookmarks row. */
    private void backToOptions() {
        backTo(false, "📑").run();
    }

    /** The options menu last opened was the live one. */
    private boolean menuLive;

    @Override
    void reopenMenu(String rowStart) {
        backTo(menuLive, rowStart).run();
    }

    /** From a sub-menu: the live or past options menu again, on the row it came from. */
    private Runnable backTo(boolean live, String rowStart) {
        return () -> {
            if (live) liveOptions();
            else showOptions();
            Sheet s = Sheet.current(a);
            if (s != null) s.focusRow(rowStart);
        };
    }

    private void showOptions() {
        menuLive = false;
        centerLongPressed = false; // the release of this press goes to the panel
        main.removeCallbacks(hideOverlay);
        Sheet.show(a, video.title.isEmpty() ? "Past stream" : video.title, rows -> {
            topRows(rows);
            if (!several() && video.live) rows.add(new Sheet.Row("🔴  Jump to live", "The stream is still live: go to where it is now", this::jumpToLive, false));
            rows.add(new Sheet.Row("⏮  Start from the beginning", null, () -> {
                seekStream(0);
                player.play();
            }, false));
            rows.add(new Sheet.Row("⏩  Speed", speed == 1f ? "Normal" : speedLabel(speed), () -> Ui.choiceSheet(a, "Speed", speedNames(), speedIndex(speed), i -> {
                catchUp = false;
                setSpeed(SPEEDS[i]);
            }, backTo(false, "⏩")), false));
            if (qualityAdjustable()) rows.add(qualityRow());
            if (growing() && !atLiveEdge()) rows.add(new Sheet.Row("🏃  Catch up to live", catchUp ? "On · " + speedLabel(store.catchUpSpeed()) + " until you reach live" : "Plays at " + speedLabel(store.catchUpSpeed()) + " until you reach live", () -> {
                catchUp = !catchUp;
                setSpeed(catchUp ? store.catchUpSpeed() : 1f);
            }, true));
            if (chat != null && chat.available()) rows.add(new Sheet.Row("💬  Chat", "Manage chat settings", () -> chatMenu(false), false));
            if (!several()) rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), () -> Ui.choiceSheet(a, "Sleep timer", SleepTimer.choices(), SleepTimer.choiceIndex(), SleepTimer::set, backTo(false, "🌙")), false));
            List<Long> bms = store.bookmarks(video);
            rows.add(new Sheet.Row(bms.isEmpty() ? "📑  Bookmarks" : "📑  Bookmarks (" + bms.size() + ")", "Manage bookmarks", () -> Ui.bookmarksSheet(a, video, store, this::streamPos, ms -> {
                seekStream(ms);
                updateSeekBar();
            }, () -> seekBar.setBookmarks(store.bookmarks(video)), this::backToOptions), false));
            if (hypeMomentsPossible()) rows.add(new Sheet.Row("🔥  Hype moments", hypeLoaded != null
                    ? I18n.f("%d busy moments in chat", hypeLoaded.moments(video.durationMs).size())
                    : I18n.t("Jump to chat's busiest moments"), this::hypeMoments, false));
            rows.add(audioOnlyRow(this::audioOnlyOn));
            rows.add(new Sheet.Row("📊  Stream info", showStats ? "Shown" : "Hidden", () -> {
                showStats = !showStats;
                statsView.setVisibility(showStats ? View.VISIBLE : View.GONE);
                if (showStats) updateStats();
            }, true));
            rows.add(new Sheet.Row("✓  Mark as watched and close", null, () -> {
                store.markWatched(video);
                startApplied = false; // keep the watched mark
                finish();
            }, false));
            rows.add(new Sheet.Row("👤  " + video.channelName, "Open the channel", () -> ChannelActivity.open(a, Ui.channelOf(video)), false));
            rows.add(new Sheet.Row("📱  Open on your phone", "A QR code for this stream at this moment", () -> QrActivity.open(a, video.title, QrActivity.link(video, streamPos())), false));
            bottomRows(rows);
        }).onClose(this::scheduleHide);
    }

    /** A stream that's still live: its live stream takes this one's place. */
    private void jumpToLive() {
        save();
        Channel c = Ui.channelOf(video);
        c.live = true;
        if (growing() && video.service != Service.KICK) {
            player.seekToDefaultPosition(); // Rumble: the recording reaches live itself
            player.play();
            return;
        }
        Ui.openLive(a, c);
    }

    @Override
    void applyQuality() {
        if (player == null) return;
        int q = quality();
        androidx.media3.common.TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon();
        if (q > 0) b.setMaxVideoSize(q * 16 / 9 + 8, q).setMaxVideoBitrate(MultiView.bitrateFor(q));
        else b.clearVideoSizeConstraints().setMaxVideoBitrate(Integer.MAX_VALUE);
        player.setTrackSelectionParameters(b.build());
    }

    // ---------------- overlay ----------------

    @Override
    void showOverlay() {
        if (liveBar != null) {
            if (channel == null) return;
            boolean wasHidden = liveBar.getVisibility() != View.VISIBLE;
            liveBar.setVisibility(View.VISIBLE);
            if (wasHidden) liveBar.focusFirst();
            main.removeCallbacks(hideOverlay);
            if (channel.live && !livePaused) main.postDelayed(hideOverlay, LIVE_OVERLAY_MS);
            return;
        }
        seekBar.setVisibility(View.VISIBLE);
        updateSeekBar();
        scheduleHide();
    }

    private void scheduleHide() {
        main.removeCallbacks(hideOverlay);
        main.postDelayed(hideOverlay, OVERLAY_MS);
    }

    private void showMessage(String s) {
        spinner.setVisibility(View.GONE);
        message.setText(s);
        message.setVisibility(View.VISIBLE);
    }

    private void fitVideo(VideoSize s) {
        if (s.width == 0 || s.height == 0) return;
        float ratio = s.width * s.pixelWidthHeightRatio / s.height;
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0 || h == 0) return;
        int vw = w, vh = Math.round(w / ratio);
        if (vh > h) {
            vh = h;
            vw = Math.round(h * ratio);
        }
        surface.setLayoutParams(new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER));
        placeStats((w - vw) / 2, (h - vh) / 2);
    }

    /**
     * Stream info sits on the picture's top-left corner, not out on the black bars around it. In multi-view it is
     * smaller and stays below the stream's name label.
     */
    private void placeStats(int videoLeft, int videoTop) {
        if (statsView == null) return;
        boolean small = several();
        int pad = Ui.dp(a, small ? 8 : 20);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) statsView.getLayoutParams();
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = videoLeft + pad;
        lp.topMargin = Math.max(videoTop + pad, small ? Ui.dp(a, 54) : 0);
        statsView.setLayoutParams(lp);
        statsView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, small ? 10 : 12);
        int p = Ui.dp(a, small ? 8 : 12), q = Ui.dp(a, small ? 5 : 8);
        statsView.setPadding(p, q, p, q);
    }

    // ---------------- keys ----------------

    private void audioOnlyOn() {
        dimOverlay.setVisibility(View.VISIBLE);
        setAudioOnly(true);
    }

    private boolean eatDimUp;

    @Override
    boolean key(KeyEvent e) {
        if (dimOverlay != null && dimOverlay.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                dimOverlay.setVisibility(View.GONE);
                setAudioOnly(false);
                eatDimUp = true;
            }
            return true;
        }
        if (eatDimUp) {
            if (e.getAction() == KeyEvent.ACTION_UP) eatDimUp = false;
            return true;
        }
        // ◀ on a live stream rewinds through it (while the channel bar is up, ◀ moves between its buttons).
        if (video == null && scrub != null && (scrub.active() || liveBar.getVisibility() != View.VISIBLE || !liveBar.hasButtons()) && scrub.key(e, channel)) return true;
        if (video != null) return videoKey(e);
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean visible = liveBar.getVisibility() == View.VISIBLE;
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (down) {
                if (e.getRepeatCount() > 0 && !centerLongPressed) {
                    centerLongPressed = true;
                    liveOptions();
                    return true;
                }
                if (!visible || !liveBar.hasButtons()) return true;
            } else {
                if (centerLongPressed) {
                    centerLongPressed = false;
                    return true;
                }
                if (message.getVisibility() == View.VISIBLE) {
                    retries = 0;
                    loadLive();
                    return true;
                }
                if (channel != null && channel.live) {
                    toggleLive();
                    return true;
                }
                if (!visible) {
                    showOverlay();
                    return true;
                }
            }
            if (visible) showOverlay();
            return false;
        }
        if (down) {
            if (k == KeyEvent.KEYCODE_BACK && visible && channel != null && channel.live) {
                main.removeCallbacks(hideOverlay);
                liveBar.setVisibility(View.GONE);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (e.getRepeatCount() == 0) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PLAY && !livePaused) return true;
                    if (k == KeyEvent.KEYCODE_MEDIA_PAUSE && livePaused) return true;
                    toggleLive();
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_MENU) {
                if (e.getRepeatCount() == 0) liveOptions();
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                if (e.getRepeatCount() == 0) MultiView.zap(a, channel, k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1, store, main);
                return true;
            }
            if (!visible && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                showOverlay();
                return true;
            }
            if (visible) showOverlay(); // keep it up while moving between buttons
        }
        return false;
    }

    private boolean videoKey(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down) {
                    if (e.getRepeatCount() > 0 && !centerLongPressed) {
                        centerLongPressed = true;
                        showOptions();
                    }
                } else {
                    if (!centerLongPressed) {
                        if (message.getVisibility() == View.VISIBLE) {
                            retries = 0;
                            playVideo();
                        } else togglePlay();
                    }
                    centerLongPressed = false;
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down && e.getRepeatCount() == 0) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PLAY && player.getPlayWhenReady()) return true;
                    if (k == KeyEvent.KEYCODE_MEDIA_PAUSE && !player.getPlayWhenReady()) return true;
                    togglePlay();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) {
                    int rc = e.getRepeatCount();
                    long baseStep = store.seekStepSec() * 1000L;
                    long step = rc < 6 ? baseStep : rc < 20 ? Math.max(30_000, baseStep * 2) : 120_000;
                    nudge(k == KeyEvent.KEYCODE_DPAD_LEFT ? -step : step);
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (down) nudge(k == KeyEvent.KEYCODE_MEDIA_REWIND ? -60_000 : 60_000);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) showOverlay();
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && e.getRepeatCount() == 0) showOptions();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down && e.getRepeatCount() == 0) {
                    if (pendingSeekMs >= 0) {
                        main.removeCallbacks(applySeek);
                        pendingSeekMs = -1;
                        updateSeekBar();
                        scheduleHide();
                    } else if (seekBar.getVisibility() == View.VISIBLE && player.getPlayWhenReady()) {
                        seekBar.setVisibility(View.GONE);
                    } else host.back(this);
                }
                return true;
        }
        return false;
    }


    private void jumpNow(long ms) {
        seekStream(ms);
        player.play();
        showOverlay();
    }

    @Override
    void reportNow() {
        if (!host.isActive(this)) return;
        if (video != null) {
            PhoneLink.setNow(a, J.first(video.title, video.channelName), video.channelName, video.service.label, video.live, QrActivity.link(video, streamPos()));
        } else if (channel != null) {
            PhoneLink.setNow(a, J.first(channel.liveTitle, channel.name), channel.name, channel.service.label, channel.live, QrActivity.link(channel));
        }
    }

    // ---------------- lifecycle ----------------

    @Override
    void resume() {
        started = true;
        stats.start();
        reportNow();
        if (liveChat != null) liveChat.pause(false);
        if (livePaused) {
            showOverlay(); // still paused, where you left it
            return;
        }
        if (player != null && video != null && playOnResume && android.os.SystemClock.uptimeMillis() - pausedAt < RESUME_WITHIN_MS) {
            playOnResume = false;
            player.play();
        }
        if (player != null && video == null && channel != null && channel.live) {
            liveLagMs = 0;
            player.seekToDefaultPosition();
            player.play();
        }
    }

    @Override
    void pause() {
        started = false;
        main.removeCallbacks(retryLoad);
        stats.stop();
        if (liveChat != null) liveChat.pause(true);
        if (player == null) return;
        if (pendingSeekMs >= 0) {
            main.removeCallbacks(applySeek);
            applySeek.run();
        }
        save();
        playOnResume = video != null && player.getPlayWhenReady();
        pausedAt = android.os.SystemClock.uptimeMillis();
        player.pause();
    }

    /** A past stream that was playing when the screen went away (a QR code, the phone page) carries on when it's back. */
    private boolean playOnResume;
    private long pausedAt;
    private static final long RESUME_WITHIN_MS = 30 * 60_000L;

    @Override
    void release() {
        if (released) return;
        if (started) pause();
        released = true;
        if (scrub != null) scrub.release();
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (images != null) images.shutdown();
        if (liveChat != null) liveChat.release();
        if (chat != null) chat.release();
        if (player != null) player.release();
        player = null;
        box.removeView(outer);
    }
}
