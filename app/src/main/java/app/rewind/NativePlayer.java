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
 * The app's own player (ExoPlayer) for streams it can play directly: Kick and Rumble live, and
 * Rumble's past streams. A Rumble stream still in progress is played from its recording window,
 * so it can be watched from the start, saved, and followed right up to live.
 */
public class NativePlayer extends Activity {
    private static final long LIVE_OVERLAY_MS = 6000;
    private static final long OVERLAY_MS = 4000;
    private static final long SAVE_EVERY_MS = 5000;
    private static final long SEEK_APPLY_MS = 700;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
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
    private ChatQr chatQr;
    /** Watch time for Settings → Stats. */
    private final Stats.Ticker stats = new Stats.Ticker(new Stats.Source() {
        @Override
        public Stats.Item item() {
            return video != null ? Stats.Item.of(video) : channel != null ? Stats.Item.of(channel, "live") : null;
        }

        @Override
        public boolean playing() {
            return player != null && player.isPlaying();
        }
    });
    private SeekBar seekBar;
    private LiveChat liveChat;
    private TextView statsView;
    private boolean showStats;
    private FrameLayout dimOverlay;
    private VideoSize lastSize;
    private float speed = 1f;
    private boolean catchUp;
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
        if (liveBar != null) liveBar.setVisibility(View.GONE);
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
            if (showStats && statsView != null) updateStats();
            if (video == null) {
                if (liveRec != null && livePlayStartMs > 0 && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) saveLive();
                return;
            }
            if (startApplied && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) save();
            if (catchUp && video.live && atLiveEdge()) {
                catchUp = false;
                setSpeed(1f);
                Toast.makeText(NativePlayer.this, I18n.t("Caught up with live"), Toast.LENGTH_SHORT).show();
            }
            if (seekBar.getVisibility() == View.VISIBLE) updateSeekBar();
        }
    };

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        Channel c = (Channel) intent.getSerializableExtra(WebPlayer.EXTRA_CHANNEL);
        if (c != null && video == null) {
            // Back from "From the start": rejoin live.
            channel = c;
            liveRec = null;
            livePlayStartMs = 0;
            retries = 0;
            player.stop();
            loadLive();
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new Store(this);
        images = new ImageLoader();
        channel = (Channel) getIntent().getSerializableExtra(WebPlayer.EXTRA_CHANNEL);
        video = (Video) getIntent().getSerializableExtra(WebPlayer.EXTRA_VIDEO);
        startMs = getIntent().getLongExtra(WebPlayer.EXTRA_START_MS, 0);
        if (channel == null && video == null) {
            finish();
            return;
        }

        outer = new FrameLayout(this);
        outer.setBackgroundColor(0xFF000000);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.addOnLayoutChangeListener((v, l, t, r, bot, ol, ot, or, ob) -> {
            if (lastSize != null && (r - l != or - ol || bot - t != ob - ot)) fitVideo(lastSize);
        });
        outer.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        spinner = new ProgressBar(this);
        root.addView(spinner, new FrameLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64), Gravity.CENTER));
        message = Ui.text(this, "", 18, Ui.TEXT, false);
        message.setGravity(Gravity.CENTER);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        if (video == null) {
            liveChat = new LiveChat(this, io, main);
            liveChat.attach(outer, root);
            liveBar = new LiveBar(this, images, store, this::watchFromStart, this::multiView, this::showOverlay);
            scrub = new LiveScrub(this, root, store, io, main, () -> {
                handedOff = true;
                finish();
            });
            chatQr = new ChatQr(this, root);
            chatQr.update(channel, store);
            liveBar.show(channel);
            liveBar.setVisibility(View.GONE);
            root.addView(liveBar, bottom);
        } else {
            seekBar = new SeekBar(this, video, "OK pause · ◀ ▶ seek · hold OK for options");
            seekBar.setBookmarks(store.bookmarks(video));
            seekBar.setVisibility(View.GONE);
            root.addView(seekBar, bottom);
        }
        statsView = Ui.text(this, "", 12, 0xFFE6EDF3, false);
        statsView.setBackground(Ui.rounded(0xCC0D1117, Ui.dp(this, 8)));
        statsView.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        statsView.setVisibility(View.GONE);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        slp.setMargins(Ui.dp(this, 20), Ui.dp(this, 20), 0, 0);
        root.addView(statsView, slp);

        dimOverlay = Ui.dimOverlay(this, video != null ? video.title : channel.name);
        outer.addView(dimOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(outer);

        player = new ExoPlayer.Builder(this).build();
        quality = store.maxQuality(); // Settings → Highest quality; the options pop-up changes it for this stream
        if (quality > 0) applyQuality();
        player.setVideoSurfaceView(surface);
        player.setPlayWhenReady(true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) {
                    retries = 0;
                    message.setVisibility(View.GONE);
                    if (video == null && livePlayStartMs == 0) {
                        livePlayStartMs = SystemClock.uptimeMillis();
                    }
                    if (video != null && !startApplied) {
                        startApplied = true;
                        if (video.live) seekStream(startMs);
                        if (!video.live && speed != 1f) setSpeed(speed);
                        showOverlay();
                    }
                }
                if (state == Player.STATE_ENDED) {
                    if (video == null) showMessage("The stream has ended.");
                    else {
                        save();
                        showOverlay();
                        if (!video.live) {
                            if (SleepTimer.onVideoEnded(NativePlayer.this)) return;
                            if (store.autoNext()) Next.offer(NativePlayer.this, video, store, io, main);
                        }
                    }
                }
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
        if (video == null) {
            store.recordWatched(channel);
            loadLive();
        } else {
            if (!video.live) speed = store.defaultSpeed();
            store.recordWatched(Ui.channelOf(video));
            playVideo();
        }
        main.postDelayed(tick, 1000);
    }

    // ---------------- live ----------------

    private void loadLive() {
        spinner.setVisibility(View.VISIBLE);
        message.setVisibility(View.GONE);
        final Channel c0 = channel;
        io.execute(() -> {
            Channel c = null;
            Exception err = null;
            try {
                c = Provider.of(c0.service).channel(c0.id);
            } catch (Exception e) {
                err = e;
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
                if (chatQr != null) chatQr.update(ch, store);
                if (liveChat != null) liveChat.show(ch, store.liveChat());
                if (!ch.live || ch.playUrl.isEmpty()) {
                    showMessage(ch.name + " is offline.");
                    showOverlay();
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

    /** Live: pick a second stream right over the full-screen stream, then enter multi-view. */
    private void multiView() {
        if (channel == null) return;
        main.removeCallbacks(hideOverlay);
        if (liveBar != null) liveBar.setVisibility(View.GONE);
        MultiView.pickToAdd(this, channel, store, io, main);
    }

    /** Live: options panel (Menu or hold OK). */
    private void liveOptions() {
        if (channel == null) return;
        centerLongPressed = false;
        main.removeCallbacks(hideOverlay);
        Sheet.show(this, channel.name, rows -> {
            rows.add(new Sheet.Row("➕  Add stream", "Watch up to 4 streams at once", this::multiView, false));
            rows.add(new Sheet.Row("⚡  Switch channel", "Zap to another live stream (or CH+ / CH-)", () -> MultiView.pickToSwitch(this, channel, store, main), false));
            if (channel.live) rows.add(new Sheet.Row("⏮  Watch from the start", "The stream so far, saved as you go", this::watchFromStart, false));
            rows.add(new Sheet.Row("🎞  Past streams", null, () -> ChannelActivity.open(this, channel), false));
            if (channel.live) rows.add(new Sheet.Row("💬  Live chat", store.liveChat() ? "Shown" : "Hidden", () -> {
                store.setLiveChat(!store.liveChat());
                liveChat.show(channel, store.liveChat());
            }, true));
            if (channel.live && store.liveChat()) {
                rows.add(new Sheet.Row("📍  Chat position", ChatLayout.label(store.chatPosition()), () -> {
                    store.setChatPosition(ChatLayout.next(store.chatPosition()));
                    liveChat.relayout();
                }, true));
                rows.add(new Sheet.Row("↔  Chat size", ChatLayout.sizeLabel(store.chatArea()), () -> {
                    store.setChatArea((store.chatArea() + 1) % 4);
                    liveChat.relayout();
                }, true));
            }
            rows.add(qualityRow());
            rows.add(new Sheet.Row("🌑  Dim screen (audio only)", "Keep listening with a black screen", () -> dimOverlay.setVisibility(View.VISIBLE), false));
            rows.add(new Sheet.Row("📊  Stream info", showStats ? "Shown" : "Hidden", () -> {
                showStats = !showStats;
                statsView.setVisibility(showStats ? View.VISIBLE : View.GONE);
                if (showStats) updateStats();
            }, true));
            rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), SleepTimer::next, true));
            rows.add(new Sheet.Row("💬  Chat on your phone", store.chatQr() ? "QR code shown · scan it to open the channel and chat" : "Show a QR code in the corner to open the channel and chat", () -> {
                store.setChatQr(!store.chatQr());
                chatQr.update(channel, store);
            }, true));
            rows.add(new Sheet.Row("📱  Open on your phone", "A QR code for this channel", () -> QrActivity.open(this, channel.name, QrActivity.link(channel)), false));
            boolean fol = store.isFollowed(channel);
            rows.add(new Sheet.Row(fol ? "★  Unfollow" : "☆  Follow", null, () -> {
                if (store.isFollowed(channel)) store.unfollow(channel);
                else store.follow(channel);
                liveBar.show(channel);
            }, true));
        });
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
        long offset = player.getCurrentLiveOffset();
        if (offset != C.TIME_UNSET && offset >= 0) b.append(" · Live delay: ").append(offset / 1000).append(" s");
        statsView.setText(b.toString());
    }

    private void watchFromStart() {
        // The recording takes over: stop saving this live position (it would overwrite where you are in
        // the recording, which is the same stream) and close, so Back returns to where you came from.
        Ui.watchFromStart(this, channel, store, io, main, () -> {
            handedOff = true;
            finish();
        });
    }

    // ---------------- video ----------------

    private void playVideo() {
        spinner.setVisibility(View.VISIBLE);
        message.setVisibility(View.GONE);
        if (video.playUrl.isEmpty()) {
            showMessage("This video can't be played.");
            return;
        }
        if (video.live) player.setMediaItem(mediaItem(video.playUrl));
        else player.setMediaItem(mediaItem(video.playUrl), startMs);
        player.setPlaybackSpeed(speed);
        player.prepare();
        player.play();
    }

    private void setSpeed(float s) {
        speed = s;
        if (player != null) player.setPlaybackSpeed(s);
    }

    /** For a stream in progress: where the player's window starts, measured from the start of the stream. */
    private long windowOffset() {
        if (!video.live || player.getCurrentTimeline().isEmpty()) return 0;
        Timeline.Window w = player.getCurrentTimeline().getWindow(player.getCurrentMediaItemIndex(), new Timeline.Window());
        if (w.windowStartTimeMs != C.TIME_UNSET && video.startedAt > 0) return Math.max(0, w.windowStartTimeMs - video.startedAt);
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
        if (video.live) return Math.max(liveEdgeMs(), streamPos());
        long d = player.getDuration();
        return d == C.TIME_UNSET ? video.durationMs : d;
    }

    private void seekStream(long ms) {
        if (!video.live) {
            player.seekTo(Math.max(0, ms));
            return;
        }
        long off = windowOffset();
        if (ms < off) {
            Toast.makeText(this, I18n.t("Rumble keeps the last " + Ui.clock(liveEdgeMs() - off) + " of a live stream; starting at the earliest point."), Toast.LENGTH_LONG).show();
        }
        player.seekTo(Math.max(0, ms - off));
    }

    private boolean atLiveEdge() {
        return video.live && player.isCurrentMediaItemLive() && player.getCurrentLiveOffset() != C.TIME_UNSET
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
        store.save(video, done ? dur : streamPos(), dur);
    }

    /** Saves where you left off in a live stream so Continue watching resumes from that spot. */
    /** True once "Watch from the start" has opened the recording in its own player. */
    private boolean handedOff;

    private void saveLive() {
        if (handedOff) return;
        if (video != null || liveRec == null || livePlayStartMs == 0) return;
        if (SystemClock.uptimeMillis() - livePlayStartMs < 5_000) return;
        long dur, pos;
        if (liveRec.startedAt > 0) {
            dur = Math.max(0, System.currentTimeMillis() - liveRec.startedAt);
            pos = Math.max(0, dur - 15_000L);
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
                : atLiveEdge() ? "LIVE" : video.live && playing ? "LIVE · " + Ui.clock(liveEdgeMs() - pos) + " behind"
                : player.getPlaybackState() == Player.STATE_ENDED ? "FINISHED" : !playing && startApplied ? "PAUSED" : "";
        seekBar.update(pos, pendingSeekMs, dur, state, video.live ? I18n.f("%s so far", Ui.clock(liveEdgeMs())) : Ui.clock(dur));
    }

    private void nudge(long delta) {
        if (!startApplied) return;
        long base = pendingSeekMs >= 0 ? pendingSeekMs : streamPos();
        long max = video.live ? liveEdgeMs() - 10_000 : streamDur() - 1000;
        pendingSeekMs = Math.max(video.live ? windowOffset() : 0, Math.min(max, base + delta));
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

    private void showOptions() {
        centerLongPressed = false; // the release of this press goes to the panel
        main.removeCallbacks(hideOverlay);
        Sheet.show(this, video.title.isEmpty() ? "Video" : video.title, rows -> {
            rows.add(new Sheet.Row(player.getPlayWhenReady() ? "⏸  Pause" : "▶  Play", null, this::togglePlay, false));
            if (video.live) rows.add(new Sheet.Row("🔴  Jump to live", null, () -> {
                player.seekToDefaultPosition();
                player.play();
            }, false));
            if (video.live) rows.add(new Sheet.Row("➕  Add stream", "Watch up to 4 live streams at once", () -> {
                Channel c = Ui.channelOf(video);
                c.live = true;
                c.playUrl = video.playUrl;
                MultiView.pickToAdd(this, c, store, io, main);
            }, false));
            rows.add(new Sheet.Row("⏮  Start from the beginning", null, () -> {
                seekStream(0);
                player.play();
            }, false));
            rows.add(new Sheet.Row("⏭  Jump ahead / to time", "Skip intros or jump halfway", () -> jumpSheet(), false));
            rows.add(new Sheet.Row("⏩  Speed", speed == 1f ? "Normal" : WebPlayer.speedLabel(speed), () -> {
                catchUp = false;
                setSpeed(WebPlayer.nextSpeed(speed));
            }, true));
            if (video.live && !atLiveEdge()) rows.add(new Sheet.Row("🏃  Catch up to live", catchUp ? "On · " + WebPlayer.speedLabel(store.catchUpSpeed()) + " until you reach live" : "Plays at " + WebPlayer.speedLabel(store.catchUpSpeed()) + " until you reach live", () -> {
                catchUp = !catchUp;
                setSpeed(catchUp ? store.catchUpSpeed() : 1f);
            }, true));
            rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), SleepTimer::next, true));
            rows.add(new Sheet.Row("📱  Open on your phone", "A QR code for this stream at this moment", () -> QrActivity.open(this, video.title, QrActivity.link(video, streamPos())), false));
            long at = streamPos();
            rows.add(new Sheet.Row("🔖  Bookmark this spot", "Save " + Ui.clock(at), () -> {
                store.addBookmark(video, at);
                seekBar.setBookmarks(store.bookmarks(video));
                Toast.makeText(this, I18n.t("Bookmarked at " + Ui.clock(at)), Toast.LENGTH_SHORT).show();
            }, false));
            List<Long> bms = store.bookmarks(video);
            if (!bms.isEmpty()) rows.add(new Sheet.Row("📑  Bookmarks (" + bms.size() + ")", "Jump to a saved spot", () -> Ui.bookmarksSheet(this, video, store, ms -> {
                seekStream(ms);
                updateSeekBar();
            }, () -> seekBar.setBookmarks(store.bookmarks(video))), false));
            rows.add(qualityRow());
            rows.add(new Sheet.Row("🌑  Dim screen (audio only)", "Keep listening with a black screen", () -> dimOverlay.setVisibility(View.VISIBLE), false));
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
            rows.add(new Sheet.Row("👤  " + video.channelName, "Open the channel", () -> ChannelActivity.open(this, Ui.channelOf(video)), false));
        }).onClose(this::scheduleHide);
    }

    private void applyQuality() {
        androidx.media3.common.TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon();
        if (quality > 0) b.setMaxVideoSize(quality * 16 / 9 + 8, quality).setMaxVideoBitrate(MultiView.bitrateFor(quality));
        else b.clearVideoSizeConstraints().setMaxVideoBitrate(Integer.MAX_VALUE);
        player.setTrackSelectionParameters(b.build());
    }

    private Sheet.Row qualityRow() {
        return new Sheet.Row("🎚  Quality", MultiView.qualityName(quality), () -> {
            quality = MultiView.nextQuality(quality);
            applyQuality();
        }, true);
    }

    // ---------------- overlay ----------------

    private void showOverlay() {
        if (liveBar != null) {
            if (channel == null) return;
            boolean wasHidden = liveBar.getVisibility() != View.VISIBLE;
            liveBar.setVisibility(View.VISIBLE);
            if (wasHidden) liveBar.focusFirst();
            main.removeCallbacks(hideOverlay);
            if (channel.live) main.postDelayed(hideOverlay, LIVE_OVERLAY_MS);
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
    }

    // ---------------- keys ----------------

    private boolean eatDimUp;

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (dimOverlay != null && dimOverlay.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                dimOverlay.setVisibility(View.GONE);
                eatDimUp = true;
            }
            return true;
        }
        if (eatDimUp) {
            if (e.getAction() == KeyEvent.ACTION_UP) eatDimUp = false;
            return true;
        }
        if (Sheet.key(this, e)) return true;
        // ◀ on a live stream rewinds through it (while the channel bar is up, ◀ moves between its buttons).
        if (video == null && scrub != null && (scrub.active() || liveBar.getVisibility() != View.VISIBLE || !liveBar.hasButtons()) && scrub.key(e, channel)) return true;
        if (video != null) return videoKey(e) || super.dispatchKeyEvent(e);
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
                if (visible && !liveBar.hasButtons()) {
                    liveOptions();
                    return true;
                }
                if (!visible) {
                    showOverlay();
                    return true;
                }
            }
            if (visible) showOverlay();
            return super.dispatchKeyEvent(e);
        }
        if (down) {
            if (k == KeyEvent.KEYCODE_BACK && visible && channel != null && channel.live) {
                main.removeCallbacks(hideOverlay);
                liveBar.setVisibility(View.GONE);
                return true;
            }
            if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (e.getRepeatCount() == 0) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                        player.pause();
                    } else if (k == KeyEvent.KEYCODE_MEDIA_PLAY) {
                        if (!player.getPlayWhenReady()) {
                            player.seekToDefaultPosition();
                            player.play();
                        }
                    } else if (player.getPlayWhenReady()) {
                        player.pause();
                    } else {
                        // Rejoin the live edge after a pause.
                        player.seekToDefaultPosition();
                        player.play();
                    }
                }
                return true;
            }
            if (k == KeyEvent.KEYCODE_MENU) {
                if (e.getRepeatCount() == 0) liveOptions();
                return true;
            }
            if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                if (e.getRepeatCount() == 0) MultiView.zap(this, channel, k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1, store, main);
                return true;
            }
            if (!visible && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN
                    || k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                showOverlay();
                return true;
            }
            if (visible) showOverlay(); // keep it up while moving between buttons
        }
        return super.dispatchKeyEvent(e);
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
                    } else finish();
                }
                return true;
        }
        return false;
    }

    private void jumpSheet() {
        long cur = streamPos(), dur = streamDur();
        long max = video.live ? liveEdgeMs() - 10_000 : Math.max(0, dur - 1000);
        Sheet.show(this, "Jump to", rows -> {
            for (int min : new int[]{5, 15, 30}) {
                long target = Math.min(max, cur + min * 60_000L);
                if (target > cur + 10_000) rows.add(new Sheet.Row("⏩  " + I18n.f("+%d min", min), I18n.f("To %s", Ui.clock(target)), () -> jumpNow(target), false));
            }
            if (!video.live && dur > 10 * 60_000) {
                rows.add(new Sheet.Row("◐  Halfway", Ui.clock(dur / 2), () -> jumpNow(dur / 2), false));
            }
            rows.add(new Sheet.Row("⏮  Beginning", "0:00", () -> jumpNow(0), false));
        }).onClose(this::scheduleHide);
    }

    private void jumpNow(long ms) {
        seekStream(ms);
        player.play();
        showOverlay();
    }

    private void reportNow() {
        if (video != null) {
            PhoneLink.setNow(this, J.first(video.title, video.channelName), video.channelName, video.service.label, video.live, QrActivity.link(video, streamPos()));
        } else if (channel != null) {
            PhoneLink.setNow(this, J.first(channel.liveTitle, channel.name), channel.name, channel.service.label, channel.live, QrActivity.link(channel));
        }
    }

    // ---------------- lifecycle ----------------

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        stats.start();
        reportNow();
        if (liveChat != null) liveChat.pause(false);
        if (player != null && video == null && channel != null && channel.live) {
            player.seekToDefaultPosition();
            player.play();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        main.removeCallbacks(retryLoad);
        stats.stop();
        PhoneLink.clearNow(this);
        if (liveChat != null) liveChat.pause(true);
        if (player == null) return;
        if (pendingSeekMs >= 0) {
            main.removeCallbacks(applySeek);
            applySeek.run();
        }
        save();
        player.pause();
    }

    @Override
    protected void onDestroy() {
        if (scrub != null) scrub.release();
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (images != null) images.shutdown();
        if (liveChat != null) liveChat.release();
        if (player != null) player.release();
        super.onDestroy();
    }
}
