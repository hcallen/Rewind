package app.rewind;

import java.io.Serializable;

/** A past stream or video on any service (or the recording of a stream that is still live). */
final class Video implements Serializable {
    /** Checked just now that it is still live (not saved). */
    transient boolean liveChecked;
    Service service = Service.KICK;
    String id = "";
    String title = "";
    long durationMs;
    long startedAt; // epoch ms
    String category = "";
    String thumb = "";
    String channelId = "";
    String channelLogin = "";
    String channelName = "";
    String avatar = "";
    /** The recording of a stream that is still live; it keeps growing. */
    boolean live;
    /** Rumble: HLS URL for the app's own player (a DVR playlist while live). */
    String playUrl = "";
    /** How many times it was watched, where the service says (0: unknown). */
    long views;

    String key() {
        return service.name() + ":" + id;
    }
}
