package app.rewind;

import java.io.Serializable;

/** A channel on any service. */
final class Channel implements Serializable {
    Service service = Service.KICK;
    /** The service's own id: Kick slug, Twitch user id, YouTube channel id, Rumble path ("c/name"). */
    String id = "";
    /** Handle used in links: Kick slug, Twitch login, YouTube handle, Rumble path. */
    String login = "";
    String name = "";
    String avatar = "";
    String bio = "";
    long followers;
    long numericId; // Kick's numeric channel id

    boolean live;
    String liveTitle = "";
    String liveCategory = "";
    /** Language of the live stream, as the service gives it ("en" or "English"); empty if unknown. */
    String language = "";
    long viewers;
    String liveThumb = "";
    long liveStartedAt;
    /** Kick and Rumble: a live HLS URL the app's own player can play. */
    String playUrl = "";
    /** Twitch / YouTube / Rumble: the id of the live video (YouTube video id, Rumble permalink). */
    String liveVideoId = "";
    boolean hasPastStreams = true;

    String key() {
        return service.name() + ":" + id;
    }

    String thumbUrl() {
        if (!liveThumb.isEmpty()) return liveThumb;
        if (service == Service.KICK && numericId > 0)
            return "https://web.kick.com/api/v1/channels/" + numericId + "/thumbnail.jpeg?height=360";
        return "";
    }
}
