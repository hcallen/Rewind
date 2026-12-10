package app.rewind;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chat beside a live stream: each site's own pop-out chat page, so it looks and behaves like the
 * site's chat and needs nothing extra.
 */
final class LiveChat {
    static final int WIDTH_DP = 320;
    private final Activity a;
    private final ExecutorService io;
    private final Handler main;
    private WebView web;
    private View video;
    private String loaded;

    LiveChat(Activity a, ExecutorService io, Handler main) {
        this.a = a;
        this.io = io;
        this.main = main;
    }

    /** Puts the chat at the right of `outer`; `video` gets narrower while the chat shows. */
    @SuppressLint("SetJavaScriptEnabled")
    void attach(FrameLayout outer, View video) {
        this.video = video;
        web = new WebView(a);
        web.setBackgroundColor(0xFF0E0E10);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.setFocusable(false);
        web.setVisibility(View.GONE);
        outer.addView(web, new FrameLayout.LayoutParams(Ui.dp(a, WIDTH_DP), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
    }

    /** Shows (or hides) chat for the channel's current stream. */
    void show(Channel c, boolean on) {
        if (web == null) return;
        if (!on || c == null || !c.live) {
            setVisible(false);
            return;
        }
        io.execute(() -> {
            String url = url(c);
            main.post(() -> {
                if (web == null) return;
                if (url == null) {
                    setVisible(false);
                    return;
                }
                if (!url.equals(loaded)) {
                    loaded = url;
                    web.loadUrl(url);
                }
                setVisible(true);
            });
        });
    }

    boolean visible() {
        return web != null && web.getVisibility() == View.VISIBLE;
    }

    private void setVisible(boolean on) {
        web.setVisibility(on ? View.VISIBLE : View.GONE);
        if (video != null) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) video.getLayoutParams();
            lp.rightMargin = on ? Ui.dp(a, WIDTH_DP) : 0;
            video.setLayoutParams(lp);
        }
    }

    private static String url(Channel c) {
        try {
            switch (c.service) {
                case KICK:
                    return "https://kick.com/popout/" + J.first(c.login, c.id) + "/chat";
                case TWITCH:
                    return "https://www.twitch.tv/popout/" + c.login + "/chat?darkpopout";
                case YOUTUBE:
                    return c.liveVideoId.isEmpty() ? null : "https://www.youtube.com/live_chat?v=" + c.liveVideoId + "&dark_theme=1";
                case RUMBLE: {
                    if (c.liveVideoId.isEmpty()) return null;
                    String page = c.liveVideoId.startsWith("http") ? c.liveVideoId : RumbleProvider.SITE + (c.liveVideoId.startsWith("/") ? "" : "/") + c.liveVideoId;
                    Matcher m = Pattern.compile("\"video_id\":(\\d+)").matcher(Http.getString(page, null));
                    return m.find() ? RumbleProvider.SITE + "/chat/popup/" + m.group(1) : null;
                }
                default:
                    return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    void release() {
        if (web != null) {
            web.destroy();
            web = null;
        }
    }
}
