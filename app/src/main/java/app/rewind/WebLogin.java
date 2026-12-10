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
    private PhoneLink phone;

    /** Fills the highlighted box on the page (or the first empty one) the way typing would. */
    private static final String FILL_JS = "(function(v){var d=document;"
            + "function ok(e){return e&&(e.tagName=='INPUT'&&!/^(hidden|checkbox|radio|submit|button|file)$/i.test(e.type)||e.tagName=='TEXTAREA')&&e.offsetParent!==null&&!e.disabled;}"
            + "var all=[].slice.call(d.querySelectorAll('input,textarea')).filter(ok),el=d.activeElement;"
            + "if(!ok(el))el=all.filter(function(e){return !e.value;})[0]||all[0];if(!el)return 'none';el.focus();"
            + "var set=Object.getOwnPropertyDescriptor(el.tagName=='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value').set;"
            + "set.call(el,v);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));return 'ok';})";
    private static final String NEXT_JS = "(function(){var d=document;"
            + "function ok(e){return e&&(e.tagName=='INPUT'&&!/^(hidden|checkbox|radio|submit|button|file)$/i.test(e.type)||e.tagName=='TEXTAREA')&&e.offsetParent!==null&&!e.disabled;}"
            + "var all=[].slice.call(d.querySelectorAll('input,textarea')).filter(ok);if(!all.length)return;"
            + "var i=all.indexOf(d.activeElement);all[(i+1)%all.length].focus();})()";
    private static final String ENTER_JS = "(function(){var d=document,el=d.activeElement;"
            + "if(el&&el.form){if(el.form.requestSubmit)el.form.requestSubmit();else el.form.submit();return;}"
            + "var b=[].slice.call(d.querySelectorAll('button[type=submit],input[type=submit]')).filter(function(e){return e.offsetParent!==null&&!e.disabled;})[0];"
            + "if(b){b.click();return;}"
            + "if(el){['keydown','keypress','keyup'].forEach(function(t){el.dispatchEvent(new KeyboardEvent(t,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));});}})()";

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

        addPhonePanel(root);
        setContentView(root);
        root.post(() -> pointer.centre());
        String c = CookieManager.getInstance().getCookie(site());
        lastCookies = c == null ? "" : c;
        web.loadUrl(service == Service.KICK ? KickProvider.SITE + "/" : RumbleProvider.SITE + "/login.php");
        main.postDelayed(check, 1500);
    }

    /** S0undTV-style help: scan a QR code and type the email, password or code on your phone. */
    private void addPhonePanel(FrameLayout root) {
        phone = new PhoneLink("Sign in to " + service.label + " on the TV", (what, text) -> main.post(() -> {
            if (web == null || done) return;
            if (what.equals("text")) web.evaluateJavascript(FILL_JS + "(" + org.json.JSONObject.quote(text) + ")", null);
            else if (what.equals("next")) web.evaluateJavascript(NEXT_JS, null);
            else web.evaluateJavascript(ENTER_JS, null);
        }));
        String url = phone.start();
        if (url == null) return;
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(Ui.rounded(0xF2121619, Ui.dp(this, 12)));
        int pad = Ui.dp(this, 12);
        box.setPadding(pad, pad, pad, pad);
        TextView head = Ui.text(this, "Type with your phone", 15, Ui.TEXT, true);
        box.addView(head);
        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(PhoneLink.qr(url, Ui.dp(this, 150)));
        android.widget.LinearLayout.LayoutParams qp = new android.widget.LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 150));
        qp.topMargin = Ui.dp(this, 8);
        qp.bottomMargin = Ui.dp(this, 8);
        box.addView(qr, qp);
        box.addView(Ui.text(this, "Scan, or open", 12, Ui.MUTED, false));
        TextView addr = Ui.text(this, url.replaceFirst("^http://", ""), 12, Ui.TEXT, false);
        addr.setSingleLine(true);
        box.addView(addr, new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // Bottom-left: the sites keep their sign-in buttons at the top right.
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        bp.bottomMargin = Ui.dp(this, 16);
        bp.leftMargin = Ui.dp(this, 16);
        root.addView(box, bp);
        phone.setStatus("");
    }

    private void finishSignIn() {
        done = true;
        if (phone != null) phone.setStatus("Signed in to " + service.label + " ✓ You can close this page.");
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
        // Keep answering a few seconds so the phone page can show "Signed in".
        if (phone != null) new Handler(Looper.getMainLooper()).postDelayed(phone::stop, 4000);
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
