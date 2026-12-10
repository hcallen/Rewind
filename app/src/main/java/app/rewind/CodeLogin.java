package app.rewind;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Sign in to Twitch or YouTube with a code entered on a phone or computer. */
public class CodeLogin extends Activity {
    static final String EXTRA_SERVICE = "service";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Service service;
    private OAuth auth;
    private OAuth.DeviceCode code;
    private TextView url, codeView, status;
    private android.widget.ImageView qr;
    private boolean done;

    static void open(Context c, Service s) {
        c.startActivity(new Intent(c, CodeLogin.class).putExtra(EXTRA_SERVICE, s.name()));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        Ui.fullScreenBg(this);
        service = Service.of(getIntent().getStringExtra(EXTRA_SERVICE));
        auth = service == Service.TWITCH ? ((TwitchProvider) Provider.of(service)).auth() : ((YouTubeProvider) Provider.of(service)).auth();

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.dp(this, 48), Ui.dp(this, 24), Ui.dp(this, 48), Ui.dp(this, 24));
        TextView title = Ui.text(this, "Sign in to " + service.label, 26, Ui.TEXT, true);
        col.addView(title);
        TextView step = Ui.text(this, "On your phone or computer, go to", 16, Ui.MUTED, false);
        step.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 4));
        col.addView(step);
        url = Ui.text(this, "…", 22, Ui.TEXT, true);
        col.addView(url);
        TextView step2 = Ui.text(this, "and enter this code", 16, Ui.MUTED, false);
        step2.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 4));
        col.addView(step2);
        codeView = Ui.text(this, "", 44, service.color, true);
        codeView.setLetterSpacing(0.12f);
        col.addView(codeView);
        qr = new android.widget.ImageView(this);
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(Ui.dp(this, 140), Ui.dp(this, 140));
        qp.topMargin = Ui.dp(this, 18);
        col.addView(qr, qp);
        TextView scan = Ui.text(this, "or scan this with your phone", 14, Ui.MUTED, false);
        scan.setPadding(0, Ui.dp(this, 6), 0, 0);
        col.addView(scan);
        status = Ui.text(this, "Getting a code…", 15, Ui.MUTED, false);
        status.setPadding(0, Ui.dp(this, 20), 0, 0);
        col.addView(status);
        setContentView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        start();
    }

    private void start() {
        io.execute(() -> {
            try {
                OAuth.DeviceCode c = auth.start();
                main.post(() -> {
                    code = c;
                    url.setText(c.verifyUrl.replaceFirst("^https?://(www\\.)?", "").replaceFirst("\\?.*$", ""));
                    codeView.setText(c.userCode);
                    String link = c.verifyUrlComplete != null ? c.verifyUrlComplete : c.verifyUrl;
                    if (link != null) qr.setImageBitmap(PhoneLink.qr(link, Ui.dp(this, 140)));
                    status.setText("Waiting for you to enter the code… (Back cancels)");
                    main.postDelayed(this::poll, c.intervalSec * 1000L);
                });
            } catch (Exception e) {
                main.post(() -> status.setText("Couldn't start sign-in: " + e.getMessage()));
            }
        });
    }

    private void poll() {
        if (done || isFinishing() || code == null) return;
        if (System.currentTimeMillis() > code.expiresAt) {
            status.setText("The code expired. Getting a new one…");
            start();
            return;
        }
        io.execute(() -> {
            try {
                if (!auth.poll(code)) {
                    main.postDelayed(this::poll, code.intervalSec * 1000L);
                    return;
                }
                done = true;
                main.post(() -> status.setText("Signed in. Getting the channels you follow…"));
                Provider p = Provider.of(service);
                if (p instanceof TwitchProvider) ((TwitchProvider) p).loadMe();
                else ((YouTubeProvider) p).loadMe();
                String msg;
                try {
                    List<Store.Followed> list = p.accountFollows();
                    new Store(this).setAccountFollowed(service, list);
                    msg = "Signed in to " + service.label + " · " + list.size() + " followed channel" + (list.size() == 1 ? "" : "s") + " added";
                } catch (Exception e) {
                    msg = "Signed in to " + service.label + ", but couldn't read your followed channels (" + e.getMessage() + ")";
                }
                final String m = msg;
                main.post(() -> {
                    Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                    finish();
                });
            } catch (Exception e) {
                main.post(() -> status.setText(e.getMessage() + " Press Back and try again."));
            }
        });
    }

    @Override
    protected void onDestroy() {
        done = true;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        super.onDestroy();
    }
}
