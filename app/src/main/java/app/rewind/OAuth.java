package app.rewind;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sign-in with a code (OAuth device flow), as TV apps do: the TV shows a short code, you enter it
 * on your phone or computer, and the TV is signed in. Tokens are kept on the device.
 */
final class OAuth {
    static final class DeviceCode {
        String deviceCode, userCode, verifyUrl, verifyUrlComplete;
        int intervalSec = 5;
        long expiresAt;
    }

    /** Endpoints and client for one service. */
    static final class Config {
        String deviceUrl, tokenUrl, clientId, clientSecret, scope, scopeParam = "scope";
    }

    private final SharedPreferences p;
    private final Config cfg;

    OAuth(String name, Config cfg) {
        this.p = Provider.app.getSharedPreferences("auth_" + name, 0);
        this.cfg = cfg;
    }

    /** Made with these credentials (keys can change in Settings). */
    boolean clientIs(String id, String secret) {
        return eq(cfg.clientId, id) && eq(cfg.clientSecret, secret);
    }

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }

    boolean configured() {
        return cfg.clientId != null && !cfg.clientId.isEmpty();
    }

    boolean signedIn() {
        return !p.getString("refresh", "").isEmpty() || !p.getString("access", "").isEmpty();
    }

    String userName() {
        return p.getString("user", "");
    }

    String userId() {
        return p.getString("userId", "");
    }

    void setUser(String id, String name) {
        p.edit().putString("userId", id).putString("user", name).apply();
    }

    void signOut() {
        p.edit().clear().apply();
    }

    DeviceCode start() throws IOException {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("client_id", cfg.clientId);
        f.put(cfg.scopeParam, cfg.scope);
        JSONObject o = (JSONObject) Http.postForm(cfg.deviceUrl, f);
        DeviceCode d = new DeviceCode();
        d.deviceCode = J.str(o, "device_code");
        d.userCode = J.str(o, "user_code");
        d.verifyUrl = J.first(J.str(o, "verification_uri"), J.str(o, "verification_url"));
        d.verifyUrlComplete = J.str(o, "verification_uri_complete");
        d.intervalSec = Math.max(2, o.optInt("interval", 5));
        d.expiresAt = System.currentTimeMillis() + o.optLong("expires_in", 600) * 1000;
        return d;
    }

    /** True once signed in; false while still waiting for the code to be entered. Throws if refused or expired. */
    boolean poll(DeviceCode d) throws IOException {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("client_id", cfg.clientId);
        boolean hasSecret = cfg.clientSecret != null && !cfg.clientSecret.isEmpty();
        if (hasSecret) f.put("client_secret", cfg.clientSecret);
        else f.put(cfg.scopeParam, cfg.scope);
        f.put("device_code", d.deviceCode);
        f.put("grant_type", "urn:ietf:params:oauth:grant-type:device_code");
        try {
            save((JSONObject) Http.postForm(cfg.tokenUrl, f));
            return true;
        } catch (Http.HttpError e) {
            String b = e.body;
            if (b.contains("authorization_pending") || b.contains("slow_down")) return false;
            if (b.contains("expired")) throw new IOException("The code expired. Try again.");
            if (b.contains("denied")) throw new IOException("Sign-in was declined.");
            throw new IOException(friendlyError(e));
        }
    }

    static String friendlyError(Http.HttpError e) {
        try {
            JSONObject o = new JSONObject(e.body);
            String desc = J.first(J.str(o, "error_description"), J.str(o, "message"), J.str(o, "error"));
            if (!desc.isEmpty()) return desc;
        } catch (Exception ignored) {
        }
        return e.getMessage();
    }

    private void save(JSONObject o) {
        SharedPreferences.Editor e = p.edit();
        e.putString("access", J.str(o, "access_token"));
        String refresh = J.str(o, "refresh_token");
        if (!refresh.isEmpty()) e.putString("refresh", refresh);
        e.putLong("expiresAt", System.currentTimeMillis() + Math.max(60, o.optLong("expires_in", 3600) - 60) * 1000);
        e.apply();
    }

    /** A current access token, refreshed when it has expired. */
    synchronized String token(boolean forceRefresh) throws IOException {
        String access = p.getString("access", "");
        if (!forceRefresh && !access.isEmpty() && System.currentTimeMillis() < p.getLong("expiresAt", 0)) return access;
        String refresh = p.getString("refresh", "");
        if (refresh.isEmpty()) {
            if (access.isEmpty()) throw new Http.HttpError(401, "not signed in");
            return access;
        }
        Map<String, String> f = new LinkedHashMap<>();
        f.put("client_id", cfg.clientId);
        if (cfg.clientSecret != null && !cfg.clientSecret.isEmpty()) f.put("client_secret", cfg.clientSecret);
        f.put("grant_type", "refresh_token");
        f.put("refresh_token", refresh);
        try {
            save((JSONObject) Http.postForm(cfg.tokenUrl, f));
        } catch (Http.HttpError e) {
            if (e.code == 400 || e.code == 401) signOut(); // refresh token no longer valid: sign in again
            throw e;
        }
        return p.getString("access", "");
    }
}
