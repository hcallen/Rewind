package app.rewind;

import android.app.Activity;

import org.json.JSONObject;

import java.util.Collections;

/** What's on the TV, for the phone page's "On your TV": every stream on the screen (several in multi-view). */
final class NowOnTv {
    private static volatile java.lang.ref.WeakReference<Activity> nowOwner = new java.lang.ref.WeakReference<>(null);
    private static volatile java.util.List<Now> nowStreams = Collections.emptyList();

    /** A stream on the TV, for the phone page: one, or each of several in multi-view ({@code active}: the highlighted one). */
    static final class Now {
        final String title, channel, service, url;
        final boolean live;
        boolean active;

        Now(String title, String channel, String service, boolean live, String url) {
            this.title = title == null ? "" : title;
            this.channel = channel == null ? "" : channel;
            this.service = service == null ? "" : service;
            this.live = live;
            this.url = url == null ? "" : url;
        }
    }

    /** What's on now: every stream on the screen. */
    static void setNow(Activity owner, java.util.List<Now> streams) {
        nowOwner = new java.lang.ref.WeakReference<>(owner);
        nowStreams = Collections.unmodifiableList(new java.util.ArrayList<>(streams));
        changed();
    }

    static void clearNow(Activity owner) {
        if (nowOwner.get() == owner) {
            nowOwner = new java.lang.ref.WeakReference<>(null);
            nowStreams = Collections.emptyList();
            changed();
        }
    }

    private static volatile String lastSummary = "";

    /** A change in what plays goes into the crash reports' trail (only when it really changed). */
    private static void changed() {
        String s = summary();
        if (s.equals(lastSummary)) return;
        lastSummary = s;
        Crashes.note("Playing: " + s);
    }

    /** What plays now, for crash reports: services and live or past only, no titles, channels or links. */
    static String summary() {
        return Crashes.playing(nowOwner.get() != null ? nowStreams : Collections.<Now>emptyList());
    }


    /**
     * The phone page's "On your TV": the highlighted stream's title, channel, service and link at the top (as before),
     * and {@code streams}: every stream on the screen, in order, the highlighted one marked {@code active}.
     */
    static JSONObject nowJson(java.util.List<Now> streams) throws org.json.JSONException {
        Now on = null;
        for (Now n : streams) if (on == null || n.active && !on.active) on = n;
        boolean watching = on != null && !on.title.isEmpty();
        JSONObject o = new JSONObject();
        o.put("watching", watching);
        o.put("title", watching ? on.title : "");
        o.put("channel", watching ? on.channel : "");
        o.put("service", watching ? on.service : "");
        o.put("live", watching && on.live);
        o.put("url", watching ? on.url : "");
        org.json.JSONArray all = new org.json.JSONArray();
        if (watching)
            for (Now n : streams)
                if (!n.title.isEmpty()) all.put(new JSONObject().put("title", n.title).put("channel", n.channel)
                        .put("service", n.service).put("live", n.live).put("url", n.url).put("active", n == on));
        o.put("streams", all);
        return o;
    }

    /** What's on now, as the phone page reads it. */
    static JSONObject json() throws org.json.JSONException {
        return nowJson(nowOwner.get() != null ? nowStreams : Collections.<Now>emptyList());
    }

    private NowOnTv() {
    }
}
