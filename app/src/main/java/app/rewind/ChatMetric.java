package app.rewind;

import java.util.ArrayList;
import java.util.List;

/** One switch per overlay row. The player, TV settings and phone page share these capabilities. */
enum ChatMetric {
    CHATTERS("Chatters"), MESSAGES("Messages"), BUSIEST("Busiest moment"),
    TOP_CHATTER("Top chatter"), TOP_EMOTE("Top emote"), ROLES("Of chatters"),
    BANS("Bans"), TIMEOUTS("Timeouts"), DELETED("Deleted messages"),
    CLEARED("Chat cleared"), TIERS("Sub tiers"), SUBS("Subs"), GIFTS("Gifted subs"), BITS("Bits"), RAIDS("Raids"),
    SUPER_CHATS("Super Chats"), STICKERS("Super Stickers"), MEMBERS("Memberships"),
    GIFTED_MEMBERS("Gifted memberships"), PAID_TOTAL("Paid chat total"), SUPPORT("Support");

    static final String PREFIX = "chatMetric_";
    final String label;

    ChatMetric(String label) {
        this.label = label;
    }

    boolean supported(Service s) {
        if (s == null || !s.liveChat()) return false;
        switch (this) {
            case CHATTERS:
            case MESSAGES:
            case TOP_CHATTER: return true;
            case BUSIEST: return s == Service.KICK; // whole-stream samples on replays
            case TOP_EMOTE: return s != Service.ODYSEE; // plain text only
            case ROLES: return s == Service.KICK || s == Service.TWITCH || s == Service.RUMBLE || s == Service.YOUTUBE;
            case SUPER_CHATS:
            case STICKERS:
            case MEMBERS:
            case GIFTED_MEMBERS:
            case PAID_TOTAL: return s == Service.YOUTUBE;
            case SUPPORT: return s == Service.ODYSEE || s == Service.RUMBLE;
            default: return s == Service.TWITCH;
        }
    }

    boolean availableDuring(Service service, boolean replay) {
        return supported(service) && (this != BUSIEST || replay);
    }

    static ChatMetric supportKind(String name) {
        switch (name) {
            case "Super Chats": return SUPER_CHATS;
            case "Super Stickers": return STICKERS;
            case "Memberships": return MEMBERS;
            case "Gifted memberships": return GIFTED_MEMBERS;
            default: return SUPPORT;
        }
    }

    String key(Service s) {
        return PREFIX + s.name() + "_" + name();
    }

    String settingLabel(Service s) {
        if (this == SUPPORT && s == Service.ODYSEE) return "Tips";
        if (this == SUPPORT && s == Service.RUMBLE) return "Rants";
        return label;
    }

    static List<Service> services() {
        List<Service> out = new ArrayList<>();
        for (Service s : Service.values()) if (s.liveChat() && Provider.shown(s)) out.add(s);
        return out;
    }
}
