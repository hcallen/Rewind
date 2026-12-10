package app.rewind;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Rewind opens again by itself after it's updated or reinstalled. */
public final class ReopenAfterUpdate extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        try {
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Exception ignored) {
            // Android may refuse to open an app from the background; it then opens next time as usual.
        }
    }
}
