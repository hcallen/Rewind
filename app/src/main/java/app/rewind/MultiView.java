package app.rewind;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Up to four live streams at once, from any mix of services. The highlighted stream has the sound.
 * Arrows pick a stream, OK changes it, hold OK for options, Back keeps the highlighted one full screen.
 */
public class MultiView extends Activity {
    static final String EXTRA_CHANNEL = "channel";
    static final String EXTRA_CHANNELS = "channels";
    static final String EXTRA_FOCUS = "focus";
    private static final int MAX = 4;
    private static final long HUD_MS = 5000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private Store store;
    private FrameLayout root;
    private final List<Pane> panes = new ArrayList<>();
    /** Watch time for Settings → Stats: the stream with the sound. */
    private final Stats.Ticker stats = new Stats.Ticker(new Stats.Source() {
        @Override
        public Stats.Item item() {
            Pane p = panes.isEmpty() || active >= panes.size() ? null : panes.get(active);
            return p == null || p.ch == null ? null : Stats.Item.of(p.ch, "multi");
        }

        @Override
        public boolean playing() {
            return !panes.isEmpty();
        }
    });
    private int active;
    private int mainPane;
    private boolean focusLayout;
    private boolean allMuted;
    private TextView hint;
    private boolean longPressed;

    /** Live streams to pick from, kept for a couple of minutes. */
    private static List<Channel> liveCache;
    private static long liveCachedAt;

    static void open(Activity a, Channel c) {
        a.startActivity(new Intent(a, MultiView.class).putExtra(EXTRA_CHANNEL, c));
    }

    static void openPair(Activity a, Channel first, Channel second) {
        ArrayList<Channel> pair = new ArrayList<>();
        pair.add(first);
        pair.add(second);
        a.startActivity(new Intent(a, MultiView.class).putExtra(EXTRA_CHANNELS, pair));
    }

    /** Dedicated background pool for live-stream picker fetches so single-thread player executors never block. */
    private static final ExecutorService pickerPool = Executors.newCachedThreadPool();

    /** WorldTV-style: opens the right-side stream picker IMMEDIATELY over a full-screen stream without interrupting it. */
    static void pickToAdd(Activity a, Channel current, Store store, ExecutorService unusedIo, Handler main) {
        if (current == null) return;
        List<Channel> cached = liveCache != null && System.currentTimeMillis() - liveCachedAt < 120_000 ? new ArrayList<>(liveCache) : null;
        final List<Channel> initial = new ArrayList<>();
        if (cached != null) {
            initial.addAll(cached);
        } else {
            // Show followed & recently watched channels immediately while live lists load in the background.
            Set<String> seen = new HashSet<>();
            for (Store.Followed f : store.allFollowed()) {
                if (!Provider.usable(f.service)) continue;
                Channel c = new Channel();
                c.service = f.service;
                c.id = f.id;
                c.login = f.id;
                c.name = f.name;
                c.avatar = f.avatar;
                c.bio = "following";
                if (seen.add(c.key().toLowerCase())) initial.add(c);
            }
            for (Channel rc : store.recentChannels()) {
                if (!Provider.usable(rc.service)) continue;
                if (seen.add(rc.key().toLowerCase())) initial.add(rc);
            }
        }
        final boolean[] loading = {cached == null};
        final List<Channel>[] listRef = new List[]{initial};
        Sheet sheet = showAddSheet(a, current, listRef, loading, pickerPool, main);
        if (cached == null) {
            pickerPool.execute(() -> {
                List<Channel> fresh = loadLive(store);
                main.post(() -> {
                    liveCache = fresh;
                    liveCachedAt = System.currentTimeMillis();
                    loading[0] = false;
                    if (a.isFinishing() || sheet.getParent() == null) return;
                    listRef[0] = fresh;
                    sheet.refresh();
                });
            });
        }
    }

    private static Sheet showAddSheet(Activity a, Channel current, List<Channel>[] listRef, boolean[] loading, ExecutorService io, Handler main) {
        final String[] qRef = {""};
        final Service[] filterRef = {null};
        final List<Channel>[] foundRef = new List[]{new ArrayList<>()};
        final int[] genRef = {0};
        final Sheet[] sheetRef = {null};
        final Runnable runSearch = () -> {
            final String q = qRef[0];
            final Service f = filterRef[0];
            final int gen = ++genRef[0];
            List<Provider> ps = new ArrayList<>();
            for (Provider p : Provider.readyOnes()) if (f == null || p.service() == f) ps.add(p);
            io.execute(() -> {
                List<Future<List<Channel>>> fs = new ArrayList<>();
                ExecutorService pool = Executors.newFixedThreadPool(4);
                for (Provider p : ps) fs.add(pool.submit(() -> p.search(q)));
                List<List<Channel>> lists = new ArrayList<>();
                for (Future<List<Channel>> fut : fs) {
                    try {
                        lists.add(fut.get(6, java.util.concurrent.TimeUnit.SECONDS));
                    } catch (Exception ignored) {
                    }
                }
                pool.shutdownNow();
                List<Channel> live = new ArrayList<>(), off = new ArrayList<>();
                for (int i = 0; ; i++) {
                    boolean any = false;
                    for (List<Channel> l : lists) if (i < l.size()) {
                        any = true;
                        Channel c = l.get(i);
                        c.bio = "";
                        (c.live ? live : off).add(c);
                    }
                    if (!any) break;
                }
                live.addAll(off);
                main.post(() -> {
                    if (gen != genRef[0] || sheetRef[0] == null || a.isFinishing()) return;
                    foundRef[0] = live;
                    sheetRef[0].refresh();
                });
            });
        };
        final String curKey = current.key().toLowerCase();
        sheetRef[0] = Sheet.show(a, "Add a stream", rows -> {
            List<Service> services = new ArrayList<>();
            for (Provider p : Provider.readyOnes()) services.add(p.service());
            rows.add(new Sheet.Row("🔀  Service", filterRef[0] == null ? "All services" : filterRef[0].label, () -> {
                int i = filterRef[0] == null ? -1 : services.indexOf(filterRef[0]);
                filterRef[0] = i + 1 >= services.size() ? null : services.get(i + 1);
                main.removeCallbacks(runSearch);
                if (!qRef[0].isEmpty()) main.post(runSearch);
            }, true));
            if (loading[0] && qRef[0].isEmpty()) {
                rows.add(new Sheet.Row("⏳  Loading live streams…", "Type above to search right away", () -> {}, true));
            }
            String q = qRef[0].toLowerCase();
            Set<String> added = new HashSet<>();
            added.add(curKey);
            List<Channel> all = new ArrayList<>(listRef[0]);
            all.addAll(foundRef[0]);
            for (Channel c : all) {
                if (filterRef[0] != null && c.service != filterRef[0]) continue;
                if (!q.isEmpty() && !c.name.toLowerCase().contains(q) && !c.login.toLowerCase().contains(q)) continue;
                if (!added.add(c.key().toLowerCase())) continue;
                String title = ("following".equals(c.bio) ? "★  " : "") + c.name + "  ·  " + c.service.label;
                String value = c.live ? Ui.join(c.viewers > 0 ? Ui.count(c.viewers) + " watching" : "Live", c.liveTitle)
                        : ("following".equals(c.bio) ? "Followed" : "Channel");
                rows.add(new Sheet.Row(title, value, () -> {
                    openPair(a, current, c);
                    a.finish();
                }, false));
            }
        }).search("Search streamers on every service", text -> {
            qRef[0] = text;
            main.removeCallbacks(runSearch);
            if (sheetRef[0] != null) sheetRef[0].refresh();
            if (!text.isEmpty()) main.postDelayed(runSearch, 450);
        });
        return sheetRef[0];
    }

