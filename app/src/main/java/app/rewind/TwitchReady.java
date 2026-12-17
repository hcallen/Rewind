package app.rewind;

import android.app.Activity;
import android.content.MutableContextWrapper;
import android.os.Handler;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

/**
 * Twitch's live player can only go back to live after a pause, so the stream's recording carries on instead, and its
 * page takes 15 to 25 seconds to start on a TV. So while a live stream is paused, that page is loaded ahead: silent,
 * held at the right moment, behind the paused picture. One at a time; main thread only.
 */
final class TwitchReady {
    private static final long TAKE_WITHIN_MS = 10_000;

    /** Holding the page's video at the paused moment: how, how often it's looked at, and for how long at most. */
    static final class Hold {
        /** How often the page is looked at until its video is held, then while it stays held (it can start playing again by itself). */
        static final long UNHELD_MS = 400, HELD_MS = 3000;
        /** A pause longer than this lets the page go (it holds a whole Twitch page in memory); playing again then loads the recording as usual. */
        static final long SPARE_MS = 10 * 60_000L;
        /** Holds the video once it plays; answers whether it is held now. */
        static final String JS = "(function(){var vs=document.getElementsByTagName('video');"
                + "for(var i=0;i<vs.length;i++){var v=vs[i];if(!v.paused&&v.readyState>2){window.__rwHeld=v;" + WebStream.TWITCH_PLAY_JS + "(v,false);}}"
                + "var h=window.__rwHeld;return !!(h&&h.isConnected&&h.paused);})()";

        private Hold() {
        }

        /** When to look at the page again: quickly until its video is held, every few seconds after. */
        static long againIn(boolean held) {
            return held ? HELD_MS : UNHELD_MS;
        }
    }
    private static final String GO_JS = "(function(m){var v=window.__rwHeld;window.__rwPress=0;if(v&&v.isConnected){v.muted=m;" + WebStream.TWITCH_PLAY_JS + "(v,true);}})(%b)";

    private static final Handler main = App.MAIN;
    private static WebView web;
    private static Object owner;
    private static String id = "";
    /** What the page's trimming function ({@link WebStream#TWITCH_VOD_POLL_JS}) is called with as it loads: leaves only its video. */
    private static String look = "";
    private static boolean handingOver;
    private static final Runnable hold = new Runnable() {
        @Override
        public void run() {
            final WebView w = web;
            if (w == null) return;
            main.postDelayed(this, Hold.againIn(false));
            w.evaluateJavascript(Hold.JS, r -> {
                if (web != w || !"true".equals(r)) return;
                main.removeCallbacks(this); // held: no need to keep asking several times a second
                main.postDelayed(this, Hold.againIn(true));
            });
            Embed.call(w, "", WebStream.VOD_FN, WebStream.TWITCH_VOD_POLL_JS, look, null);
            w.evaluateJavascript(WebStream.GATE_JS, null);
        }
    };
    private static final Runnable expire = TwitchReady::drop;

    private TwitchReady() {
    }

    /** Loads {@code v}'s page at {@code ms} behind {@code front}; {@code trim} is run on it to leave only its video. */
    static void prepare(Activity a, Object by, WebView front, Video v, long ms, String trim) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO) || !(front.getParent() instanceof FrameLayout)) return;
        drop();
        web = TwitchWarm.make(a);
        WebViewCompat.setAudioMuted(web, true);
        web.setWebViewClient(new RewindWebClient(TwitchReady::gone));
        web.setFocusable(false);
        web.setBackgroundColor(0xFF000000);
        owner = by;
        id = v.id;
        look = trim;
        // On screen but covered: a page that isn't shown doesn't start its video.
        ((FrameLayout) front.getParent()).addView(web, 0, new FrameLayout.LayoutParams((FrameLayout.LayoutParams) front.getLayoutParams()));
        main.postDelayed(hold, Hold.againIn(false));
        main.postDelayed(expire, Hold.SPARE_MS);
        web.loadUrl(WebStream.vodUrl(v, ms));
    }

    static boolean has(Object by) {
        return web != null && owner == by && !WebContext.isGone(web);
    }

    /** The page loaded for this recording, or null. The caller shows it, then lets it {@link #go}. */
    @android.annotation.SuppressLint("RequiresFeature") // there's only a page when the feature is there
    static WebView take(Activity a, Video v) {
        if (WebContext.isGone(web)) { // its renderer went a moment ago (already freed): its owner hasn't heard yet
            web = null;
            forget();
        }
        if (web == null || !id.equals(v.id)) return null;
        WebView w = web;
        web = null;
        forget();
        WebContext.unparent(w);
        ((MutableContextWrapper) w.getContext()).setBaseContext(a);
        WebViewCompat.setAudioMuted(w, false);
        return w;
    }

    /** Plays what was held, once the page is on screen again (while it's off, the player pauses). */
    static void go(WebView w, boolean muted) {
        w.evaluateJavascript(String.format(java.util.Locale.ROOT, GO_JS, muted), null);
    }

    /** Play was pressed: the page is about to take over, so it's no longer a spare to let go when memory is short. */
    static void handOver(Object by) {
        if (!has(by)) return;
        handingOver = true;
        main.removeCallbacks(expire);
        main.postDelayed(expire, TAKE_WITHIN_MS);
    }

    /** Memory is short: the paused live player goes first (it could only play on at live), and this page only after it. */
    static void trim() {
        if (web == null || handingOver || (owner instanceof WebStream && ((WebStream) owner).letLiveGo())) return;
        drop();
    }

    /** {@code by} is closing: its page goes too, unless the recording is about to take it over. */
    static void leave(Object by, boolean toRecording) {
        if (!has(by)) return;
        if (toRecording) handOver(by);
        else drop();
    }

    /** The page's renderer went away (it's freed already): there's nothing loaded ahead, so playing loads the recording as usual. */
    static void gone(WebView w) {
        if (w != web) return;
        web = null;
        forget();
    }

    static void drop() {
        WebView w = web;
        web = null;
        forget();
        WebContext.destroy(w);
    }

    private static void forget() {
        main.removeCallbacks(hold);
        main.removeCallbacks(expire);
        owner = null;
        id = "";
        handingOver = false;
    }
}
