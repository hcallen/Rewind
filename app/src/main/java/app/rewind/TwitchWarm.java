package app.rewind;

import android.app.Activity;
import android.content.MutableContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebView;

/**
 * Twitch's live player takes seconds to load on a TV (it's the whole Twitch site), but switching channel in one
 * that's loaded takes about two. So a closed Twitch live stream's player is kept, paused and muted, for a few
 * minutes, and the next Twitch live stream takes it over instead of loading a new one. Main thread only.
 */
final class TwitchWarm {
    private static final long KEEP_MS = 5 * 60_000L;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static WebView kept;
    private static final Runnable expire = TwitchWarm::drop;

    private TwitchWarm() {
    }

    /** A new player's WebView, made so it can later be moved to another screen. */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    static WebView make(Activity a) {
        WebView w = new WebView(new WebContext(a));
        EvenVolume.add(w); // in every frame of every page it loads
        Embed.everyFrame(w, Embed.TWITCH_AD_OVERLAY);
        Embed.everyFrame(w, Embed.YOUTUBE_FRAME); // YouTube's 720p60 and 1080p60 on the Fire TV, and its Stream health
        android.webkit.WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        return w;
    }

    /** The kept player, now belonging to this screen, or null when there isn't one. */
    static WebView take(Activity a) {
        WebView w = kept;
        if (w == null) return null;
        kept = null;
        main.removeCallbacks(expire);
        if (!(w.getContext() instanceof MutableContextWrapper)) {
            w.destroy();
            return null;
        }
        ((MutableContextWrapper) w.getContext()).setBaseContext(a);
        w.onResume();
        return w;
    }

    /** Keeps a Twitch live player that has loaded (true), or says no (false: the caller destroys it). */
    static boolean keep(WebView w, boolean lowMemory) {
        if (lowMemory || !(w.getContext() instanceof MutableContextWrapper)) return false;
        drop();
        if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
        w.evaluateJavascript("(function(){var r=window.__rw;if(r){r.mute(true);r.pause();}})()", null);
        w.setWebViewClient(new android.webkit.WebViewClient());
        w.setWebChromeClient(null);
        w.onPause();
        ((MutableContextWrapper) w.getContext()).setBaseContext(Provider.app);
        kept = w;
        main.postDelayed(expire, KEEP_MS);
        return true;
    }

    /** Lets the kept player go (memory is short, or it's been a while). */
    static void drop() {
        main.removeCallbacks(expire);
        WebView w = kept;
        kept = null;
        if (w == null) return;
        w.loadUrl("about:blank");
        w.destroy();
    }
}
