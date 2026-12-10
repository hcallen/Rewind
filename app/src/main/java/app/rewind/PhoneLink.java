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
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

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

    private PhoneLink() {
    }

    /** The address to open on a phone, or null when there's no network. */
    static synchronized String url() {
        if (url == null) startGlobal();
        return url;
    }

    static synchronized void startGlobal() {
        if (running) return;
        String ip = localIp();
        if (ip == null) return;
        try {
            for (int p = 13390; p < 13400 && server == null; p++) {
                try {
                    server = new ServerSocket(p);
                } catch (Exception ignored) {
                }
            }
            if (server == null) server = new ServerSocket(0);
            running = true;
            url = "http://" + ip + ":" + server.getLocalPort() + "/" + KEY;
            Thread t = new Thread(PhoneLink::serve, "phone-link");
            t.setDaemon(true);
            t.start();
        } catch (Exception e) {
            stopGlobal();
        }
    }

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
            try (Socket c = s.accept()) {
                c.setSoTimeout(8000);
                handle(c);
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------- requests ----------------

    private static String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int ch;
        while ((ch = in.read()) >= 0 && ch != '\n') if (ch != '\r') b.write(ch);
        return ch < 0 && b.size() == 0 ? null : b.toString("UTF-8");
    }

    private static void handle(Socket c) throws Exception {
        InputStream in = c.getInputStream();
        String line = readLine(in);
        if (line == null) return;
        String[] req = line.split(" ");
        String method = req[0], full = req.length > 1 ? req[1] : "/";
        String path = full.replaceFirst("\\?.*$", ""), query = full.contains("?") ? full.substring(full.indexOf('?') + 1) : "";
        int len = 0;
        String h;
        while ((h = readLine(in)) != null && !h.isEmpty()) {
            if (h.toLowerCase().startsWith("content-length:")) len = Math.min(8 << 20, Integer.parseInt(h.substring(15).trim()));
        }
        byte[] body = new byte[len];
        int got = 0;
        while (got < len) {
            int n = in.read(body, got, len - got);
            if (n < 0) break;
            got += n;
        }
        String text = new String(body, 0, got, StandardCharsets.UTF_8);
        OutputStream out = c.getOutputStream();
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
                send(out, "200 OK", "text/html; charset=utf-8", page());
                return;
            case "/status":
                send(out, "200 OK", "text/plain; charset=utf-8", status);
                return;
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
                for (String k : Keys.ALL) o.put(k, Keys.get(k).isEmpty() ? "" : (Keys.entered(k) ? "entered" : "built in"));
                send(out, "200 OK", "application/json", o.toString());
                return;
            case "/backup": {
                boolean keys = query.contains("keys=1");
                byte[] b = Backup.export(keys).toString(1).getBytes(StandardCharsets.UTF_8);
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
            case "/link":
                main.post(() -> Links.open(text.trim()));
                break;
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
            default:
                reply = "Not found";
        }
        send(out, "200 OK", "text/plain; charset=utf-8", reply);
    }

    private static void toast(String s) {
        Toast.makeText(Provider.app, s, Toast.LENGTH_SHORT).show();
    }

    /** Typing from the phone: into the focused box, or a search. */
    private static void type(String what, String text) {
        Activity a = App.current();
        View f = a == null ? null : a.getCurrentFocus();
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

    private static String names(String svc, String label, String example) {
        return "<label>" + label + "</label><input type=text id=n_" + svc + " placeholder='" + example + "'>"
                + "<button onclick=\"addNames('" + svc + "')\">Add " + label + " channels</button>";
    }

    private static String page() {
        String k = "/" + KEY;
        StringBuilder keys = new StringBuilder();
        for (String n : Keys.ALL) {
            keys.append("<label>").append(Keys.label(n)).append(" <span class=ks id='s_").append(n).append("'></span></label>")
                    .append("<input type=").append(n.contains("SECRET") || n.contains("API") ? "password" : "text")
                    .append(" name=").append(n).append(" autocomplete=off autocapitalize=none placeholder='Leave empty to keep'>");
        }
        return "<!DOCTYPE html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>Rewind</title><style>"
                + "body{font-family:system-ui,sans-serif;background:#0d1117;color:#e6edf3;margin:0;padding:18px 20px 40px;max-width:560px}"
                + "h1{font-size:24px;margin:0 0 4px;color:#5ee37a}h2{font-size:18px;margin:26px 0 6px}p{color:#8b949e;margin:0 0 12px;line-height:1.4}"
                + "input[type=text],input[type=password],input[type=url],textarea,select{width:100%;box-sizing:border-box;font-size:17px;padding:12px;border-radius:10px;border:1px solid #30363d;background:#161b22;color:#fff;margin-top:6px;font-family:inherit}"
                + "button,.b{display:inline-block;font-size:17px;padding:12px 16px;border-radius:10px;border:0;margin:10px 8px 0 0;background:#21262d;color:#e6edf3;text-decoration:none}"
                + ".go{background:#5ee37a;color:#06210d;font-weight:700}label{display:block;margin-top:12px;color:#8b949e}.ks{color:#5ee37a}"
                + "#st{position:sticky;top:0;background:#0d1117;padding:6px 0;color:#5ee37a;font-weight:600;min-height:20px}</style></head><body>"
                + "<h1>Rewind</h1><div id=st></div>"
                + "<h2>Type on the TV</h2><p>Fills the highlighted box on the TV, such as a search or a group name. With no box, it searches.</p>"
                + "<input id=v type=text autocomplete=off autocapitalize=none autocorrect=off>"
                + "<label><input type=checkbox onchange=\"v.type=this.checked?'password':'text'\"> Hide what I type</label>"
                + "<button class=go onclick=\"go('type',v.value,'Sent');v.value=''\">Type on TV</button><button onclick=\"go('next','','Next box')\">Next box</button><button onclick=\"go('enter','','Pressed Enter')\">Enter</button>"
                + "<h2>Open on the TV</h2><p>Paste a link from Kick, Twitch, YouTube or Rumble: a channel, a video or a live stream.</p>"
                + "<input id=l type=url placeholder='https://…'><button class=go onclick=\"go('link',l.value,'Opening on the TV');l.value=''\">Open</button>"
                + "<h2>Search on the TV</h2><input id=q type=text placeholder='Streamer name'><button class=go onclick=\"go('search',q.value,'Searching on the TV');q.value=''\">Search</button>"
                + "<h2>Your API keys</h2><p>Twitch needs a client ID, then sign in on the TV (Settings → Twitch), or add the client secret instead. A YouTube API key is optional. See the README for how to get them. They're kept on the TV only. Type a single - to remove one.</p>"
                + "<form id=kf onsubmit='return saveKeys()'>" + keys + "<button class=go>Save keys</button></form>"
                + "<h2>Add channels by name</h2><p>Type names separated by commas, then Add. They're followed on the TV.</p>"
                + names("kick", "Kick", "xqc, adinross") + names("twitch", "Twitch", "shroud, pokimane") + names("youtube", "YouTube", "@mkbhd, @veritasium") + names("rumble", "Rumble", "GrahamAllen, RussellBrand")
                + "<h2>Import followed channels</h2>"
                + "<p><b>YouTube:</b> at <a style='color:#5ee37a' href='https://takeout.google.com/takeout/custom/youtube' target='_blank'>takeout.google.com</a> choose <i>All YouTube data included</i> → only <i>subscriptions</i>, export, and choose <i>subscriptions.csv</i> from the download below. "
                + "A NewPipe, LibreTube or FreeTube subscriptions export works too.<br>"
                + "<b>Kick:</b> open <a style='color:#5ee37a' href='https://kick.com/api/v2/channels/followed-page' target='_blank'>kick.com/api/v2/channels/followed-page</a> while signed in, copy all (Ctrl+A, Ctrl+C), and paste below.<br>"
                + "<b>Rumble:</b> open <a style='color:#5ee37a' href='https://rumble.com/account/subscriptions' target='_blank'>rumble.com/account/subscriptions</a> while signed in, save the page (Ctrl+S), and choose the saved .html file below.<br>"
                + "Or paste channel links or names (one per line).</p>"
                + "<select id=impSvc><option value='auto'>Find them automatically (links and files)</option><option value='kick'>Kick usernames</option><option value='rumble'>Rumble channel names</option><option value='youtube'>YouTube @handles</option></select>"
                + "<textarea id=imp rows=4 placeholder='Paste links, names or Kick JSON (one per line)…'></textarea>"
                + "<label>Or choose a file (subscriptions.csv, an app export, a saved Rumble page)</label><input type=file id=impFile accept='.csv,.json,.db,.html,.htm,.txt'>"
                + "<button class=go onclick='runImport()'>Import follows</button>"
                + "<h2>Your stats</h2><p>" + Stats.summaryHtml() + "</p>"
                + "<h2>Backup</h2><p>Follows, places in streams, settings, saved multi-views and stats. Restore it here or on another TV.</p>"
                + "<a class=b id=dl href='" + k + "/backup'>Download backup</a><label><input type=checkbox onchange=\"dl.href='" + k + "/backup'+(this.checked?'?keys=1':'')\"> Include my API keys</label>"
                + "<label>Restore from a backup file</label><input type=file id=f accept='.json,application/json'><button onclick='restore()'>Restore</button>"
                + "<script>var st=document.getElementById('st');"
                + "function say(s){st.textContent=s;}"
                + "function go(a,x,ok){return fetch('" + k + "/'+a,{method:'POST',body:x}).then(function(r){return r.text()}).then(function(t){say(t&&t!='ok'?t:ok)}).catch(function(){say('The TV page has closed. Open Rewind and scan again.')});}"
                + "function keyState(){fetch('" + k + "/keys').then(function(r){return r.json()}).then(function(o){for(var n in o){var e=document.getElementById('s_'+n);if(e)e.textContent=o[n]?'· '+o[n]:'';}}).catch(function(){});}"
                + "function saveKeys(){var p=[];var els=document.getElementById('kf').elements;for(var i=0;i<els.length;i++){var e=els[i];if(e.name&&e.value)p.push(encodeURIComponent(e.name)+'='+encodeURIComponent(e.value));}"
                + "fetch('" + k + "/keys',{method:'POST',body:p.join('&')}).then(function(){say('Keys saved on the TV');for(var i=0;i<els.length;i++)if(els[i].name)els[i].value='';keyState();});return false;}"
                + "function restore(){var file=document.getElementById('f').files[0];if(!file){say('Choose a backup file first');return;}var r=new FileReader();r.onload=function(){go('restore',r.result,'Restored');};r.readAsText(file);}"
                + "function addNames(svc){var e=document.getElementById('n_'+svc);var t=e.value.trim();if(!t){say('Type some names first');return;}say('Adding…');go('import?service='+svc,t,'Added').then(function(){e.value='';});}"
                + "function runImport(){var svc=document.getElementById('impSvc').value;var txt=document.getElementById('imp').value.trim();var file=document.getElementById('impFile').files[0];"
                + "function send(data){say('Importing…');go('import?service='+encodeURIComponent(svc),data,'Imported').then(function(){document.getElementById('imp').value='';document.getElementById('impFile').value='';});}"
                + "if(file){var r=new FileReader();r.onload=function(){send(r.result);};r.readAsText(file);}else if(txt){send(txt);}else{say('Paste channels or choose a file first');}}"
                + "document.getElementById('v').addEventListener('keydown',function(e){if(e.key=='Enter'){e.preventDefault();go('type',v.value,'Sent');v.value='';}});"
                + "keyState();setInterval(function(){fetch('" + k + "/status').then(function(r){return r.text()}).then(function(s){if(s)say(s);}).catch(function(){});},2500);"
                + "</script></body></html>";
    }

    // ---------------- helpers ----------------

    /** The TV's address on the home network (Wi-Fi or Ethernet). */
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
