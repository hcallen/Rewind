package app.rewind;

import android.graphics.Bitmap;
import android.graphics.Color;

import io.nayuki.qrcodegen.QrCode;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.function.BiConsumer;

/**
 * A small page on the home network, opened by scanning a QR code on the TV, that sends what you
 * type on your phone to the TV. It runs only while the screen that started it is open, and only
 * answers at a random address shown in the QR code.
 */
final class PhoneLink {
    /** Called on a background thread with ("text", value), ("next", "") or ("enter", ""). */
    private final BiConsumer<String, String> onInput;
    private final String title;
    private final String key;
    private ServerSocket server;
    private volatile boolean running;
    private volatile String status = "";

    PhoneLink(String title, BiConsumer<String, String> onInput) {
        this.title = title;
        this.onInput = onInput;
        String abc = "abcdefghijkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(abc.charAt(r.nextInt(abc.length())));
        key = b.toString();
    }

    /** Starts listening; returns the address to open on the phone, or null without a network. */
    String start() {
        String ip = localIp();
        if (ip == null) return null;
        try {
            for (int p = 13390; p < 13400 && server == null; p++) {
                try {
                    server = new ServerSocket(p);
                } catch (Exception ignored) {
                }
            }
            if (server == null) server = new ServerSocket(0);
            running = true;
            Thread t = new Thread(this::serve, "phone-link");
            t.setDaemon(true);
            t.start();
            return "http://" + ip + ":" + server.getLocalPort() + "/" + key;
        } catch (Exception e) {
            stop();
            return null;
        }
    }

    void setStatus(String s) {
        status = s == null ? "" : s;
    }

    void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (Exception ignored) {
        }
    }

    private void serve() {
        while (running) {
            try (Socket c = server.accept()) {
                c.setSoTimeout(5000);
                handle(c);
            } catch (Exception ignored) {
            }
        }
    }

    private void handle(Socket c) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
        String line = in.readLine();
        if (line == null) return;
        String[] req = line.split(" ");
        String path = req.length > 1 ? req[1] : "/";
        int len = 0;
        String h;
        while ((h = in.readLine()) != null && !h.isEmpty()) {
            if (h.toLowerCase().startsWith("content-length:")) len = Math.min(4096, Integer.parseInt(h.substring(15).trim()));
        }
        char[] body = new char[len];
        int got = 0;
        while (got < len) {
            int n = in.read(body, got, len - got);
            if (n < 0) break;
            got += n;
        }
        String text = new String(body, 0, got);
        OutputStream out = c.getOutputStream();
        String base = "/" + key;
        if (path.equals(base) || path.equals(base + "/")) {
            send(out, "200 OK", "text/html; charset=utf-8", page());
        } else if (path.equals(base + "/type") && req[0].equals("POST")) {
            onInput.accept("text", text);
            send(out, "200 OK", "text/plain", "ok");
        } else if (path.equals(base + "/next") && req[0].equals("POST")) {
            onInput.accept("next", "");
            send(out, "200 OK", "text/plain", "ok");
        } else if (path.equals(base + "/enter") && req[0].equals("POST")) {
            onInput.accept("enter", "");
            send(out, "200 OK", "text/plain", "ok");
        } else if (path.equals(base + "/status")) {
            send(out, "200 OK", "text/plain; charset=utf-8", status);
        } else {
            send(out, "404 Not Found", "text/plain", "This page has closed. Scan the code on the TV again.");
        }
    }

    private static void send(OutputStream out, String code, String type, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + code + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
    }

    private String page() {
        String t = title.replace("&", "&amp;").replace("<", "&lt;");
        return "<!DOCTYPE html><html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<title>" + t + "</title><style>"
                + "body{font-family:system-ui,sans-serif;background:#0d1117;color:#e6edf3;margin:0;padding:22px;max-width:520px}"
                + "h1{font-size:22px;margin:0 0 6px}p{color:#8b949e;margin:0 0 18px;line-height:1.4}"
                + "input[type=text],input[type=password]{width:100%;box-sizing:border-box;font-size:20px;padding:14px;border-radius:10px;border:1px solid #30363d;background:#161b22;color:#fff}"
                + "button{font-size:18px;padding:14px 18px;border-radius:10px;border:0;margin:12px 8px 0 0;background:#21262d;color:#e6edf3}"
                + "button.go{background:#5ee37a;color:#06210d;font-weight:700}label{display:block;margin-top:14px;color:#8b949e}"
                + "#st{margin-top:18px;color:#5ee37a;font-weight:600}</style></head><body>"
                + "<h1>" + t + "</h1><p>Type here and it fills the highlighted box on the TV. "
                + "<b>Next box</b> moves on, <b>Enter</b> presses the button on the TV page.</p>"
                + "<input id=v type=text autocomplete=off autocapitalize=none autocorrect=off placeholder='Email, username, password or code'>"
                + "<label><input id=h type=checkbox onchange=\"v.type=this.checked?'password':'text'\"> Hide what I type</label>"
                + "<button class=go onclick=\"go('type',v.value)\">Type on TV</button>"
                + "<button onclick=\"go('next','')\">Next box</button><button onclick=\"go('enter','')\">Enter</button>"
                + "<div id=st></div><script>"
                + "var v=document.getElementById('v'),st=document.getElementById('st');"
                + "function go(a,x){fetch('" + "/" + key + "/'+a,{method:'POST',body:x}).then(function(){"
                + "if(a=='type'){v.value='';st.textContent='Sent ✓';}else st.textContent=(a=='next'?'Moved to the next box':'Pressed Enter');"
                + "}).catch(function(){st.textContent='The TV screen has closed.';});}"
                + "v.addEventListener('keydown',function(e){if(e.key=='Enter'){e.preventDefault();go('type',v.value);}});"
                + "setInterval(function(){fetch('/" + key + "/status').then(function(r){return r.text()}).then(function(s){if(s)st.textContent=s;}).catch(function(){});},2000);"
                + "</script></body></html>";
    }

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

    /** A QR code picture for text, `px` pixels square, dark modules on white. */
    static Bitmap qr(String text, int px) {
        QrCode q = QrCode.encodeText(text, QrCode.Ecc.MEDIUM);
        int border = 2, n = q.size + border * 2;
        int scale = Math.max(1, px / n);
        int size = n * scale;
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int mx = x / scale - border, my = y / scale - border;
                pixels[y * size + x] = q.getModule(mx, my) ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }
}
