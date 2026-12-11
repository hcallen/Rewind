package app.rewind;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Plays in the site's own web player, full screen with TV controls on top: Kick's video page
 * (trimmed to just the video), or Twitch's / YouTube's official embedded player. The position is
 * read every second and saved, so past streams can be resumed. Also plays Twitch and YouTube live.
 * If the page needs a click, "page view" shows it with a pointer moved by the arrow keys.
 */
public class WebPlayer extends Activity {
    static final String EXTRA_VIDEO = "video";
    static final String EXTRA_START_MS = "start";
    static final String EXTRA_AT_LIVE = "atLive";
    static final String EXTRA_CHANNEL = "channel";

    private static final long POLL_MS = 1000;
    private static final long SAVE_EVERY_MS = 5000;
    private static final long OVERLAY_MS = 4000;
    private static final long LIVE_OVERLAY_MS = 6000;
    private static final long SEEK_APPLY_MS = 700;
    /** With no playable video by then, show the page so the viewer can see what it wants. */
    private static final long PAGE_HELP_AFTER_MS = 30000;
    /** Live recordings: how close to live counts as caught up. */
    private static final long CAUGHT_UP_MS = 60_000;
    private static final int CHAT_W = 300; // dp

    private static final String CSS =
            "html.__ktv_on,html.__ktv_on body{background:#000!important;overflow:hidden!important}"
                    + "html.__ktv_on body *{visibility:hidden!important}"
                    + "html.__ktv_on video.__ktv_v{visibility:visible!important;position:fixed!important;left:0!important;top:0!important;"
                    + "right:auto!important;bottom:auto!important;width:100vw!important;height:100vh!important;max-width:none!important;"
                    + "max-height:none!important;min-width:0!important;min-height:0!important;margin:0!important;padding:0!important;"
                    + "z-index:2147483647!important;object-fit:contain!important;background:#000!important;transform:none!important;"
                    + "opacity:1!important;border:0!important}"
                    + "html.__ktv_on video::-webkit-media-controls{display:none!important}";

    /** Reads the player state; also (re)applies the trimmed view, since the page is a single-page app. */
    static final String POLL_JS =
            "(function(on){var w=window,d=document,K=w.__ktv;if(!K){K=w.__ktv={mod:[]};}"
                    + "if(!d.getElementById('__ktv_css')){var st=d.createElement('style');st.id='__ktv_css';st.textContent=" + JSONObject.quote(CSS) + ";(d.head||d.documentElement).appendChild(st);}"
                    + "d.documentElement.classList.toggle('__ktv_on',on);"
                    + "var P=['transform','filter','perspective','contain','clip-path','backdrop-filter','will-change'];"
                    + "var vs=[].slice.call(d.querySelectorAll('video')),m=null,best=-1,i;"
                    + "for(i=0;i<vs.length;i++){var du=isFinite(vs[i].duration)?vs[i].duration:0;if(du>best){best=du;m=vs[i];}}"
                    + "var a=m;for(i=0;i<vs.length;i++){var x=vs[i];if(x!==m&&!x.paused&&!x.ended&&x.readyState>2)a=x;}"
                    + "for(i=0;i<vs.length;i++)vs[i].classList.toggle('__ktv_v',vs[i]===a);if(a&&on&&a.controls)a.controls=false;"
                    + "K.main=m;"
                    + "if(a&&on){for(var e=a.parentElement;e&&e!==d.body&&e!==d.documentElement;e=e.parentElement){if(!e.__ktvm){e.__ktvm=1;K.mod.push(e);"
                    + "for(i=0;i<P.length;i++)e.style.setProperty(P[i],P[i]==='will-change'?'auto':'none','important');}}}"
                    + "if(!on&&K.mod.length){K.mod.forEach(function(e){for(var j=0;j<P.length;j++)e.style.removeProperty(P[j]);e.__ktvm=0;});K.mod=[];}"
                    + "return JSON.stringify({f:!!m,t:m?m.currentTime:0,d:m&&isFinite(m.duration)?m.duration:0,p:m?m.paused:true,"
                    + "e:m?m.ended:false,ad:!!(a&&a!==m),r:m?m.readyState:0});})(%s)";

    private static final String EMBED_POLL = "(function(){return JSON.stringify(window.__rw?window.__rw.state():{f:false});})()";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Store store;
    private ImageLoader images;
    private Video video;     // a video or recording; null when watching live
    private Channel channel; // live (Twitch, YouTube)
    private boolean kickPage;
    private long startMs;

