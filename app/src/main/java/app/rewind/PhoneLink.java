package app.rewind;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

import io.nayuki.qrcodegen.QrCode;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rewind's phone page: a small page on the home network, opened by scanning the QR code on the TV.
 * From it you can type into the TV, open a link, search, enter your API keys, and back up or
 * restore Rewind. It runs only while Rewind is on screen.
 */
final class PhoneLink {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final String KEY = "rewind";
    private static ServerSocket server;
    private static volatile boolean running;
    private static volatile String status = "";
    private static String url;
    private static volatile java.lang.ref.WeakReference<Activity> nowOwner = new java.lang.ref.WeakReference<>(null);
    private static volatile String nowTitle = "", nowChannel = "", nowService = "", nowUrl = "";
    private static volatile boolean nowLive;

    static void setNow(Activity owner, String title, String channel, String service, boolean live, String link) {
        nowOwner = new java.lang.ref.WeakReference<>(owner);
        nowTitle = title == null ? "" : title;
        nowChannel = channel == null ? "" : channel;
        nowService = service == null ? "" : service;
        nowLive = live;
        nowUrl = link == null ? "" : link;
    }

    static void clearNow(Activity owner) {
        if (nowOwner.get() == owner) {
            nowOwner = new java.lang.ref.WeakReference<>(null);
            nowTitle = "";
            nowChannel = "";
            nowService = "";
            nowUrl = "";
            nowLive = false;
        }
    }

    private PhoneLink() {
    }

    /** The address to open on a phone, or null when there's no network. */
    static synchronized String url() {
        if (url == null) startGlobal();
        return url;
    }

    /** Starts the page's server, or checks it's still up (safe to call often). */
    static synchronized void startGlobal() {
        String ip = localIp();
        if (running && server != null && !server.isClosed()) {
            if (ip != null) url = "http://" + ip + ":" + server.getLocalPort() + "/" + KEY; // the TV's address may change
            return;
        }
        stopGlobal(); // stopped by itself (e.g. the Wi-Fi dropped): start again
        if (ip == null) return;
        try {
            for (int p = 13390; p < 13400 && server == null; p++) {
                try {
                    ServerSocket ss = new ServerSocket();
                    ss.setReuseAddress(true);
                    ss.bind(new InetSocketAddress(p));
                    server = ss;
                } catch (Exception ignored) {
                }
            }
            if (server == null) server = new ServerSocket(0);
            running = true;
            WebTwitch.resume(); // a Twitch sign-in started from the page before Rewind restarted
            url = "http://" + ip + ":" + server.getLocalPort() + "/" + KEY;
            Thread t = new Thread(PhoneLink::serve, "phone-link");
            t.setDaemon(true);
            t.start();
        } catch (Exception e) {
            stopGlobal();
        }
    }

    // Kept up while Rewind is on screen by App's own check every 10 s (one check, not two).

    static synchronized void stopGlobal() {
        running = false;
        url = null;
        try {
            if (server != null) server.close();
        } catch (Exception ignored) {
        }
        server = null;
    }

    static void setStatus(String s) {
        status = s == null ? "" : s;
    }

    private static void serve() {
        ServerSocket s = server;
        while (running && s != null && !s.isClosed()) {
            try {
                Socket c = s.accept();
                POOL.execute(() -> {
                    try (Socket cc = c) {
                        cc.setSoTimeout(60_000);
                        handle(cc);
                    } catch (Exception ignored) {
                    }
                });
            } catch (Exception e) {
                if (s.isClosed()) break;
            }
        }
        synchronized (PhoneLink.class) {
            if (server == s) stopGlobal();
        }
        // Still on screen (the network dropped, say): start again shortly.
        main.postDelayed(() -> {
            if (App.visible()) startGlobal();
        }, 3000);
    }

    // ---------------- requests ----------------

