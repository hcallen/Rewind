package app.rewind;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sign in on Kick's or Rumble's own website inside the app. The session stays in the app's web
 * cookies; once signed in, the channels the account follows are added to Following.
 */
public class WebLogin extends Activity {
    static final String EXTRA_SERVICE = "service";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Service service;
    private WebView web;
    private PagePointer pointer;
    private TextView hint;
    private boolean done, checking;
    private String lastCookies = "";

    static void open(Context c, Service s) {
        c.startActivity(new Intent(c, WebLogin.class).putExtra(EXTRA_SERVICE, s.name()));
    }

    static void clearCookies(String site) {
        CookieManager cm = CookieManager.getInstance();
        String all = cm.getCookie(site);
        if (all != null) {
            for (String part : all.split(";")) {
                String name = part.trim().split("=", 2)[0];
                if (name.isEmpty()) continue;
                String host = android.net.Uri.parse(site).getHost();
                cm.setCookie(site, name + "=; Max-Age=0; Path=/");
                cm.setCookie(site, name + "=; Max-Age=0; Path=/; Domain=." + host);
            }
        }
        cm.flush();
    }

    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            if (done) return;
            main.postDelayed(this, 1500);
            String now = CookieManager.getInstance().getCookie(site());
            if (now == null) now = "";
            if (checking || now.equals(lastCookies)) return;
            lastCookies = now;
            if (service == Service.KICK) {
                if (KickProvider.sessionToken() != null) finishSignIn();
                return;
            }
            checking = true;
            io.execute(() -> {
                boolean ok = ((RumbleProvider) Provider.of(Service.RUMBLE)).checkSignedIn();
                main.post(() -> {
                    checking = false;
                    if (ok && !done) finishSignIn();
                });
            });
        }
    };

    private String site() {
        return service == Service.KICK ? KickProvider.SITE : RumbleProvider.SITE;
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Provider.init(this);
        service = Service.of(getIntent().getStringExtra(EXTRA_SERVICE));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient());
        web.setFocusable(false);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pointer = new PagePointer(this, web);
        root.addView(pointer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hint = Ui.text(this, "Sign in to " + service.label + " · arrows move the pointer · OK clicks · Back cancels", 14, 0xFFFFFFFF, false);
        hint.setBackground(Ui.rounded(0xE6000000, Ui.dp(this, 8)));
        hint.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hp.bottomMargin = Ui.dp(this, 16);
        root.addView(hint, hp);

        setContentView(root);
        root.post(() -> pointer.centre());
        String c = CookieManager.getInstance().getCookie(site());
        lastCookies = c == null ? "" : c;
        web.loadUrl(service == Service.KICK ? KickProvider.SITE + "/" : RumbleProvider.SITE + "/login.php");
        main.postDelayed(check, 1500);
    }

    private void finishSignIn() {
        done = true;
        CookieManager.getInstance().flush();
        hint.setText("Signed in. Getting the channels you follow…");
        pointer.setVisibility(View.GONE);
        Store store = new Store(this);
        io.execute(() -> {
            String msg;
            try {
                List<Store.Followed> list = Provider.of(service).accountFollows();
                store.setAccountFollowed(service, list);
                msg = "Signed in to " + service.label + " · " + list.size() + " followed channel" + (list.size() == 1 ? "" : "s") + " added";
            } catch (Exception e) {
                msg = "Signed in to " + service.label + ", but couldn't read your followed channels (" + e.getMessage() + ")";
            }
            final String m = msg;
            main.post(() -> {
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                finish();
            });
        });
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (done) return true;
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (web.canGoBack()) web.goBack();
                else finish();
            }
            return true;
        }
        if (pointer.handleKey(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