    private FrameLayout root;
    private WebView web;
    private FrameLayout cover;
    private TextView coverText;
    private PagePointer pointer;
    private TextView pageHint;
    private SeekBar overlay;
    private LiveBar liveBar;
    /** Highest picture height for this stream (Settings → Highest quality, changed in options); 0 = best. */
    private int quality = -1;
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
            return found && !paused && !ended && !ad;
        }
    });
    private ChatPanel chat;
    /** YouTube's own chat replay page, kept in step with the video. */
    private WebView ytChat;
    private boolean ytChatOk = true;
    private LiveChat liveChat;
    private FrameLayout dimOverlay;
    private boolean eatDimUp;
    private boolean webLoaded;
    private float speed = 1f;
    private boolean catchUp;

    // Player state from the last poll.
    private boolean found, paused = true, ended, ad;
    private int readyState;
    private long posMs, durMs;

    private boolean startApplied;
    private boolean positionTrusted; // false until the start seek has landed, so 0:00 is never saved over a resume point
    private long lastSave;
    private long pendingSeekMs = -1;
    private boolean pageMode, pageModeAuto;
    private long openedAt;
    private int playingPolls;
    private boolean centerLongPressed;
    private boolean userPaused;
    private boolean switchingToLive;
    private boolean reloading;
    private Video liveRec;
    private long livePlayStartMs;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (web == null) return;
            web.evaluateJavascript(kickPage ? String.format(POLL_JS, pageMode ? "false" : "true") : EMBED_POLL, WebPlayer.this::onPoll);
            main.postDelayed(this, POLL_MS);
        }
    };
    private final Runnable hideOverlay = () -> {
        if (liveBar != null) {
            if (!paused) liveBar.setVisibility(View.GONE);
        } else if (!paused && pendingSeekMs < 0) overlay.setVisibility(View.GONE);
    };
    private final Runnable applySeek = () -> {
        if (pendingSeekMs < 0) return;
        if (video.live && pendingSeekMs > durMs - 5000) {
            // Past what the player has loaded of a stream that is still going: load a newer copy.
            long target = pendingSeekMs;
            pendingSeekMs = -1;
            reloadAt(target);
            return;
        }
        seekTo(pendingSeekMs);
        posMs = pendingSeekMs;
        pendingSeekMs = -1;
        positionTrusted = true;
        updateOverlay();
        scheduleHide();
    };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new Store(this);
        images = new ImageLoader();
        video = (Video) getIntent().getSerializableExtra(EXTRA_VIDEO);
        channel = (Channel) getIntent().getSerializableExtra(EXTRA_CHANNEL);
        startMs = getIntent().getLongExtra(EXTRA_START_MS, 0);
        if (video == null && channel == null) {
            finish();
            return;
        }
        kickPage = video != null && video.service == Service.KICK;
        if (video != null) {
            durMs = video.durationMs;
            posMs = startMs;
            positionTrusted = startMs == 0;
            if (!video.live && speedable()) speed = store.defaultSpeed();
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        web = new WebView(this);
        web.setBackgroundColor(0xFF000000);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                main.removeCallbacks(poll);
                main.post(poll);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); // no grey play icon
            }
        });
        web.setFocusable(false);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (video != null) {
            ChatSource src = Provider.of(video.service).chat(video);
            if (src != null && video.startedAt > 0) {
                chat = new ChatPanel(this, src, store);
                root.addView(chat, new FrameLayout.LayoutParams(Ui.dp(this, CHAT_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
            } else if (video.service == Service.YOUTUBE && !video.live) {
                setupYtChat();
            }
        } else {
            liveChat = new LiveChat(this, io, main);
            liveChat.onVisibilityChanged = this::syncLiveBarMargin;
            liveChat.attach(root, web);
        }

        // Black cover while the page loads, so the full page doesn't flash before it is trimmed.
        cover = new FrameLayout(this);
        cover.setBackgroundColor(0xFF000000);
        LinearLayout cl = new LinearLayout(this);
        cl.setOrientation(LinearLayout.VERTICAL);
        cl.setGravity(Gravity.CENTER_HORIZONTAL);
        cl.addView(new ProgressBar(this), new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        coverText = Ui.text(this, getIntent().getBooleanExtra(EXTRA_AT_LIVE, false) ? "Joining where the stream is now…\nHold OK for Start from the beginning"
                : startMs > 0 ? "Resuming at " + Ui.clock(startMs) + "…" : "Loading…", 18, Ui.TEXT, false);
        coverText.setGravity(Gravity.CENTER);
        coverText.setPadding(0, Ui.dp(this, 14), 0, 0);
        cl.addView(coverText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cover.addView(cl, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (video != null) {
            overlay = new SeekBar(this, video, "OK pause · ◀ ▶ seek · hold OK for options");
            overlay.setBookmarks(store.bookmarks(video));
            overlay.setVisibility(View.GONE);
            root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        } else {
            liveBar = new LiveBar(this, images, store, this::watchFromStart, this::multiView, this::showOverlay);
            scrub = new LiveScrub(this, root, store, io, main, () -> {
                handedOff = true;
                finish();
            });
            chatQr = new ChatQr(this, root);
            chatQr.update(channel, store);
            liveBar.show(channel);
            liveBar.setVisibility(View.GONE);
            root.addView(liveBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            refreshChannel();
        }

        pointer = new PagePointer(this, web);
        pointer.setVisibility(View.GONE);
        root.addView(pointer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageHint = Ui.text(this, siteName() + " · arrows move the pointer · OK clicks · Back returns to the video", 14, 0xFFFFFFFF, false);
        pageHint.setBackground(Ui.rounded(0xCC000000, Ui.dp(this, 8)));
        pageHint.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        pageHint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        hp.topMargin = Ui.dp(this, 16);
        root.addView(pageHint, hp);

        dimOverlay = Ui.dimOverlay(this, video != null ? video.title : channel.name);
        root.addView(dimOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        applyChatLayout();
        if (video != null) store.recordWatched(Ui.channelOf(video));
        else if (channel != null) store.recordWatched(channel);
        openedAt = SystemClock.uptimeMillis();
        if (video != null || canLoadLive()) load(startMs);
        main.postDelayed(poll, POLL_MS);
    }

    private boolean canLoadLive() {
        if (channel == null) return false;
        return channel.service == Service.YOUTUBE ? !channel.liveVideoId.isEmpty()
                : !channel.login.isEmpty() && !channel.login.matches("\\d+");
    }

    private Service service() {
        return video != null ? video.service : channel.service;
    }

    private String siteName() {
        return service().label + "'s page";
    }

    private Sheet.Row qualityRow() {
        return new Sheet.Row("🎚  Quality", MultiView.qualityName(quality), () -> {
            quality = MultiView.nextQuality(quality);
            js("", "r.quality&&r.quality(" + quality + ");");
        }, true);
    }

    private void load(long ms) {
        webLoaded = true;
        if (quality < 0) quality = store.maxQuality();
        if (kickPage) {
            web.loadUrl(KickProvider.videoPageUrl(video, ms));
            return;
        }
        String html;
        int maxQ = quality;
        if (video == null) {
            html = channel.service == Service.TWITCH ? Embed.twitch(J.first(channel.login, channel.name), null, 0, false, maxQ)
                    : Embed.youtube(channel.liveVideoId, 0, true, false, maxQ);
        } else {
            html = video.service == Service.TWITCH ? Embed.twitch(video.channelLogin, video.id, ms, false, maxQ)
                    : Embed.youtube(video.id, ms, video.live, false, maxQ);
        }
        web.loadDataWithBaseURL(Embed.BASE, html, "text/html", "utf-8", null);
    }

    /** Live: fill in title, viewers etc. if the channel was opened from a short listing. */
    private void refreshChannel() {
        final Channel c = channel;
        io.execute(() -> {
            try {
                Channel fresh = Provider.of(c.service).channel(c.id);
                if (fresh.liveVideoId.isEmpty()) fresh.liveVideoId = c.liveVideoId;
                if (c.live && !fresh.live && !fresh.liveVideoId.isEmpty()) fresh.live = true;
                if (fresh.login.isEmpty()) fresh.login = c.login;
                Video rec = null;
                try {
                    rec = Provider.of(fresh.service).liveRecording(fresh);
                } catch (Exception ignored) {
                }
                final Video r = rec;
                main.post(() -> {
                    if (isFinishing()) return;
                    String oldYtId = channel == null ? "" : channel.liveVideoId;
                    String oldTwLogin = channel == null ? "" : channel.login;
                    channel = fresh;
                    if (r != null) liveRec = r;
                    boolean idResolved = fresh.service == Service.YOUTUBE
                            ? !fresh.liveVideoId.isEmpty() && (!webLoaded || !fresh.liveVideoId.equals(oldYtId))
                            : !fresh.login.isEmpty() && !fresh.login.matches("\\d+") && (!webLoaded || !fresh.login.equalsIgnoreCase(oldTwLogin));
                    if (idResolved && web != null) load(0);
                    store.recordWatched(fresh);
                    if (chatQr != null) chatQr.update(fresh, store);
                    if (liveChat != null) {
                        liveChat.show(fresh, store.liveChat());
                        syncLiveBarMargin();
                    }
                    boolean shown = liveBar.getVisibility() == View.VISIBLE;
                    liveBar.show(fresh);
                    if (shown) liveBar.focusFirst();
                });
            } catch (Exception ignored) {
            }
        });
    }

    // ---------------- chat ----------------

    private boolean chatOn() {
        return (chat != null || (ytChat != null && ytChatOk)) && store.chatVisible() && !pageMode;
    }

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void setupYtChat() {
        ytChat = new WebView(this);
        ytChat.setBackgroundColor(0xFF0F0F0F);
        ytChat.getSettings().setJavaScriptEnabled(true);
        ytChat.getSettings().setDomStorageEnabled(true);
        ytChat.setWebViewClient(new WebViewClient());
        ytChat.setFocusable(false);
        ytChat.setVisibility(View.GONE);
        ytChat.loadUrl("https://www.youtube.com/live_chat_replay?v=" + Http.enc(video.id) + "&dark_theme=1");
        root.addView(ytChat, new FrameLayout.LayoutParams(Ui.dp(this, CHAT_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        // Videos that were never live streams have no chat replay: drop the panel then.
        main.postDelayed(() -> {
            if (ytChat == null) return;
            ytChat.evaluateJavascript("(function(){return document.querySelector('yt-live-chat-item-list-renderer')?'1':'0';})()", r -> {
                ytChatOk = r != null && r.contains("1");
                applyChatLayout();
            });
        }, 9000);
    }

    private void syncLiveBarMargin() {
        if (liveBar == null) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) liveBar.getLayoutParams();
        int[] bm = ChatLayout.barMargins(this, store, liveChat != null && liveChat.visible());
        lp.leftMargin = bm[0];
        lp.rightMargin = bm[1];
        liveBar.setLayoutParams(lp);
    }

    private void applyChatLayout() {
        View cv = chat != null ? chat : ytChat;
        if (cv == null) return;
        boolean on = chatOn();
        cv.setVisibility(on ? View.VISIBLE : View.GONE);
        boolean clear = chat != null && store.chatClear();
        if (chat != null) chat.setClear(store.chatClear());
        ChatLayout.place(cv, web, on, clear, store);
        if (overlay != null) {
            FrameLayout.LayoutParams olp = (FrameLayout.LayoutParams) overlay.getLayoutParams();
            // The title and bar stay clear of the chat, also when the chat sits over the video.
            int[] bm = ChatLayout.barMargins(this, store, on);
            olp.leftMargin = bm[0];
            olp.rightMargin = bm[1];
            overlay.setLayoutParams(olp);
        }
    }

    // ---------------- overlay ----------------

    private void updateOverlay() {
        if (overlay == null) return;
        String state = ad ? "AD" : caughtUp() ? "CAUGHT UP WITH LIVE"
                : video.live && pendingSeekMs < 0 && !paused ? "LIVE · " + Ui.clock(liveEdgeMs() - posMs) + " behind"
                : ended ? "FINISHED"
                : pendingSeekMs >= 0 ? (pendingSeekMs > posMs ? "▶▶ " : "◀◀ ") + Ui.clock(Math.abs(pendingSeekMs - posMs))
                : paused && found && readyState > 0 ? "PAUSED" : "";
        long total = video.live ? Math.max(durMs, liveEdgeMs()) : durMs;
        overlay.update(posMs, pendingSeekMs, total, state,
                video.live ? I18n.f("%s so far", Ui.clock(liveEdgeMs())) : durMs > 0 ? Ui.clock(durMs) : "");
    }

    private void showOverlay() {
        if (pageMode) return;
        if (liveBar != null) {
            boolean wasHidden = liveBar.getVisibility() != View.VISIBLE;
            liveBar.setVisibility(View.VISIBLE);
            if (wasHidden) liveBar.focusFirst();
            main.removeCallbacks(hideOverlay);
            main.postDelayed(hideOverlay, LIVE_OVERLAY_MS);
            return;
        }
        overlay.setVisibility(View.VISIBLE);
        updateOverlay();
        scheduleHide();
    }

    private void scheduleHide() {
        main.removeCallbacks(hideOverlay);
        main.postDelayed(hideOverlay, OVERLAY_MS);
    }

    private View bottomBar() {
        return liveBar != null ? liveBar : overlay;
    }

    // ---------------- polling & saving ----------------

    private void onPoll(String result) {
        if (isFinishing() || result == null || "null".equals(result)) return;
        JSONObject o;
        try {
            Object v = new JSONTokener(result).nextValue(); // a JSON string holding our JSON
            o = new JSONObject(String.valueOf(v));
        } catch (Exception e) {
            return;
        }
        double d = o.optDouble("d", 0);
        double t = o.optDouble("t", 0);
        boolean isStream;
        if (video == null) isStream = o.optBoolean("f");
        // Kick plays short clips (an intro, ads) before the stream; only the stream itself counts.
        else if (kickPage) isStream = o.optBoolean("f") && d * 1000 >= Math.max(60_000, video.durationMs / 2);
        else isStream = o.optBoolean("f") && d > 0;
        found = isStream;
        ad = o.optBoolean("ad") || (kickPage && o.optBoolean("f") && d > 0 && !isStream);
        readyState = isStream ? o.optInt("r") : 0;
        boolean wasEnded = ended;
        ended = isStream && o.optBoolean("e");
        if (ended && !wasEnded && video != null && !video.live) {
            if (SleepTimer.onVideoEnded(this)) return;
            if (store.autoNext()) Next.offer(this, video, store, io, main);
        }
        boolean wasPaused = paused;
        if (isStream) paused = o.optBoolean("p", true);

        if (video != null && found && !ad && d > 0) {
            durMs = (long) (d * 1000);
            long now = (long) (t * 1000);
            if (!startApplied && readyState >= 1) {
                startApplied = true;
                reloading = false;
                // A fresh copy of a live recording ends within a minute or so of live. If it falls well
                // short, the stream is over and this is now an ordinary past stream (except 24/7 YouTube DVR).
                boolean yt247 = video.service == Service.YOUTUBE && durMs > 11 * 3600_000L;
                if (video.live && !yt247 && video.startedAt > 0 && liveEdgeMs() - durMs > 5 * 60_000) video.live = false;
                if (kickPage) web.evaluateJavascript("(function(){var m=window.__ktv&&window.__ktv.main;if(m){m.muted=false;if(m.volume<0.05)m.volume=1;if(m.paused)m.play();}})()", null);
                if (speed != 1f) setSpeed(speed);
                if (quality > 0) js("", "r.quality&&r.quality(" + quality + ");");
                if (video.live && durMs > 0 && startMs > durMs - 10_000) {
                    startMs = Math.max(0, durMs - 10_000);
                }
                if (startMs > 0 && Math.abs(now - startMs) > 5000) {
                    seekTo(startMs);
                    now = startMs;
                }
            }
            if (!positionTrusted && startApplied && Math.abs(now - startMs) < 15000) positionTrusted = true;
            if (pendingSeekMs < 0) posMs = now;
            if (positionTrusted && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) save();
            if (chatOn() && positionTrusted && chat != null) chat.update(video.startedAt + posMs);
            if (ytChat != null && positionTrusted) ytChat.evaluateJavascript("window.postMessage({'yt-player-video-progress':" + (posMs / 1000.0)
                    + ",'yt-player-video-id':" + org.json.JSONObject.quote(video.id) + "},'*')", null);
            if (catchUp && video.live && liveEdgeMs() - posMs < 60_000) {
                catchUp = false;
                setSpeed(1f);
                android.widget.Toast.makeText(this, I18n.t("Caught up with live"), android.widget.Toast.LENGTH_SHORT).show();
            }
        }

        boolean playing = found && !paused && readyState >= 2;
        playingPolls = playing ? playingPolls + 1 : 0;

        if (!pageMode) {
            if (found && readyState >= 2 && cover.getVisibility() == View.VISIBLE) {
                cover.setVisibility(View.GONE);
                showOverlay();
            }
            if (!playing && cover.getVisibility() == View.VISIBLE && SystemClock.uptimeMillis() - openedAt > PAGE_HELP_AFTER_MS) {
                setPageMode(true, true);
            }
        } else if (pageModeAuto && playingPolls >= 2) {
            setPageMode(false, false);
        }
        if (video == null) {
            if (found && !ad) {
                if (d > 0) durMs = (long) (d * 1000);
                if (t > 0) posMs = (long) (t * 1000);
                if (playing && livePlayStartMs == 0) livePlayStartMs = SystemClock.uptimeMillis();
                if (liveRec != null && livePlayStartMs > 0 && SystemClock.uptimeMillis() - lastSave > SAVE_EVERY_MS) saveLive();
            }
            return;
        }

        // A stream that is still live: the player holds the recording up to when it was opened.
        // At the end of that, load a newer copy and carry on, until caught up with live.
        if (video.live && found && startApplied && !reloading && !userPaused && pendingSeekMs < 0
                && posMs >= durMs - 3000 && (ended || paused || readyState < 3)) {
            if (liveEdgeMs() - posMs > CAUGHT_UP_MS) reloadAt(posMs);
            else if (!switchingToLive) {
                // Caught up: carry on with the live stream itself.
                switchingToLive = true;
                save();
                Toast.makeText(this, I18n.t("Caught up with live. Switching to the live stream…"), Toast.LENGTH_LONG).show();
                main.postDelayed(this::jumpToLive, 2500);
            }
        }
        if (ended && !wasEnded && !video.live) {
            save();
            showOverlay();
        }
        if (paused != wasPaused && !pageMode && cover.getVisibility() != View.VISIBLE) {
            if (paused) {
                overlay.setVisibility(View.VISIBLE);
                main.removeCallbacks(hideOverlay);
            } else {
                scheduleHide();
            }
        }
        if (overlay.getVisibility() == View.VISIBLE) updateOverlay();
    }

    private void save() {
        if (video == null) {
            saveLive();
            return;
        }
        if (!positionTrusted || durMs <= 0) return;
        lastSave = SystemClock.uptimeMillis();
        video.durationMs = durMs;
        store.save(video, ended && !video.live ? durMs : posMs, durMs);
    }

    /** Saves where you left off in a live stream so Continue watching resumes from that spot. */
    /** True once "Watch from the start" has opened the recording in its own player. */
    private boolean handedOff;

    private void saveLive() {
        if (handedOff) return;
        if (video != null || liveRec == null || livePlayStartMs == 0) return;
        if (SystemClock.uptimeMillis() - livePlayStartMs < 5_000) return;
        long dur, pos;
        if (liveRec.service == Service.YOUTUBE && posMs > 0 && durMs > 0) {
            pos = posMs;
            dur = Math.max(posMs, durMs);
        } else if (liveRec.startedAt > 0) {
            dur = Math.max(0, System.currentTimeMillis() - liveRec.startedAt);
            pos = Math.max(0, dur - 15_000L);
        } else {
            return;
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

    // ---------------- commands ----------------

    /** Twitch's player has no speed control. */
    private boolean speedable() {
        return video != null && video.service != Service.TWITCH;
    }

    private void setSpeed(float s) {
        speed = s;
        js("m.playbackRate=" + s + ";", "r.rate&&r.rate(" + s + ");");
    }

    private void js(String kickBody, String embedCall) {
        if (web == null) return;
        if (kickPage) web.evaluateJavascript("(function(){var m=window.__ktv&&window.__ktv.main;if(!m)return;" + kickBody + "})()", null);
        else web.evaluateJavascript("(function(){var r=window.__rw;if(!r)return;" + embedCall + "})()", null);
    }

    /** Turns YouTube's closed captions on or off right away, and remembers it (Settings → Watching). */
    private Sheet.Row captionsRow() {
        return new Sheet.Row("🔤  Closed captions", store.captions() ? "On" : "Off", () -> {
            store.setCaptions(!store.captions());
            js("", "if(r.cc)r.cc(" + store.captions() + ");");
        }, true);
    }

    private void play() {
        js("m.play();", "r.play();");
    }

    private void pause() {
        js("m.pause();", "r.pause();");
    }

    private void seekTo(long ms) {
        double s = ms / 1000.0;
        js("m.currentTime=" + s + ";if(m.paused&&" + (!paused) + ")m.play();", "r.seek(" + s + ");");
    }

    private void jumpToLive() {
        if (isFinishing()) return;
        save();
        Channel c = Ui.channelOf(video);
        c.live = true;
        if (video.service == Service.YOUTUBE) c.liveVideoId = video.id; // the recording is the live video itself
        // A new live player: reusing "the open one" would find this very screen (same player) and close with it.
        Ui.openLive(this, c);
        finish();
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
                syncLiveBarMargin();
            }, true));
            if (channel.live && store.liveChat()) {
                rows.add(new Sheet.Row("📍  Chat position", ChatLayout.label(store.chatPosition()), () -> {
                    store.setChatPosition(ChatLayout.next(store.chatPosition()));
                    liveChat.relayout();
                    syncLiveBarMargin();
                }, true));
                rows.add(new Sheet.Row("↔  Chat size", ChatLayout.sizeLabel(store.chatArea()), () -> {
                    store.setChatArea((store.chatArea() + 1) % 4);
                    liveChat.relayout();
                    syncLiveBarMargin();
                }, true));
            }
            if (!kickPage) rows.add(qualityRow());
            rows.add(new Sheet.Row("🌑  Dim screen (audio only)", "Keep listening with a black screen", () -> dimOverlay.setVisibility(View.VISIBLE), false));
            if (channel != null && channel.service == Service.YOUTUBE) rows.add(captionsRow());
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

    static float nextSpeed(float s) {
        float[] steps = {1f, 1.25f, 1.5f, 1.75f, 2f};
        for (int i = 0; i < steps.length; i++) if (Math.abs(steps[i] - s) < 0.01f) return steps[(i + 1) % steps.length];
        return 1f;
    }

    static String speedLabel(float s) {
        return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "×";
    }

    private void watchFromStart() {
        // The recording takes over: stop saving this live position (it would overwrite where you are in
        // the recording, which is the same stream) and close, so Back returns to where you came from.
        Ui.watchFromStart(this, channel, store, io, main, () -> {
            handedOff = true;
            finish();
        });
    }

    /** How far the live stream has got, measured from when it started. */
    private long liveEdgeMs() {
        return video.startedAt > 0 ? System.currentTimeMillis() - video.startedAt : durMs;
    }

    private boolean caughtUp() {
        return video.live && liveEdgeMs() - posMs <= CAUGHT_UP_MS && posMs >= durMs - 3000;
    }

    /** Reopens the player at a position, which also fetches the latest recording of a live stream. */
    private void reloadAt(long ms) {
        if (web == null) return;
        ms = Math.max(0, Math.min(ms, liveEdgeMs() - 30_000));
        if (positionTrusted) store.save(video, ms, Math.max(durMs, ms));
        reloading = true;
        startMs = ms;
        posMs = ms;
        startApplied = false;
        positionTrusted = false;
        pendingSeekMs = -1;
        userPaused = false;
        found = false;
        overlay.setVisibility(View.GONE);
        cover.setVisibility(View.VISIBLE);
        coverText.setText("Loading the stream at " + Ui.clock(ms) + "…");
        openedAt = SystemClock.uptimeMillis();
        load(ms);
    }

    private void togglePlay() {
        if (ended && video != null) {
            seekTo(0);
            play();
            ended = false;
            return;
        }
        if (paused) play();
        else pause();
        paused = !paused;
        userPaused = paused;
        if (video == null) {
            showOverlay();
            return;
        }
        if (paused) {
            save();
            overlay.setVisibility(View.VISIBLE);
            main.removeCallbacks(hideOverlay);
            updateOverlay();
        } else {
            showOverlay();
        }
    }

    private void nudge(long deltaMs) {
        if (!found || durMs <= 0) return;
        long base = pendingSeekMs >= 0 ? pendingSeekMs : posMs;
        long max = video.live ? Math.max(durMs - 1000, liveEdgeMs() - 30_000) : durMs - 1000;
        pendingSeekMs = Math.max(0, Math.min(max, base + deltaMs));
        overlay.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideOverlay);
        updateOverlay();
        main.removeCallbacks(applySeek);
        main.postDelayed(applySeek, SEEK_APPLY_MS);
    }

    private void showOptions() {
        centerLongPressed = false; // the release of this press goes to the panel
        main.removeCallbacks(hideOverlay);
        Sheet.show(this, video.title.isEmpty() ? "Past stream" : video.title, rows -> {
            rows.add(new Sheet.Row(paused ? "▶  Play" : "⏸  Pause", null, this::togglePlay, false));
            if (video.live) rows.add(new Sheet.Row("🔴  Jump to live", "The stream is still live: go to where it is now", this::jumpToLive, false));
            rows.add(new Sheet.Row("⏮  Start from the beginning", null, () -> {
                seekTo(0);
                posMs = 0;
                positionTrusted = true;
                save();
            }, false));
            rows.add(new Sheet.Row("⏭  Jump ahead / to time", "Skip intros or jump halfway", this::jumpSheet, false));
            if (speedable()) rows.add(new Sheet.Row("⏩  Speed", speed == 1f ? "Normal" : speedLabel(speed), () -> {
                catchUp = false;
                setSpeed(nextSpeed(speed));
            }, true));
            if (video.live && speedable() && !caughtUp()) rows.add(new Sheet.Row("🏃  Catch up to live", catchUp ? "On · " + WebPlayer.speedLabel(store.catchUpSpeed()) + " until you reach live" : "Plays at " + WebPlayer.speedLabel(store.catchUpSpeed()) + " until you reach live", () -> {
                catchUp = !catchUp;
                setSpeed(catchUp ? store.catchUpSpeed() : 1f);
            }, true));
            if (video.service == Service.YOUTUBE) rows.add(captionsRow());
            rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), SleepTimer::next, true));
            rows.add(new Sheet.Row("📱  Open on your phone", "A QR code for this stream at this moment", () -> QrActivity.open(this, video.title, QrActivity.link(video, posMs)), false));
            long at = posMs;
            rows.add(new Sheet.Row("🔖  Bookmark this spot", "Save " + Ui.clock(at), () -> {
                store.addBookmark(video, at);
                overlay.setBookmarks(store.bookmarks(video));
                Toast.makeText(this, I18n.t("Bookmarked at " + Ui.clock(at)), Toast.LENGTH_SHORT).show();
            }, false));
            List<Long> bms = store.bookmarks(video);
            if (!bms.isEmpty()) rows.add(new Sheet.Row("📑  Bookmarks (" + bms.size() + ")", "Jump to a saved spot", () -> Ui.bookmarksSheet(this, video, store, ms -> {
                seekTo(ms);
                posMs = ms;
                positionTrusted = true;
                updateOverlay();
            }, () -> overlay.setBookmarks(store.bookmarks(video))), false));
            if (!kickPage) rows.add(qualityRow());
            rows.add(new Sheet.Row("🌑  Dim screen (audio only)", "Keep listening with a black screen", () -> dimOverlay.setVisibility(View.VISIBLE), false));
            if (chat != null || (ytChat != null && ytChatOk)) {
                rows.add(new Sheet.Row("💬  Chat replay", store.chatVisible() ? "Shown" : "Hidden", () -> {
                    store.setChatVisible(!store.chatVisible());
                    applyChatLayout();
                }, true));
                if (store.chatVisible()) {
                    rows.add(new Sheet.Row("📍  Chat position", ChatLayout.label(store.chatPosition()), () -> {
                        store.setChatPosition(ChatLayout.next(store.chatPosition()));
                        applyChatLayout();
                    }, true));
                    rows.add(new Sheet.Row("↔  Chat size", ChatLayout.sizeLabel(store.chatArea()), () -> {
                        store.setChatArea((store.chatArea() + 1) % 4);
                        applyChatLayout();
                    }, true));
                }
            }
            if (chat != null) {
                if (store.chatVisible()) rows.add(new Sheet.Row("🪟  Chat background", store.chatClear() ? "Clear, over the video" : "Solid, beside the video", () -> {
                    store.setChatClear(!store.chatClear());
                    applyChatLayout();
                }, true));
                rows.add(new Sheet.Row("😀  Emote-only messages", store.hideEmoteOnly() ? "Hidden" : "Shown",
                        () -> store.setHideEmoteOnly(!store.hideEmoteOnly()), true));
                if (store.chatVisible()) rows.add(new Sheet.Row("🔠  Chat text size", SettingsActivity.chatSizeLabel(store.chatSize()), () -> {
                    int[] steps = {11, 13, 16, 19};
                    int i = 1;
                    for (int k = 0; k < steps.length; k++) if (steps[k] == store.chatSize()) i = k;
                    store.setChatSize(steps[(i + 1) % steps.length]);
                    chat.applyTextSize();
                }, true));
            }
            rows.add(new Sheet.Row("✓  Mark as watched and close", null, () -> {
                store.markWatched(video);
                positionTrusted = false; // keep the watched mark
                finish();
            }, false));
            if (video.live) rows.add(new Sheet.Row("➕  Add stream", "Watch up to 4 live streams at once", () -> {
                Channel c = Ui.channelOf(video);
                c.live = true;
                if (video.service == Service.YOUTUBE) c.liveVideoId = video.id;
                MultiView.pickToAdd(this, c, store, io, main);
            }, false));
            rows.add(new Sheet.Row("👤  " + video.channelName, "Open the channel", () -> ChannelActivity.open(this, Ui.channelOf(video)), false));
            rows.add(new Sheet.Row("🖱  Show " + siteName(), "With a pointer, for anything the page asks", () -> setPageMode(true, false), false));
        }).onClose(this::scheduleHide);
    }

    // ---------------- page view with pointer ----------------

    private void setPageMode(boolean on, boolean auto) {
        pageMode = on;
        pageModeAuto = on && auto;
        bottomBar().setVisibility(View.GONE);
        cover.setVisibility(View.GONE);
        pointer.setVisibility(on ? View.VISIBLE : View.GONE);
        pageHint.setVisibility(on ? View.VISIBLE : View.GONE);
        applyChatLayout();
        if (on) pointer.centre();
        if (kickPage) web.evaluateJavascript(String.format(POLL_JS, on ? "false" : "true"), null);
        if (!on && found) showOverlay();
    }

    private boolean pageKey(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (found) setPageMode(false, false);
                else finish();
            }
            return true;
        }
        return pointer.handleKey(e);
    }

    // ---------------- keys ----------------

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
        if (pageMode) {
            if (pageKey(e)) return true;
            return super.dispatchKeyEvent(e);
        }
        if (video == null) return liveKey(e) || super.dispatchKeyEvent(e);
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
                        if (cover.getVisibility() == View.VISIBLE) return true;
                        togglePlay();
                    }
                    centerLongPressed = false;
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down && e.getRepeatCount() == 0) {
                    if (k == KeyEvent.KEYCODE_MEDIA_PLAY && !paused) return true;
                    if (k == KeyEvent.KEYCODE_MEDIA_PAUSE && paused) return true;
                    togglePlay();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                if (down) {
                    int rc = e.getRepeatCount();
                    long baseStep = store.seekStepSec() * 1000L;
                    long step = rc < 6 ? baseStep : rc < 20 ? Math.max(30_000, baseStep * 2) : 120_000;
                    nudge(k == KeyEvent.KEYCODE_DPAD_LEFT ? -step : step);
                }
                return true;
            }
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
                        updateOverlay();
                        scheduleHide();
                    } else if (overlay.getVisibility() == View.VISIBLE && !paused) {
                        overlay.setVisibility(View.GONE);
                    } else {
                        finish();
                    }
                }
                return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Live (Twitch, YouTube): keys show the channel bar; hold OK or Menu opens options; Back hides the bar, then leaves. */
    private boolean liveKey(KeyEvent e) {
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
            return false;
        }
        if (!down) return false;
        if (k == KeyEvent.KEYCODE_BACK && visible) {
            main.removeCallbacks(hideOverlay);
            liveBar.setVisibility(View.GONE);
            return true;
        }
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE) {
            if (e.getRepeatCount() == 0) {
                if (k == KeyEvent.KEYCODE_MEDIA_PLAY && !paused) return true;
                if (k == KeyEvent.KEYCODE_MEDIA_PAUSE && paused) return true;
                togglePlay();
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            if (e.getRepeatCount() > 0) return true;
            if (cover.getVisibility() == View.VISIBLE && SystemClock.uptimeMillis() - openedAt > 5000) setPageMode(true, false);
            else liveOptions();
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
        return false;
    }

    private void jumpSheet() {
        long cur = posMs, dur = durMs;
        long max = video.live ? Math.max(dur - 1000, liveEdgeMs() - 30_000) : Math.max(0, dur - 1000);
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
        if (video != null && video.live && ms > durMs - 5000) {
            reloadAt(ms);
            return;
        }
        seekTo(ms);
        posMs = ms;
        positionTrusted = true;
        save();
        showOverlay();
    }

    private void reportNow() {
        if (video != null) {
            PhoneLink.setNow(this, J.first(video.title, video.channelName), video.channelName, video.service.label, video.live, QrActivity.link(video, posMs));
        } else if (channel != null) {
            PhoneLink.setNow(this, J.first(channel.liveTitle, channel.name), channel.name, channel.service.label, channel.live, QrActivity.link(channel));
        }
    }

    // ---------------- lifecycle ----------------

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        Channel c = (Channel) intent.getSerializableExtra(EXTRA_CHANNEL);
        if (c != null && video == null) {
            channel = c;
            liveRec = null;
            livePlayStartMs = 0;
            refreshChannel();
        }
        // Back to this live player from "From the start": rejoin live.
        if (video == null && web != null) {
            cover.setVisibility(View.VISIBLE);
            coverText.setText(I18n.t("Loading…"));
            openedAt = SystemClock.uptimeMillis();
            load(0);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stats.stop();
        PhoneLink.clearNow(this);
        if (web == null) return;
        if (pendingSeekMs >= 0) {
            main.removeCallbacks(applySeek);
            if (video != null && video.live && pendingSeekMs > durMs - 5000) {
                if (positionTrusted) store.save(video, pendingSeekMs, Math.max(durMs, pendingSeekMs));
                pendingSeekMs = -1;
            } else {
                applySeek.run();
            }
        }
        save();
        pause();
        paused = true;
        main.removeCallbacks(poll);
        web.onPause();
        if (ytChat != null) ytChat.onPause();
        if (liveChat != null) liveChat.pause(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        stats.start();
        reportNow();
        if (web == null) return;
        web.onResume();
        if (ytChat != null) ytChat.onResume();
        if (liveChat != null) liveChat.pause(false);
        main.removeCallbacks(poll);
        main.postDelayed(poll, POLL_MS);
        if (video == null) {
            play();
        } else if (startApplied) {
            overlay.setVisibility(View.VISIBLE);
            updateOverlay();
        }
    }

    @Override
    protected void onDestroy() {
        if (scrub != null) scrub.release();
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (images != null) images.shutdown();
        if (chat != null) chat.release();
        if (ytChat != null) {
            if (ytChat.getParent() instanceof ViewGroup) ((ViewGroup) ytChat.getParent()).removeView(ytChat);
            ytChat.loadUrl("about:blank");
            ytChat.destroy();
            ytChat = null;
        }
        if (liveChat != null) liveChat.release();
        if (web != null) {
            if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