    private static final int MAX_LINE_BYTES = 8 * 1024;
    private static final int MAX_HEADERS = 64;
    static final int MAX_BODY_BYTES = 8 << 20;
    private static final int MAX_SMALL_BODY = 256 << 10;

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int ch;
        while ((ch = in.read()) >= 0 && ch != '\n') {
            if (ch != '\r') {
                if (b.size() >= MAX_LINE_BYTES) throw new java.io.IOException("Header line too long");
                b.write(ch);
            }
        }
        return ch < 0 && b.size() == 0 ? null : b.toString("UTF-8");
    }

    /** Validates that a Host header or Origin host refers to this LAN/localhost (blocks DNS rebinding & cross-site CSRF). */
    private static boolean isAllowedHost(String hostPort) {
        if (hostPort == null || hostPort.isEmpty()) return false;
        String host = hostPort.trim().toLowerCase(java.util.Locale.ROOT);
        int colon = host.lastIndexOf(':');
        if (colon > 0 && !host.endsWith("]")) host = host.substring(0, colon);
        if (host.equals("localhost") || host.equals("127.0.0.1")) return true;
        if (TvSync.isLocalLanIp(host)) return true;
        String self = localIp(); // e.g. a 100.64.x.x address from a mesh router: the address on the TV's QR code
        return self != null && self.equalsIgnoreCase(host);
    }

    private static boolean isSameOrigin(String origin, String hostHeader) {
        if (origin == null || origin.isEmpty()) return true; // non-browser LAN tools (curl, TvSync)
        if ("null".equalsIgnoreCase(origin.trim())) return false;
        try {
            java.net.URI u = new java.net.URI(origin.trim());
            String oh = u.getHost();
            if (oh == null || !isAllowedHost(oh)) return false;
            if (hostHeader != null && !hostHeader.isEmpty()) {
                // Scheme, host and port must all match: another server on the TV's address (a different port) is another site.
                String o = origin.trim().replaceFirst("/+$", "");
                if (!o.equalsIgnoreCase("http://" + hostHeader.trim())) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void handle(Socket c) throws Exception {
        InputStream in = c.getInputStream();
        OutputStream out = c.getOutputStream();
        String line = readLine(in);
        if (line == null) return;
        String[] req = line.split(" ");
        String method = req[0], full = req.length > 1 ? req[1] : "/";
        String path = J.before(full, "?"), query = full.contains("?") ? full.substring(full.indexOf('?') + 1) : "";
        int len = 0;
        String hostHeader = null, originHeader = null;
        String h;
        int hCount = 0;
        while ((h = readLine(in)) != null && !h.isEmpty()) {
            if (++hCount > MAX_HEADERS) {
                send(out, "431 Request Header Fields Too Large", "text/plain", "Too many headers");
                return;
            }
            String low = h.toLowerCase(java.util.Locale.ROOT);
            if (low.startsWith("content-length:")) {
                try {
                    long parsed = Long.parseLong(h.substring(15).trim());
                    if (parsed < 0 || parsed > MAX_BODY_BYTES) {
                        send(out, "413 Payload Too Large", "text/plain", "Invalid Content-Length");
                        return;
                    }
                    len = (int) parsed;
                } catch (NumberFormatException e) {
                    send(out, "400 Bad Request", "text/plain", "Bad Content-Length");
                    return;
                }
            } else if (low.startsWith("host:")) {
                hostHeader = h.substring(5).trim();
            } else if (low.startsWith("origin:")) {
                originHeader = h.substring(7).trim();
            }
        }
        if ((hostHeader != null && !isAllowedHost(hostHeader)) || !isSameOrigin(originHeader, hostHeader)) {
            send(out, "403 Forbidden", "text/plain", "Forbidden");
            return;
        }
        // Only imports, restores and TV-to-TV transfers carry big bodies; everything else is a line of text.
        boolean big = path.endsWith("/import") || path.endsWith("/restore") || path.endsWith("/sync-offer");
        if (len > (big ? MAX_BODY_BYTES : MAX_SMALL_BODY)) {
            send(out, "413 Payload Too Large", "text/plain", "Too large");
            return;
        }
        java.io.ByteArrayOutputStream bodyOut = new java.io.ByteArrayOutputStream(Math.min(len, 16384));
        byte[] chunk = new byte[16384];
        int rem = len;
        while (rem > 0) {
            int n = in.read(chunk, 0, Math.min(chunk.length, rem));
            if (n < 0) break;
            bodyOut.write(chunk, 0, n);
            rem -= n;
        }
        String text = new String(bodyOut.toByteArray(), StandardCharsets.UTF_8);
        boolean serializeEdit = method.equals("POST")
                && (path.endsWith("/follows/edit") || path.endsWith("/keys") || path.endsWith("/restore") || path.endsWith("/settings")
                || path.endsWith("/twitch/signout") || path.endsWith("/twitch/player-signout"));
        try {
            if (serializeEdit) {
                synchronized (EDITS) { // serialize direct config/follow mutations without blocking remote keys or slow imports
                    respond(method, path, query, text, out);
                }
            } else respond(method, path, query, text, out);
        } catch (IllegalArgumentException e) {
            send(out, "400 Bad Request", "text/plain", "Bad request");
        }
    }

    private static final Object EDITS = new Object();

    static void onMain(Runnable r) {
        main.post(r);
    }
    private static final ExecutorService POOL = Executors.newFixedThreadPool(12);

    private static void respond(String method, String path, String query, String text, OutputStream out) throws Exception {
        String base = "/" + KEY;
        if (path.equals("/")) {
            out.write(("HTTP/1.1 302 Found\r\nLocation: " + base + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            return;
        }
        if (!path.equals(base) && !path.startsWith(base + "/")) {
            send(out, "404 Not Found", "text/plain", "Not found. Open " + base);
            return;
        }
        String route = path.substring(base.length());
        boolean post = method.equals("POST");
        switch (route) {
            case "":
            case "/":
                send(out, "200 OK", "text/html; charset=utf-8", WebPage.html(KEY));
                return;
            case "/status":
                send(out, "200 OK", "text/plain; charset=utf-8", status);
                return;
            case "/hello":
                send(out, "200 OK", "application/json; charset=utf-8", TvSync.hello().toString());
                return;
            case "/peers":
                send(out, "200 OK", "application/json; charset=utf-8", TvSync.discoverJson(query.contains("force=1")).toString());
                return;
            case "/now": {
                JSONObject o = new JSONObject();
                boolean watching = nowOwner.get() != null && !nowTitle.isEmpty();
                o.put("watching", watching);
                o.put("title", watching ? nowTitle : "");
                o.put("channel", watching ? nowChannel : "");
                o.put("service", watching ? nowService : "");
                o.put("live", watching && nowLive);
                o.put("url", watching ? nowUrl : "");
                o.put("sleep", SleepTimer.label());
                o.put("twitchPlayer", TwitchPlayerLogin.signedIn());
                o.put("twitchLoginOpen", App.current() instanceof TwitchPlayerLogin);
                send(out, "200 OK", "application/json; charset=utf-8", o.toString());
                return;
            }
            case "/keys":
                if (post) {
                    for (String pair : text.split("&")) {
                        String[] kv = pair.split("=", 2);
                        if (kv.length < 2) continue;
                        String k = URLDecoder.decode(kv[0], "UTF-8"), v = URLDecoder.decode(kv[1], "UTF-8").trim();
                        for (String known : Keys.ALL) if (known.equals(k) && !v.isEmpty()) Keys.set(k, v.equals("-") ? "" : v);
                    }
                    main.post(() -> {
                        toast("Keys saved");
                        Activity a = App.current();
                        if (a instanceof SettingsActivity) a.recreate();
                    });
                }
                JSONObject o = new JSONObject();
                boolean show = query.contains("show=1");
                for (String k : Keys.ALL) {
                    String v = Keys.get(k);
                    // The values only when you press the eye button, and only ones typed in on this TV:
                    // keys built into the app and the client secret (which the page never shows) stay on the TV.
                    if (show) o.put(k, Keys.entered(k) && !k.equals(Keys.TWITCH_CLIENT_SECRET) ? v : "");
                    else o.put(k, v.isEmpty() ? "" : (Keys.entered(k) ? "entered" : "built in"));
                }
                send(out, "200 OK", "application/json", o.toString());
                return;
            case "/stats":
                send(out, "200 OK", "text/html; charset=utf-8", Stats.pageHtml());
                return;
            case "/chatstats.json": { // every saved stream's chat stats, as a file to keep or analyse
                java.io.Writer writer = new java.io.BufferedWriter(new java.io.OutputStreamWriter(out, StandardCharsets.UTF_8));
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Disposition: attachment; filename=\"rewind-chat-stats.json\""
                        + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                ChatStatsHistory.export(writer);
                writer.flush();
                return;
            }
            case "/history": {
                String err = post ? WebHistory.apply(text) : null;
                if (err != null) {
                    send(out, "400 Bad Request", "text/plain; charset=utf-8", err);
                    return;
                }
                send(out, "200 OK", "text/html; charset=utf-8", WebHistory.pageHtml());
                return;
            }
            case "/startup":
                send(out, "200 OK", "text/html; charset=utf-8", WebPage.diagnostics("Startup diagnostics", Diagnostics.startup()));
                return;
            case "/crashes":
                if (post) Crashes.clear();
                send(out, "200 OK", "text/html; charset=utf-8", Crashes.pageHtml());
                return;
            case "/settings": {
                String err = post ? WebSettings.apply(text) : null;
                if (err != null) {
                    send(out, "400 Bad Request", "text/plain; charset=utf-8", err);
                    return;
                }
                send(out, "200 OK", "application/json; charset=utf-8", WebSettings.json().toString());
                return;
            }
            case "/icon.png": {
                byte[] png = WebPage.icon();
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: " + png.length
                        + "\r\nCache-Control: max-age=86400\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(png);
                out.flush();
                return;
            }
            case "/follows":
                send(out, "200 OK", "application/json; charset=utf-8", WebFollows.list().toString());
                return;
            case "/follows/edit":
                if (!post) break;
                send(out, "200 OK", "text/plain; charset=utf-8", WebFollows.edit(text));
                return;
            case "/twitch/state":
                send(out, "200 OK", "application/json", WebTwitch.state().toString());
                return;
            case "/twitch/start":
                if (!post) break;
                send(out, "200 OK", "application/json", WebTwitch.start().toString());
                return;
            case "/backup": {
                boolean keys = query.contains("keys=1");
                byte[] b = Backup.export(keys).toString().getBytes(StandardCharsets.UTF_8);
                if (b.length > MAX_BODY_BYTES) {
                    send(out, "413 Payload Too Large", "text/plain", "Backup exceeds 8 MiB");
                    return;
                }
                out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Disposition: attachment; filename=\"rewind-backup.json\"\r\n"
                        + "Content-Length: " + b.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(b);
                out.flush();
                return;
            }
            default:
        }
        if (!post) {
            send(out, "404 Not Found", "text/plain", "Not found");
            return;
        }
        String reply = "ok";
        switch (route) {
            case "/type":
                main.post(() -> type("text", text));
                break;
            case "/next":
                main.post(() -> type("next", ""));
                break;
            case "/enter":
                main.post(() -> type("enter", ""));
                break;
            case "/key":
                main.post(() -> press(text.trim()));
                break;
            case "/link":
                main.post(() -> Links.open(text.trim()));
                break;
            case "/watchlater":
                reply = Links.saveWatchLater(text.trim());
                break;
            case "/sleep": {
                java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
                String[] lbl = {""};
                main.post(() -> {
                    SleepTimer.next();
                    lbl[0] = SleepTimer.label();
                    toast("Sleep timer: " + lbl[0]);
                    latch.countDown();
                });
                latch.await(2, java.util.concurrent.TimeUnit.SECONDS);
                reply = "Sleep timer: " + lbl[0];
                break;
            }
            case "/search":
                main.post(() -> SearchActivity.open(Provider.app, text.trim()));
                break;
            case "/import": {
                String svc = "";
                for (String part : query.split("&")) {
                    if (part.startsWith("service=")) svc = URLDecoder.decode(part.substring(8), "UTF-8");
                }
                reply = Importer.run(text, svc);
                final String toastMsg = reply;
                main.post(() -> {
                    toast(toastMsg);
                    Activity a = App.current();
                    if (a instanceof MainActivity) a.recreate();
                });
                break;
            }
            case "/twitch/signout":
                WebTwitch.cancel();
                ((TwitchProvider) Provider.of(Service.TWITCH)).signOut();
                TwitchPlayerLogin.signOut();
                reply = "Signed out of Twitch";
                main.post(() -> {
                    Activity a = App.current();
                    if (a instanceof SettingsActivity) a.recreate();
                });
                break;
            case "/twitch/player-login":
                main.post(() -> TwitchPlayerLogin.open(Provider.app));
                reply = "Opened Twitch player sign-in on the TV. Use Home here to type if you like.";
                break;
            case "/twitch/player-signout":
                TwitchPlayerLogin.signOut();
                reply = "Signed out of Twitch player";
                main.post(() -> {
                    Activity a = App.current();
                    if (a instanceof SettingsActivity) a.recreate();
                });
                break;
            case "/update":
                main.post(() -> {
                    Activity a = App.current();
                    if (a == null || a.isFinishing()) return;
                    Updater.checkAndOffer(a);
                });
                reply = "Checking for updates on the TV. If there's one, the TV asks to install it.";
                break;
            case "/restore":
                try {
                    int n = Backup.restore(new JSONObject(text));
                    reply = "Restored " + n + " items. Rewind will reload.";
                    main.post(() -> {
                        toast("Restored from a backup");
                        Activity a = App.current();
                        if (a != null) a.recreate();
                    });
                } catch (Exception e) {
                    reply = "That file isn't a Rewind backup.";
                }
                break;
            case "/sync-offer":
                reply = TvSync.handleOffer(text);
                break;
            case "/sync":
                try {
                    JSONObject o = new JSONObject(text);
                    String dir = o.optString("dir");
                    String ip = o.optString("ip");
                    int port = o.optInt("port", 13390);
                    boolean withKeys = o.optBoolean("keys", false);
                    if ("push".equals(dir)) {
                        reply = TvSync.pushTo(ip, port, withKeys);
                    } else if ("pull".equals(dir)) {
                        reply = TvSync.pullFrom(ip, port, withKeys);
                        if (reply.startsWith("Copied")) {
                            main.post(() -> {
                                toast("Synced from " + ip);
                                Activity a = App.current();
                                if (a != null) a.recreate();
                            });
                        }
                    } else {
                        reply = "Unknown sync direction.";
                    }
                } catch (Exception e) {
                    reply = "Sync failed: " + e.getMessage();
                }
                break;
            default:
                reply = "Not found";
        }
        send(out, "200 OK", "text/plain; charset=utf-8", reply);
    }

    /** A remote button from the page, pressed in the Rewind screen that's showing. */
    private static void press(String name) {
        int code;
        switch (name) {
            case "up": code = android.view.KeyEvent.KEYCODE_DPAD_UP; break;
            case "down": code = android.view.KeyEvent.KEYCODE_DPAD_DOWN; break;
            case "left": code = android.view.KeyEvent.KEYCODE_DPAD_LEFT; break;
            case "right": code = android.view.KeyEvent.KEYCODE_DPAD_RIGHT; break;
            case "ok": code = android.view.KeyEvent.KEYCODE_DPAD_CENTER; break;
            case "back": code = android.view.KeyEvent.KEYCODE_BACK; break;
            case "play": code = android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; break;
            case "menu": code = android.view.KeyEvent.KEYCODE_MENU; break;
            default: return;
        }
        Activity a = App.current();
        if (a == null) {
            toast("Open Rewind on the TV to use the remote");
            return;
        }
        long t = android.os.SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new android.view.KeyEvent(t, t + 40, android.view.KeyEvent.ACTION_UP, code, 0));
    }

    private static void toast(String s) {
        Toast.makeText(Provider.app, J.brief(I18n.t(s)), Toast.LENGTH_SHORT).show();
    }

    /** Typing from the phone: into the focused box, Twitch login WebView, or a search. */
    private static void type(String what, String text) {
        Activity a = App.current();
        if (a instanceof TwitchPlayerLogin) {
            ((TwitchPlayerLogin) a).typeFromPhone(what, text);
            return;
        }
        View f = a == null ? null : a.getCurrentFocus();
        if (!(f instanceof EditText)) {
            Sheet s = a == null ? null : Sheet.current(a);
            if (s != null && s.searchBox() != null) f = s.searchBox();
        }
        if (f instanceof EditText) {
            EditText e = (EditText) f;
            if (what.equals("text")) {
                e.setText(text);
                e.setSelection(e.length());
            } else if (what.equals("enter")) {
                int action = e.getImeOptions() & EditorInfo.IME_MASK_ACTION;
                e.onEditorAction(action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE ? EditorInfo.IME_ACTION_DONE : action);
            } else {
                View next = e.focusSearch(View.FOCUS_DOWN);
                if (next != null) next.requestFocus();
            }
            return;
        }
        if (what.equals("text") && !text.trim().isEmpty()) SearchActivity.open(a != null ? a : Provider.app, text.trim());
    }

    private static void send(OutputStream out, String code, String type, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + code + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
    }




    /** The TV's name as set in its own settings (e.g. "Living room Fire TV"), else its model. */
    static String deviceName() {
        android.content.ContentResolver r = Provider.app.getContentResolver();
        String n = null;
        try {
            n = android.provider.Settings.Global.getString(r, "device_name");
            if (n == null || n.trim().isEmpty()) n = android.provider.Settings.Secure.getString(r, "bluetooth_name");
        } catch (Exception ignored) {
        }
        if (n == null || n.trim().isEmpty()) n = android.os.Build.MODEL;
        return n.trim();
    }






    // ---------------- helpers ----------------

    /** The TV's address on the home network (Wi-Fi or Ethernet). */
    /** This page's port, e.g. 13390. */
    static synchronized int port() {
        return server != null && !server.isClosed() ? server.getLocalPort() : 13390;
    }

    /** The page's path name (/rewind). */
    static String key() {
        return KEY;
    }

    /** This page's address, e.g. http://192.168.1.20:13390/rewind. */
    static String address() {
        return url == null ? "" : url;
    }

    static String localIp() {
        try {
            String fallback = null;
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) continue;
                    if (a.isSiteLocalAddress()) return a.getHostAddress();
                    if (fallback == null) fallback = a.getHostAddress();
                }
            }
            return fallback;
        } catch (Exception e) {
            return null;
        }
    }

    /** A QR code picture for text, about `px` pixels square, dark modules on white. */
    static Bitmap qr(String text, int px) {
        QrCode q = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 2, n = q.size + border * 2;
        int scale = Math.max(1, px / n);
        int size = n * scale;
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                pixels[y * size + x] = q.getModule(x / scale - border, y / scale - border) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }
}