    static void openLineup(Activity a, Store.Lineup l) {
        if (l == null || l.channels.isEmpty()) return;
        openChannels(a, l.channels, l.focus);
    }

    static void openChannels(android.content.Context c, List<Channel> channels, boolean focus) {
        if (channels == null || channels.isEmpty()) return;
        Intent i = new Intent(c, MultiView.class);
        i.putExtra(EXTRA_CHANNELS, new ArrayList<>(channels.subList(0, Math.min(MAX, channels.size()))));
        i.putExtra(EXTRA_FOCUS, focus);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private final Runnable hideHud = () -> {
        hint.setVisibility(View.GONE);
        for (Pane p : panes) p.badge.setVisibility(View.GONE);
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new Store(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        hint = Ui.text(this, "◀ ▲ ▼ ▶  pick stream      OK  change stream      Hold OK  options      BACK  exit multi-view", 13, 0xFFD0D7DE, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 16));
        hint.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        root.addView(hint, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol || bt - t != ob - ot) layout();
        });

        @SuppressWarnings("unchecked")
        List<Channel> lineup = (List<Channel>) getIntent().getSerializableExtra(EXTRA_CHANNELS);
        if (lineup != null && !lineup.isEmpty()) {
            focusLayout = getIntent().getBooleanExtra(EXTRA_FOCUS, store.multiFocus());
            // Create all panes first so mute state, stream count and layout dimensions are settled before starting WebViews.
            for (int i = 0; i < lineup.size() && panes.size() < MAX; i++) {
                Pane p = new Pane();
                p.ch = lineup.get(i);
                panes.add(p);
            }
            active = 0;
            mainPane = 0;
            applySound();
            showHud();
            root.post(() -> {
                if (isFinishing()) return;
                layout();
                List<Pane> webQueue = new ArrayList<>();
                for (int i = 0; i < panes.size(); i++) {
                    Pane p = panes.get(i);
                    Channel c = p.ch;
                    if (c == null) continue;
                    boolean isWeb = c.service == Service.TWITCH || c.service == Service.YOUTUBE;
                    if (isWeb) webQueue.add(p);
                    else p.play(c);
                }
                startWebQueue(webQueue, 0);
            });
        } else {
            focusLayout = store.multiFocus();
            Channel first = (Channel) getIntent().getSerializableExtra(EXTRA_CHANNEL);
            if (first != null) {
                Pane p = new Pane();
                p.ch = first;
                panes.add(p);
                active = 0;
                mainPane = 0;
                applySound();
                root.post(() -> {
                    if (isFinishing()) return;
                    layout();
                    p.play(first);
                });
            }
            // Straight to choosing the second stream.
            main.postDelayed(() -> pick(true), 300);
        }
    }

    // ---------------- panes ----------------

    private final class Pane {
        final FrameLayout box = new FrameLayout(MultiView.this);
        final TextView badge = Ui.text(MultiView.this, "", 14, 0xFFFFFFFF, true);
        final ProgressBar spinner = new ProgressBar(MultiView.this);
        final TextView status = Ui.text(MultiView.this, "", 13, Ui.TEXT, false);
        SurfaceView surface;
        ExoPlayer player;
        WebView web;
        Channel ch;
        boolean muted = true;
        boolean retried;
        int videoW, videoH;
        float par = 1f;
        int gen;

        Pane() {
            box.setBackgroundColor(0xFF000000);
            box.addView(spinner, new FrameLayout.LayoutParams(Ui.dp(MultiView.this, 36), Ui.dp(MultiView.this, 36), Gravity.CENTER));
            status.setGravity(Gravity.CENTER);
            status.setPadding(Ui.dp(MultiView.this, 12), Ui.dp(MultiView.this, 6), Ui.dp(MultiView.this, 12), Ui.dp(MultiView.this, 6));
            status.setBackground(Ui.rounded(0xCC000000, Ui.dp(MultiView.this, 6)));
            status.setVisibility(View.GONE);
            box.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            badge.setSingleLine(true);
            badge.setEllipsize(TextUtils.TruncateAt.END);
            badge.setMaxWidth(Ui.dp(MultiView.this, 340));
            badge.setPadding(Ui.dp(MultiView.this, 12), Ui.dp(MultiView.this, 6), Ui.dp(MultiView.this, 12), Ui.dp(MultiView.this, 6));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            blp.setMargins(Ui.dp(MultiView.this, 10), Ui.dp(MultiView.this, 10), Ui.dp(MultiView.this, 10), Ui.dp(MultiView.this, 10));
            box.addView(badge, blp);
            root.addView(box, 0, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));
        }

        void play(Channel c) {
            if (c != ch) retried = false;
            stop();
            ch = c;
            store.recordWatched(c);
            int g = ++gen;
            spinner.setVisibility(View.VISIBLE);
            status.setVisibility(View.GONE);
            boolean nativePlay = c.service == Service.KICK || c.service == Service.RUMBLE;
            boolean needInfo = nativePlay ? c.playUrl.isEmpty()
                    : (c.service == Service.YOUTUBE && c.liveVideoId.isEmpty())
                    || (c.service == Service.TWITCH && (c.login.isEmpty() || c.login.matches("\\d+")));
            if (!needInfo) {
                start(c);
                return;
            }
            io.execute(() -> {
                Channel full = null;
                try {
                    full = Provider.of(c.service).channel(c.id);
                } catch (Exception ignored) {
                }
                final Channel f = full;
                main.post(() -> {
                    if (g != gen || isFinishing()) return;
                    if (f == null || !f.live) {
                        fail(c.name + (f == null ? ": couldn't load" : " is offline"));
                        return;
                    }
                    ch = f;
                    store.recordWatched(f);
                    start(f);
                });
            });
        }

        @SuppressLint("SetJavaScriptEnabled")
        private void start(Channel c) {
            if (c.service == Service.KICK || c.service == Service.RUMBLE) {
                surface = new SurfaceView(MultiView.this);
                box.addView(surface, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
                // Small buffers: several players share a TV with little memory.
                player = new ExoPlayer.Builder(MultiView.this)
                        .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                                .setBufferDurationsMs(4000, 12000, 1500, 2500).build())
                        .build();
                player.setVideoSurfaceView(surface);
                capQuality();
                player.setVolume(muted ? 0f : 1f);
                player.addListener(new Player.Listener() {
                    @Override
                    public void onPlaybackStateChanged(int state) {
                        spinner.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                        if (state == Player.STATE_READY && player != null) player.setVolume(muted ? 0f : 1f);
                        if (state == Player.STATE_ENDED) fail(ch.name + ": the stream has ended");
                    }

                    @Override
                    public void onPlayerError(PlaybackException error) {
                        if (!retried) {
                            retried = true;
                            Channel again = ch;
                            again.playUrl = ""; // fetch a fresh link
                            play(again);
                            return;
                        }
                        fail(ch.name + ": " + (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                                ? "this stream can't be played here" : "playback stopped"));
                    }

                    @Override
                    public void onVideoSizeChanged(VideoSize size) {
                        videoW = size.width;
                        videoH = size.height;
                        par = size.pixelWidthHeightRatio > 0 ? size.pixelWidthHeightRatio : 1f;
                        fit();
                    }
                });
                player.setMediaItem(new MediaItem.Builder().setUri(Uri.parse(c.playUrl)).setMimeType(MimeTypes.APPLICATION_M3U8).build());
                player.prepare();
                player.play();
            } else {
                web = new WebView(MultiView.this);
                web.setBackgroundColor(0xFF000000);
                web.setFocusable(false);
                WebSettings s = web.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setMediaPlaybackRequiresUserGesture(false);
                s.setLoadWithOverviewMode(true);
                s.setUseWideViewPort(true);
                android.webkit.CookieManager.getInstance().setAcceptCookie(true);
                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
                final int webGen = gen;
                web.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String url) {
                        watchWeb(webGen, 0);
                    }
                });
                web.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public Bitmap getDefaultVideoPoster() {
                        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                    }
                });
                box.addView(web, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                int q = Math.max(0, quality());
                String html = c.service == Service.TWITCH ? Embed.twitch(J.first(c.login, c.name), null, 0, muted, q)
                        : Embed.youtube(c.liveVideoId, 0, true, muted, q);
                web.loadDataWithBaseURL(Embed.BASE, html, "text/html", "utf-8", null);
            }
            styleBadges();
        }

        private Runnable onWebStarted;

        /** Sends a real touch tap to the center of the WebView (clears Twitch's embed play-button autoplay gate). */
        private void tapCenter() {
            if (web == null || web.getWidth() < 4 || web.getHeight() < 4) return;
            float cx = web.getWidth() / 2f, cy = web.getHeight() / 2f;
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, cx, cy, 0);
            down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(down);
            down.recycle();
            android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 50, android.view.MotionEvent.ACTION_UP, cx, cy, 0);
            up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(up);
            up.recycle();
        }

        private void watchWeb(int webGen, int step) {
            if (webGen != gen || web == null || isFinishing()) return;
            web.evaluateJavascript("(function(){var r=window.__rw;if(!r)return '';var s=r.state();return s.f?(s.p?'paused':'ok'):'wait';})()", val -> {
                if (webGen != gen || web == null || isFinishing()) return;
                String v = val == null ? "" : val.replace("\"", "");
                if ("ok".equals(v)) {
                    spinner.setVisibility(View.GONE);
                    setMuted(muted);
                    capQuality();
                    if (onWebStarted != null) {
                        Runnable r = onWebStarted;
                        onWebStarted = null;
                        r.run();
                    }
                    return;
                }
                if ("paused".equals(v)) {
                    web.evaluateJavascript("window.__rw&&window.__rw.mute(" + muted + ");window.__rw&&window.__rw.play()", null);
                    if (step == 1 || step == 3 || step == 6 || step == 10 || step == 15) tapCenter();
                } else if ("wait".equals(v) && (step == 4 || step == 8 || step == 13)) {
                    tapCenter();
                }
                if (step >= 35) {
                    spinner.setVisibility(View.GONE);
                    capQuality();
                    return;
                }
                main.postDelayed(() -> watchWeb(webGen, step + 1), 1000);
            });
        }

        void fail(String msg) {
            spinner.setVisibility(View.GONE);
            status.setText(msg + "\nOK to choose another");
            status.setVisibility(View.VISIBLE);
        }

        void setMuted(boolean m) {
            muted = m;
            if (player != null) player.setVolume(m ? 0f : 1f);
            if (web != null) web.evaluateJavascript("window.__rw&&window.__rw.mute(" + m + ")", null);
        }

        /** -1: same as the other streams; else a height (0 = best available). */
        int qualityOverride = -1;

        int quality() {
            if (qualityOverride >= 0) return qualityOverride;
            int chosen = store.multiQuality();
            if (chosen >= 0) return chosen;
            // Embedded WebView players (Twitch/YouTube) decode in JS/MSE inside one shared renderer:
            // keep 3–4 streams at 360p (480p on the large Focus main pane) so TVs stay smooth.
            if (ch != null && (ch.service == Service.TWITCH || ch.service == Service.YOUTUBE)) {
                int n = panes.size();
                if (n <= 1) return 0;
                if (n == 2) return 480;
                boolean isMain = focusLayout && panes.indexOf(this) == mainPane;
                return isMain ? 480 : 360;
            }
            return autoQuality(panes.size());
        }

        void capQuality() {
            int h = quality();
            if (player != null) {
                androidx.media3.common.TrackSelectionParameters.Builder t = player.getTrackSelectionParameters().buildUpon();
                if (h <= 0) t.clearVideoSizeConstraints().setMaxVideoBitrate(Integer.MAX_VALUE);
                else t.setMaxVideoSize(h * 16 / 9 + 8, h).setMaxVideoBitrate(bitrateFor(h));
                player.setTrackSelectionParameters(t.build());
            }
            if (web != null) web.evaluateJavascript("window.__rw&&window.__rw.quality&&window.__rw.quality(" + Math.max(0, h) + ")", null);
        }

        void fit() {
            if (surface == null) return;
            int pad = box.getPaddingLeft() * 2;
            int cw = box.getWidth() - pad, chh = box.getHeight() - pad;
            int w = ViewGroup.LayoutParams.MATCH_PARENT, h = ViewGroup.LayoutParams.MATCH_PARENT;
            if (videoW > 0 && videoH > 0 && cw > 0 && chh > 0) {
                float aspect = videoW * par / videoH;
                if ((float) cw / chh > aspect) {
                    h = chh;
                    w = Math.round(chh * aspect);
                } else {
                    w = cw;
                    h = Math.round(cw / aspect);
                }
            }
            surface.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
        }

        void stop() {
            gen++;
            if (player != null) {
                player.release();
                player = null;
            }
            if (surface != null) {
                box.removeView(surface);
                surface = null;
            }
            if (web != null) {
                box.removeView(web);
                web.loadUrl("about:blank");
                web.destroy();
                web = null;
            }
            videoW = videoH = 0;
        }

        void pause(boolean p) {
            if (player != null) {
                if (p) player.pause();
                else {
                    player.seekToDefaultPosition();
                    player.play();
                }
            }
            if (web != null) {
                if (p) web.onPause();
                else web.onResume();
            }
        }
    }

    /** Starts WebView panes one at a time (or after 3 s max) so the TV renderer doesn't choke loading 4 Twitch embeds at once. */
    private void startWebQueue(List<Pane> queue, int index) {
        if (isFinishing() || index >= queue.size()) return;
        Pane p = queue.get(index);
        if (!panes.contains(p) || p.ch == null) {
            startWebQueue(queue, index + 1);
            return;
        }
        final boolean[] nextFired = {false};
        Runnable next = () -> {
            if (nextFired[0] || isFinishing()) return;
            nextFired[0] = true;
            startWebQueue(queue, index + 1);
        };
        p.onWebStarted = next;
        p.play(p.ch);
        main.postDelayed(next, 1200);
    }

    private void addPane(Channel c) {
        Pane p = new Pane();
        panes.add(p);
        active = panes.size() - 1;
        for (Pane x : panes) x.capQuality();
        layout();
        applySound();
        p.play(c);
        showHud();
    }

    private void removeActive() {
        if (panes.size() <= 1) {
            finish();
            return;
        }
        if (panes.size() == 2) {
            // Two streams: removing one keeps the other full screen.
            active = 1 - active;
            exitKeeping();
            return;
        }
        Pane p = panes.remove(active);
        p.stop();
        root.removeView(p.box);
        if (active == mainPane) mainPane = 0;
        else if (active < mainPane) mainPane--;
        if (active >= panes.size()) active = panes.size() - 1;
        if (mainPane >= panes.size()) mainPane = 0;
        for (Pane x : panes) x.capQuality();
        layout();
        applySound();
        showHud();
    }

    /** Leaves multi-view, carrying on with the highlighted stream full screen. */
    private void exitKeeping() {
        Pane p = panes.isEmpty() ? null : panes.get(active);
        if (p != null && p.ch != null) Ui.openLive(this, p.ch);
        finish();
    }

    private void applySound() {
        for (int i = 0; i < panes.size(); i++) panes.get(i).setMuted(allMuted || i != active);
        styleBadges();
    }

    /** Columns for n streams: 1-2 side by side, 3-4 in a 2x2 grid (3: the last one centred below). */
    private static int columns(int n) {
        return n <= 2 ? Math.max(1, n) : 2;
    }

    private int[][] rects() {
        int rw = Math.max(2, root.getWidth()), rh = Math.max(2, root.getHeight());
        int n = panes.size();
        int[][] r = new int[n][];
        if (focusLayout && n >= 2) {
            int mainIdx = Math.max(0, Math.min(mainPane, n - 1));
            int mainW = Math.round(rw * 0.72f);
            int sideW = rw - mainW;
            int sideCount = n - 1;
            int sideH = rh / sideCount;
            r[mainIdx] = new int[]{0, 0, mainW, rh};
            int slot = 0;
            for (int i = 0; i < n; i++) {
                if (i == mainIdx) continue;
                int y = slot * sideH;
                int h = slot == sideCount - 1 ? rh - y : sideH;
                r[i] = new int[]{mainW, y, sideW, h};
                slot++;
            }
            return r;
        }
        int cols = columns(n), rows = (n + cols - 1) / cols;
        int cw = rw / cols, chh = rh / rows;
        for (int i = 0; i < n; i++) {
            int row = i / cols, col = i % cols;
            int inRow = Math.min(cols, n - row * cols);
            int offset = (rw - inRow * cw) / 2; // a part-filled last row is centred
            r[i] = new int[]{offset + col * cw, row * chh, cw, chh};
        }
        return r;
    }

    private void layout() {
        int n = panes.size();
        int[][] r = rects();
        int pad = Ui.dp(this, 3);
        for (int i = 0; i < n; i++) {
            Pane p = panes.get(i);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) p.box.getLayoutParams();
            lp.leftMargin = r[i][0];
            lp.topMargin = r[i][1];
            lp.width = r[i][2];
            lp.height = r[i][3];
            lp.gravity = Gravity.TOP | Gravity.START;
            p.box.setLayoutParams(lp);
            GradientDrawable bg = Ui.rounded(0xFF000000, Ui.dp(this, 4));
            bg.setStroke(i == active ? pad : Ui.dp(this, 1), i == active ? Ui.ACCENT : 0xFF243042);
            p.box.setBackground(n > 1 ? bg : null);
            p.box.setPadding(n > 1 ? pad : 0, n > 1 ? pad : 0, n > 1 ? pad : 0, n > 1 ? pad : 0);
            p.box.post(p::fit);
        }
    }

    // ---------------- quality ----------------

    private static final int[] QUALITIES = {0, 1080, 720, 540, 360};

    /** Picture height each stream gets with n streams on screen, unless the viewer chose one. */
    private static int autoQuality(int n) {
        return n <= 1 ? 0 : n == 2 ? 720 : 540;
    }

    private int sharedQuality() {
        int chosen = store.multiQuality();
        return chosen >= 0 ? chosen : autoQuality(panes.size());
    }

    static int bitrateFor(int h) {
        return h >= 1080 ? 8_000_000 : h >= 720 ? 4_500_000 : h >= 540 ? 2_500_000 : 1_200_000;
    }

    private static String qualityName(int h) {
        return h <= 0 ? "Best" : h + "p";
    }

    private void applyQuality() {
        for (Pane p : panes) p.capQuality();
        styleBadges();
    }

    private void styleBadges() {
        for (int i = 0; i < panes.size(); i++) {
            Pane p = panes.get(i);
            boolean on = i == active;
            p.badge.setText((on && !allMuted ? "🔊  " : "🔇  ") + (p.ch == null ? "" : p.ch.name + "  ·  " + p.ch.service.label
                    + "  ·  " + qualityName(p.quality()) + (p.qualityOverride >= 0 ? " ✱" : "")));
            p.badge.setTextColor(on ? 0xFFFFFFFF : Ui.MUTED);
            GradientDrawable bg = Ui.rounded(on ? 0xD91E3A28 : 0xCC0D1117, Ui.dp(this, 8));
            bg.setStroke(Ui.dp(this, 1), on ? Ui.ACCENT : 0x33FFFFFF);
            p.badge.setBackground(bg);
        }
    }

    private void showHud() {
        styleBadges();
        hint.setVisibility(View.VISIBLE);
        for (Pane p : panes) p.badge.setVisibility(p.ch == null ? View.GONE : View.VISIBLE);
        main.removeCallbacks(hideHud);
        main.postDelayed(hideHud, HUD_MS);
    }

    private void setActive(int i) {
        active = i;
        layout();
        applySound();
        showHud();
    }

    /** Moves to the nearest stream in a direction. dir: 0 up, 1 right, 2 down, 3 left. */
    private void move(int dir) {
        int[][] r = rects();
        if (active >= r.length) return;
        float cx = r[active][0] + r[active][2] / 2f, cy = r[active][1] + r[active][3] / 2f;
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < r.length; i++) {
            if (i == active) continue;
            float x = r[i][0] + r[i][2] / 2f, y = r[i][1] + r[i][3] / 2f;
            float along = dir == 0 ? cy - y : dir == 2 ? y - cy : dir == 1 ? x - cx : cx - x;
            float across = dir == 0 || dir == 2 ? Math.abs(x - cx) : Math.abs(y - cy);
            if (along <= 1) continue;
            float score = along + across * 2;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best >= 0) setActive(best);
        else showHud();
    }

    // ---------------- choosing streams ----------------

    /** Picks a live stream: for a new pane (add) or to replace the highlighted one. */
    private void pick(boolean add) {
        if (add && panes.size() >= MAX) return;
        List<Channel> cached = liveCache != null && System.currentTimeMillis() - liveCachedAt < 120_000 ? liveCache : null;
        if (cached != null) {
            showPicker(cached, add);
            return;
        }
        Toast.makeText(this, "Finding live streams…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            List<Channel> list = loadLive(store);
            main.post(() -> {
                if (isFinishing()) return;
                liveCache = list;
                liveCachedAt = System.currentTimeMillis();
                showPicker(list, add);
            });
        });
    }

    /** Followed channels that are live, then what's live now; every service mixed. */
    static List<Channel> loadLive(Store store) {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        Map<Service, List<Store.Followed>> byService = new LinkedHashMap<>();
        for (Store.Followed f : store.allFollowed()) {
            if (!Provider.usable(f.service)) continue;
            List<Store.Followed> l = byService.get(f.service);
            if (l == null) byService.put(f.service, l = new ArrayList<>());
            l.add(f);
        }
        List<Future<List<Channel>>> followed = new ArrayList<>();
        for (Map.Entry<Service, List<Store.Followed>> e : byService.entrySet()) {
            followed.add(pool.submit(() -> Provider.of(e.getKey()).refresh(e.getValue())));
        }
        List<Future<List<Channel>>> live = new ArrayList<>();
        for (Provider p : Provider.readyOnes()) live.add(pool.submit(() -> Store.dropHidden(p.liveNow())));
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<Channel> fl = new ArrayList<>();
        for (Future<List<Channel>> f : followed) {
            try {
                for (Channel c : f.get(6, java.util.concurrent.TimeUnit.SECONDS)) if (c.live) fl.add(c);
            } catch (Exception ignored) {
            }
        }
        Collections.sort(fl, (a, b) -> Long.compare(b.viewers, a.viewers));
        for (Channel c : fl) if (seen.add(c.key().toLowerCase())) {
            c.bio = "following"; // marks it in the list below
            out.add(c);
        }
        List<List<Channel>> lists = new ArrayList<>();
        for (Future<List<Channel>> f : live) {
            try {
                lists.add(f.get(6, java.util.concurrent.TimeUnit.SECONDS));
            } catch (Exception ignored) {
            }
        }
        for (int i = 0; ; i++) {
            boolean any = false;
            for (List<Channel> l : lists) if (i < l.size()) {
                any = true;
                Channel c = l.get(i);
                if (seen.add(c.key().toLowerCase())) {
                    c.bio = "";
                    out.add(c);
                }
            }
            if (!any) break;
        }
        pool.shutdownNow();
        return out;
    }

    // Picker state: text typed, service shown (null = all), and search results for the text.
    private String query = "";
    private Service filter;
    private List<Channel> found = new ArrayList<>();
    private int searchGen;
    private Sheet picker;
    private final Runnable runSearch = this::search;

    private void showPicker(List<Channel> list, boolean add) {
        query = "";
        found = new ArrayList<>();
        Set<String> showing = new HashSet<>();
        for (Pane p : panes) if (p.ch != null) showing.add(p.ch.key().toLowerCase());
        picker = Sheet.show(this, add ? "Add a stream" : "Change stream", rows -> {
            List<Service> services = new ArrayList<>();
            for (Provider p : Provider.readyOnes()) services.add(p.service());
            rows.add(new Sheet.Row("🔀  Service", filter == null ? "All services" : filter.label, () -> {
                int i = filter == null ? -1 : services.indexOf(filter);
                filter = i + 1 >= services.size() ? null : services.get(i + 1);
                main.removeCallbacks(runSearch);
                if (!query.isEmpty()) main.post(runSearch);
            }, true));
            String q = query.toLowerCase();
            Set<String> added = new HashSet<>(showing);
            List<Channel> all = new ArrayList<>(list);
            all.addAll(found);
            for (Channel c : all) {
                if (filter != null && c.service != filter) continue;
                if (!q.isEmpty() && !c.name.toLowerCase().contains(q) && !c.login.toLowerCase().contains(q)) continue;
                if (!added.add(c.key().toLowerCase())) continue;
                String title = ("following".equals(c.bio) ? "★  " : "") + c.name + "  ·  " + c.service.label;
                String value = c.live ? Ui.join(c.viewers > 0 ? Ui.count(c.viewers) + " watching" : "Live", c.liveTitle) : "Offline";
                rows.add(new Sheet.Row(title, value, () -> {
                    if (!c.live && found.contains(c)) {
                        // Search results don't always know; check before giving it a pane.
                        Toast.makeText(this, c.name + " doesn't seem to be live; trying anyway…", Toast.LENGTH_SHORT).show();
                    }
                    if (add) addPane(c);
                    else panes.get(active).play(c);
                    showHud();
                }, false));
            }
        }).search("Search streamers on every service", text -> {
            query = text;
            main.removeCallbacks(runSearch);
            picker.refresh(); // instant: matching live streams
            if (!text.isEmpty()) main.postDelayed(runSearch, 450);
        });
    }

    /** Looks the typed name up on each service (or the chosen one). */
    private void search() {
        final String q = query;
        final int gen = ++searchGen;
        List<Provider> ps = new ArrayList<>();
        for (Provider p : Provider.readyOnes()) if (filter == null || p.service() == filter) ps.add(p);
        io.execute(() -> {
            List<Future<List<Channel>>> fs = new ArrayList<>();
            ExecutorService pool = Executors.newFixedThreadPool(4);
            for (Provider p : ps) fs.add(pool.submit(() -> p.search(q)));
            List<List<Channel>> lists = new ArrayList<>();
            for (Future<List<Channel>> f : fs) {
                try {
                    lists.add(f.get());
                } catch (Exception ignored) {
                }
            }
            pool.shutdown();
            List<Channel> live = new ArrayList<>(), off = new ArrayList<>();
            for (int i = 0; ; i++) {
                boolean any = false;
                for (List<Channel> l : lists) if (i < l.size()) {
                    any = true;
                    Channel c = l.get(i);
                    c.bio = "";
                    (c.live ? live : off).add(c);
                }
                if (!any) break;
            }
            live.addAll(off);
            main.post(() -> {
                if (gen != searchGen || picker == null) return;
                found = live;
                picker.refresh();
            });
        });
    }

    private void showOptions() {
        Pane p = panes.isEmpty() ? null : panes.get(active);
        Sheet.show(this, "Multi-view", rows -> {
            if (focusLayout && panes.size() > 1 && active != mainPane) {
                rows.add(new Sheet.Row("⭐  Put in main view", p != null && p.ch != null ? p.ch.name : null, () -> {
                    mainPane = active;
                    layout();
                    showHud();
                }, false));
            }
            rows.add(new Sheet.Row("📺  Change stream", "Followed and live channels, every service", () -> pick(false), false));
            if (panes.size() < MAX) rows.add(new Sheet.Row("➕  Add stream", panes.size() + " of " + MAX + " streams", () -> pick(true), false));
            if (panes.size() > 1) rows.add(new Sheet.Row("➖  Remove this stream", null, this::removeActive, false));
            if (panes.size() > 1) rows.add(new Sheet.Row("📐  Layout", focusLayout ? "Focus · one large, rest on side" : "Grid · equal tiles", () -> {
                focusLayout = !focusLayout;
                store.setMultiFocus(focusLayout);
                mainPane = active;
                layout();
                showHud();
            }, true));
            if (panes.size() >= 2) rows.add(new Sheet.Row("💾  Save this line-up", "Reopen these streams together", this::saveLineupSheet, false));
            List<Store.Lineup> saved = store.lineups();
            if (!saved.isEmpty()) rows.add(new Sheet.Row("📋  Saved line-ups", saved.size() + " saved", this::lineupsSheet, false));
            int chosen = store.multiQuality();
            rows.add(new Sheet.Row("🎚  Quality, all streams", chosen < 0 ? "Auto · " + qualityName(autoQuality(panes.size())) + " with " + panes.size() + " streams" : qualityName(chosen), () -> {
                int i = chosen < 0 ? -1 : indexOf(QUALITIES, chosen);
                store.setMultiQuality(i + 1 >= QUALITIES.length ? -1 : QUALITIES[i + 1]);
                applyQuality();
            }, true));
            if (p != null) rows.add(new Sheet.Row("🎚  Quality, this stream", p.qualityOverride < 0 ? "Same as the others" : qualityName(p.qualityOverride), () -> {
                int i = p.qualityOverride < 0 ? -1 : indexOf(QUALITIES, p.qualityOverride);
                p.qualityOverride = i + 1 >= QUALITIES.length ? -1 : QUALITIES[i + 1];
                p.capQuality();
                styleBadges();
            }, true));
            rows.add(new Sheet.Row(allMuted ? "🔊  Unmute sound" : "🔇  Mute all streams", null, () -> {
                allMuted = !allMuted;
                applySound();
                showHud();
            }, true));
            rows.add(new Sheet.Row("🌙  Sleep timer", SleepTimer.label(), SleepTimer::next, true));
            if (p != null && p.ch != null) {
                Channel c = p.ch;
                rows.add(new Sheet.Row("⛶  Watch this one full screen", c.name, this::exitKeeping, false));
                rows.add(new Sheet.Row("⏮  Watch from the start", c.name, () -> Ui.watchFromStart(this, c, store, io, main), false));
                boolean fol = store.isFollowed(c);
                rows.add(new Sheet.Row(fol ? "★  Unfollow" : "☆  Follow", c.name, () -> {
                    if (fol) store.unfollow(c);
                    else store.follow(c);
                }, true));
            }
            rows.add(new Sheet.Row("✕  Exit multi-view", null, this::exitKeeping, false));
        });
    }

    private String saveName = "";
    private Sheet saveSheet;

    private String defaultLineupName() {
        StringBuilder b = new StringBuilder();
        for (Pane p : panes) {
            if (p.ch == null) continue;
            if (b.length() > 0) b.append(" + ");
            b.append(p.ch.name);
        }
        return b.length() == 0 ? "Line-up" : b.toString();
    }

    private void saveLineupSheet() {
        saveName = "";
        final String def = defaultLineupName();
        saveSheet = Sheet.show(this, "Save line-up", rows -> {
            String name = saveName.isEmpty() ? def : saveName;
            rows.add(new Sheet.Row("💾  Save as \"" + name + "\"", (focusLayout ? "Focus" : "Grid") + " · " + panes.size() + " streams", () -> {
                Store.Lineup l = new Store.Lineup();
                l.name = name;
                l.focus = focusLayout;
                for (Pane x : panes) if (x.ch != null) l.channels.add(x.ch);
                store.saveLineup(l);
                Toast.makeText(this, "Saved line-up \"" + name + "\"", Toast.LENGTH_SHORT).show();
            }, false));
        }).search("Name (optional — or type from phone)", text -> {
            saveName = text;
            if (saveSheet != null) saveSheet.refresh();
        });
    }

    private void lineupsSheet() {
        Sheet.show(this, "Saved line-ups", rows -> {
            List<Store.Lineup> all = store.lineups();
            for (Store.Lineup l : all) {
                rows.add(new Sheet.Row("▶  " + l.name, (l.focus ? "Focus" : "Grid") + " · " + l.channels.size() + " streams", () -> loadLineup(l), false));
            }
            if (!all.isEmpty()) {
                rows.add(new Sheet.Row("🗑  Delete a line-up", null, this::deleteLineupSheet, false));
            }
        });
    }

    private void deleteLineupSheet() {
        Sheet.show(this, "Delete line-up", rows -> {
            for (Store.Lineup l : store.lineups()) {
                rows.add(new Sheet.Row("🗑  " + l.name, l.channels.size() + " streams", () -> {
                    store.deleteLineup(l.name);
                    Toast.makeText(this, "Deleted \"" + l.name + "\"", Toast.LENGTH_SHORT).show();
                }, true));
            }
        });
    }

    private int lineupIdx = -1;

    private void cycleLineup(int dir) {
        List<Store.Lineup> all = store.lineups();
        if (all.isEmpty()) return;
        lineupIdx = (lineupIdx + dir + all.size()) % all.size();
        Store.Lineup l = all.get(lineupIdx);
        Toast.makeText(this, "Line-up: " + l.name, Toast.LENGTH_SHORT).show();
        loadLineup(l);
    }

    /** Opens a quick channel switcher over a live stream (or zaps directly to the next/prev live channel). */
    static void pickToSwitch(Activity a, Channel current, Store store, Handler main) {
        if (current == null) return;
        List<Channel> cached = liveCache != null && System.currentTimeMillis() - liveCachedAt < 120_000 ? new ArrayList<>(liveCache) : null;
        final List<Channel> initial = new ArrayList<>();
        if (cached != null) {
            initial.addAll(cached);
        } else {
            Set<String> seen = new HashSet<>();
            for (Store.Followed f : store.allFollowed()) {
                if (!Provider.usable(f.service)) continue;
                Channel c = new Channel();
                c.service = f.service;
                c.id = f.id;
                c.login = f.id;
                c.name = f.name;
                c.avatar = f.avatar;
                c.bio = "following";
                if (seen.add(c.key().toLowerCase())) initial.add(c);
            }
        }
        final boolean[] loading = {cached == null};
        final List<Channel>[] listRef = new List[]{initial};
        final String curKey = current.key().toLowerCase();
        Sheet sheet = Sheet.show(a, "Switch channel", rows -> {
            if (loading[0]) rows.add(new Sheet.Row("⏳  Checking who's live…", null, () -> {}, true));
            Set<String> seen = new HashSet<>();
            seen.add(curKey);
            for (Channel c : listRef[0]) {
                if (!seen.add(c.key().toLowerCase())) continue;
                String title = ("following".equals(c.bio) ? "★  " : "") + c.name + "  ·  " + c.service.label;
                String value = c.live ? Ui.join(c.viewers > 0 ? Ui.count(c.viewers) + " watching" : "Live", c.liveTitle) : "Followed";
                rows.add(new Sheet.Row(title, value, () -> {
                    Ui.openLive(a, c);
                    a.finish();
                }, false));
            }
        });
        if (cached == null) {
            pickerPool.execute(() -> {
                List<Channel> fresh = loadLive(store);
                main.post(() -> {
                    liveCache = fresh;
                    liveCachedAt = System.currentTimeMillis();
                    loading[0] = false;
                    if (a.isFinishing() || sheet.getParent() == null) return;
                    listRef[0] = fresh;
                    sheet.refresh();
                });
            });
        }
    }

    /** Zaps directly to the next (+1) or previous (-1) live stream in the cache (or opens the switcher if none cached yet). */
    static void zap(Activity a, Channel current, int dir, Store store, Handler main) {
        if (current == null) return;
        List<Channel> live = new ArrayList<>();
        if (liveCache != null && System.currentTimeMillis() - liveCachedAt < 180_000) {
            for (Channel c : liveCache) if (c.live) live.add(c);
        }
        if (live.size() < 2) {
            pickToSwitch(a, current, store, main);
            return;
        }
        int idx = -1;
        for (int i = 0; i < live.size(); i++) if (live.get(i).key().equalsIgnoreCase(current.key())) { idx = i; break; }
        int next = idx < 0 ? 0 : (idx + dir + live.size()) % live.size();
        Channel target = live.get(next);
        Toast.makeText(a, target.name + " · " + target.service.label, Toast.LENGTH_SHORT).show();
        Ui.openLive(a, target);
        a.finish();
    }

    private void loadLineup(Store.Lineup l) {
        for (Pane p : panes) {
            p.stop();
            root.removeView(p.box);
        }
        panes.clear();
        focusLayout = l.focus;
        store.setMultiFocus(focusLayout);
        for (int i = 0; i < l.channels.size() && panes.size() < MAX; i++) {
            addPane(l.channels.get(i));
        }
        active = 0;
        mainPane = 0;
        layout();
        applySound();
        showHud();
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    // ---------------- keys & lifecycle ----------------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (Sheet.key(this, e)) return true;
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) move(k == KeyEvent.KEYCODE_DPAD_UP ? 0 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 2 : 3);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down) {
                    if (e.getRepeatCount() > 0 && !longPressed) {
                        longPressed = true;
                        showOptions();
                        longPressed = false; // the release goes to the panel
                    }
                } else if (!e.isCanceled()) {
                    pick(false);
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && e.getRepeatCount() == 0) showOptions();
                return true;
            case KeyEvent.KEYCODE_VOLUME_MUTE:
                if (down && e.getRepeatCount() == 0) {
                    allMuted = !allMuted;
                    applySound();
                    showHud();
                }
                return true;
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (down && e.getRepeatCount() == 0) cycleLineup(k == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1);
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down && e.getRepeatCount() == 0) exitKeeping();
                return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void reportNow() {
        StringBuilder names = new StringBuilder();
        for (Pane p : panes) {
            if (p.ch == null) continue;
            if (names.length() > 0) names.append(" · ");
            names.append(p.ch.name);
        }
        Pane cur = panes.isEmpty() || active >= panes.size() ? null : panes.get(active);
        String url = cur != null && cur.ch != null ? QrActivity.link(cur.ch) : "";
        PhoneLink.setNow(this, "Multi-view (" + panes.size() + " streams)", names.toString(), "Multi-view", true, url);
    }

    @Override
    protected void onStop() {
        super.onStop();
        stats.stop();
        PhoneLink.clearNow(this);
        for (Pane p : panes) p.pause(true);
    }

    @Override
    protected void onStart() {
        super.onStart();
        stats.start();
        reportNow();
        for (Pane p : panes) p.pause(false);
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        for (Pane p : panes) p.stop();
        super.onDestroy();
    }
}
