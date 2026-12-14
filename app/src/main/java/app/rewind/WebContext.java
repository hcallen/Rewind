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
}
