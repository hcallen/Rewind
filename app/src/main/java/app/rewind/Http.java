package app.rewind;

import org.json.JSONException;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

final class Http {
    static final String UA = "Rewind/" + BuildConfig.VERSION_NAME + " (Android TV)";

    private Http() {}

    static final class HttpError extends IOException {
        final int code;
        final String body;

        HttpError(int code, String body) {
            super("HTTP " + code);
            this.code = code;
            this.body = body == null ? "" : body;
        }
    }

    private static HttpURLConnection open(String url, Map<String, String> headers, String method, byte[] body, String contentType) throws IOException {
        String u = url;
        URL origUrl = new URL(url);
        for (int i = 0; i < 6; i++) {
            URL curUrl = new URL(u);
            boolean sameOrigin = origUrl.getProtocol().equalsIgnoreCase(curUrl.getProtocol())
                    && origUrl.getHost().equalsIgnoreCase(curUrl.getHost())
                    && origUrl.getPort() == curUrl.getPort();
            HttpURLConnection c = (HttpURLConnection) curUrl.openConnection();
            try {
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.5");
                if (headers != null) {
                    for (Map.Entry<String, String> h : headers.entrySet()) {
                        String k = h.getKey();
                        if (!sameOrigin && k != null && (k.equalsIgnoreCase("Authorization")
                                || k.equalsIgnoreCase("Client-Id") || k.equalsIgnoreCase("Cookie"))) continue;
                        c.setRequestProperty(k, h.getValue());
                    }
                }
                if (body != null) {
                    c.setRequestMethod(method);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", contentType);
                    try (OutputStream out = c.getOutputStream()) {
                        out.write(body);
                    }
                }
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && body == null) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null) throw new IOException("Redirect without location");
                    u = new URL(curUrl, loc).toString();
                    continue;
                }
                if (code >= 400) {
                    String err = "";
                    try (InputStream in = c.getErrorStream()) {
                        if (in != null) err = new String(readAll(in, 64 * 1024), StandardCharsets.UTF_8);
                    } catch (IOException ignored) {
                    }
                    c.disconnect();
                    throw new HttpError(code, err);
                }
                return c;
            } catch (IOException e) {
                c.disconnect();
                throw e;
            }
        }
        throw new IOException("Too many redirects");
    }

    /** A response over the size asked for. */
    static final class TooLarge extends IOException {
        TooLarge() {
            super("Response too large");
        }
    }

    private static byte[] readAll(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) throw new TooLarge();
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    static byte[] getBytes(String url, int maxBytes) throws IOException {
        return getBytes(url, maxBytes, null);
    }

    static byte[] getBytes(String url, int maxBytes, Map<String, String> headers) throws IOException {
        HttpURLConnection c = open(url, headers, "GET", null, null);
        try (InputStream in = c.getInputStream()) {
            return readAll(in, maxBytes);
        } finally {
            c.disconnect();
        }
    }

    /** A small file (an emote picture) with short timeouts, so one slow host can't hold chat up. */
    static byte[] getSmall(String url, int maxBytes, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setRequestProperty("User-Agent", UA);
            int code = c.getResponseCode();
            if (code >= 400) throw new HttpError(code, "");
            if (c.getContentLengthLong() > maxBytes) throw new TooLarge();
            try (InputStream in = c.getInputStream()) {
                return readAll(in, maxBytes);
            }
        } finally {
            c.disconnect();
        }
    }

    /** Where url redirects to, or null when it answers directly. */
    static String redirectOf(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", UA);
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                return loc == null ? "" : loc;
            }
            if (code >= 400) throw new HttpError(code, "");
            return null;
        } finally {
            c.disconnect();
        }
    }

    static String getString(String url, Map<String, String> headers) throws IOException {
        return new String(getBytes(url, 12 * 1024 * 1024, headers), StandardCharsets.UTF_8);
    }

    /** Returns a JSONObject or JSONArray. */
    static Object getJson(String url) throws IOException {
        return getJson(url, null);
    }

    static Object getJson(String url, Map<String, String> headers) throws IOException {
        return parse(getString(url, headers));
    }

    static org.json.JSONObject getJsonObject(String url) throws IOException {
        return getJsonObject(url, null);
    }

    static org.json.JSONObject getJsonObject(String url, Map<String, String> headers) throws IOException {
        Object o = getJson(url, headers);
        if (o instanceof org.json.JSONObject) return (org.json.JSONObject) o;
        throw new IOException("Unexpected response");
    }

    /** POSTs a form and returns the JSON reply. */
    static Object postForm(String url, Map<String, String> form) throws IOException {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : form.entrySet()) {
            if (b.length() > 0) b.append('&');
            b.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        HttpURLConnection c = open(url, null, "POST", b.toString().getBytes(StandardCharsets.UTF_8), "application/x-www-form-urlencoded");
        try (InputStream in = c.getInputStream()) {
            return parse(new String(readAll(in, 1024 * 1024), StandardCharsets.UTF_8));
        } finally {
            c.disconnect();
        }
    }

    static org.json.JSONObject postFormObject(String url, Map<String, String> form) throws IOException {
        Object o = postForm(url, form);
        if (o instanceof org.json.JSONObject) return (org.json.JSONObject) o;
        throw new IOException("Unexpected response");
    }

    static Object parse(String s) throws IOException {
        try {
            return new JSONTokener(s).nextValue();
        } catch (JSONException e) {
            throw new IOException("Bad response");
        }
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }
}
