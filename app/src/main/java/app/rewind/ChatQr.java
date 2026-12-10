package app.rewind;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A small QR code in the corner of a live stream: scan it to open the channel on your phone (in
 * the Kick, Twitch or YouTube app if it's installed) and chat there while watching on the TV.
 */
final class ChatQr {
    private final Activity a;
    private final LinearLayout card;
    private final ImageView code;
    private final TextView label;
    private String shownFor = "";

    ChatQr(Activity a, FrameLayout root) {
        this.a = a;
        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Ui.rounded(0xE6101317, Ui.dp(a, 12)));
        card.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 8));
        code = new ImageView(a);
        card.addView(code, new LinearLayout.LayoutParams(Ui.dp(a, 120), Ui.dp(a, 120)));
        label = Ui.text(a, "", 12, Ui.TEXT, true);
        label.setGravity(Gravity.CENTER);
        label.setMaxWidth(Ui.dp(a, 130));
        label.setPadding(0, Ui.dp(a, 6), 0, 0);
        card.addView(label);
        card.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.setMargins(0, Ui.dp(a, 24), Ui.dp(a, 24), 0);
        root.addView(card, lp);
    }

    /** Shows the code for this channel when the setting is on (and it's live); hides it otherwise. */
    void update(Channel c, Store store) {
        boolean on = store.chatQr() && c != null && c.service != null;
        if (!on) {
            card.setVisibility(View.GONE);
            return;
        }
        String url = QrActivity.link(c);
        if (!url.equals(shownFor)) {
            shownFor = url;
            code.setImageBitmap(PhoneLink.qr(url, Ui.dp(a, 120)));
        }
        label.setText("Scan to chat\n" + c.name);
        card.setVisibility(View.VISIBLE);
        card.bringToFront();
    }
}
