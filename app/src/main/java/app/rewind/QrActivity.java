package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A link as a QR code: point a phone's camera at it to carry on watching there. */
public class QrActivity extends Activity {
    private static final String EXTRA_TITLE = "title", EXTRA_URL = "url";

    static void open(Context c, String title, String url) {
        c.startActivity(new Intent(c, QrActivity.class).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_URL, url));
    }

    /** The page for a past stream at a moment, on its own site. */
    static String link(Video v, long posMs) {
        long s = Math.max(0, posMs / 1000);
        switch (v.service) {
            case KICK:
                return KickProvider.SITE + "/" + J.first(v.channelLogin, v.channelId) + "/videos/" + v.id;
            case TWITCH:
                return "https://www.twitch.tv/videos/" + v.id + (s > 0 ? "?t=" + (s / 3600) + "h" + (s / 60 % 60) + "m" + (s % 60) + "s" : "");
            case YOUTUBE:
                return "https://youtu.be/" + v.id + (s > 0 ? "?t=" + s : "");
            case RUMBLE:
                return v.id.startsWith("v") ? RumbleProvider.SITE + "/" + v.id + (s > 0 ? "?start=" + s : "") : RumbleProvider.SITE + "/" + v.channelLogin;
            case BITCHUTE:
                return BitChuteProvider.videoLink(v.id);
            case ODYSEE:
                return OdyseeProvider.SITE + "/" + (v.channelLogin.startsWith("@") ? v.channelLogin + "/" : "") + v.id + (s > 0 ? "?t=" + s : "");
            default:
                return "";
        }
    }

    /** A live channel's page. */
    static String link(Channel c) {
        switch (c.service) {
            case KICK:
                return KickProvider.SITE + "/" + J.first(c.login, c.id);
            case TWITCH:
                return "https://www.twitch.tv/" + c.login;
            case YOUTUBE:
                return c.liveVideoId.isEmpty() ? "https://www.youtube.com/channel/" + c.id + "/live" : "https://youtu.be/" + c.liveVideoId;
            case RUMBLE:
                return RumbleProvider.SITE + "/" + J.first(c.login, c.id);
            case ODYSEE:
                return OdyseeProvider.SITE + "/" + J.first(c.login, c.id) + (c.liveVideoId.isEmpty() ? "" : "/" + c.liveVideoId);
            case VAUGHN:
                return VaughnProvider.SITE + "/" + c.id;
            case BITCHUTE:
                return c.liveVideoId.isEmpty() ? BitChuteProvider.SITE + "/channel/" + J.first(c.login, c.id) + "/" : BitChuteProvider.videoLink(c.liveVideoId);
            default:
                return "";
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null || url.isEmpty()) {
            finish();
            return;
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(0xF0101317);
        col.addView(Ui.text(this, "Open on your phone", 26, Ui.ACCENT, true));
        TextView t = Ui.text(this, getIntent().getStringExtra(EXTRA_TITLE), 16, Ui.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 60), Ui.dp(this, 6), Ui.dp(this, 60), Ui.dp(this, 14));
        col.addView(t);
        ImageView qr = new ImageView(this);
        qr.setImageBitmap(PhoneLink.qr(url, Ui.dp(this, 260)));
        col.addView(qr, new LinearLayout.LayoutParams(Ui.dp(this, 260), Ui.dp(this, 260)));
        TextView u = Ui.text(this, url, 14, Ui.MUTED, false);
        u.setGravity(Gravity.CENTER);
        u.setPadding(Ui.dp(this, 40), Ui.dp(this, 14), Ui.dp(this, 40), 0);
        col.addView(u);
        col.addView(Ui.text(this, "Point your phone's camera at the code · Back returns", 14, Ui.MUTED, false));
        setContentView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }
}
