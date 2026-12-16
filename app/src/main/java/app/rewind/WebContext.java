package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.MutableContextWrapper;

/**
 * The context every web page on a screen is made with. Android 14's UI mode service keeps whoever asks for it for
 * good, and a web page asks with its own context: asking as the app keeps closed screens from staying in memory.
 * (It can also be moved to another screen, for Twitch's kept player.)
 */
final class WebContext extends MutableContextWrapper {
    WebContext(Activity a) {
        super(a);
    }

    @Override
    public Object getSystemService(String name) {
        Context app = Provider.app;
        return app != null && asApp(name) ? app.getSystemService(name) : super.getSystemService(name);
    }

    static boolean asApp(String service) {
        return Context.UI_MODE_SERVICE.equals(service);
    }

    /**
     * What every page Rewind opens is set up with, in one place: the site's scripts and its own storage on, and no
     * reading the device's files or other apps' content (no page needs them: the players' own pages come from
     * https://localhost/). Each page adds what only it needs.
     */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    static android.webkit.WebView page(android.webkit.WebView w) {
        android.webkit.WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        return w;
    }

    /** Lets a page go for good: off the screen, stopped, emptied and freed. */
    static void destroy(android.webkit.WebView w) {
        if (w == null) return;
        if (w.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) w.getParent()).removeView(w);
        w.stopLoading();
        w.loadUrl("about:blank");
        w.destroy();
    }
}
