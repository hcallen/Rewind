package app.rewind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One Home tile for a group member or one of their recordings. */
final class GroupCard {
    final Channel channel;
    final Video video;

    private GroupCard(Channel channel, Video video) {
        this.channel = channel;
        this.video = video;
    }

    /** One playable choice per channel, independent of the Home tile limit. */
    static List<GroupCard> choices(List<Channel> members, Map<String, List<Video>> cache) {
        List<GroupCard> choices = new ArrayList<>();
        for (Channel c : members) {
            List<Video> videos = cache.get(LiveState.key(c));
            if (c.live) choices.add(new GroupCard(c, null));
            else if (videos != null && !videos.isEmpty()) choices.add(new GroupCard(c, videos.get(0)));
        }
        return choices;
    }

    static boolean multi(int count) {
        return count >= 2 && count <= MultiView.MAX;
    }

    static List<GroupCard> row(List<Channel> members, Map<String, List<Video>> cache,
                               String sort, int total, int per) {
        boolean liveFirst = GroupSort.DEFAULT.equals(sort);
        boolean byLive = GroupSort.byLive(sort);
        List<GroupCard> cards = new ArrayList<>();
        boolean waiting = false;
        for (Channel c : members) {
            if (c.live) cards.add(new GroupCard(c, null));
            List<Video> videos = cache.get(LiveState.key(c));
            if (videos == null) waiting |= !c.live;
            if (!c.live && (videos == null ? !liveFirst : videos.isEmpty())) cards.add(new GroupCard(c, null));
            int used = c.live ? 1 : 0;
            if (videos != null) for (Video v : videos) {
                if (per > 0 && used >= per) break;
                cards.add(new GroupCard(c, v));
                used++;
            }
            if (!liveFirst && !byLive && total > 0 && cards.size() >= total) break;
        }
        if (liveFirst && waiting && cards.stream().allMatch(card -> card.kind() == 2)) {
            cards.clear();
            for (Channel c : members) cards.add(new GroupCard(c, null));
        } else if (liveFirst) {
            cards.sort((a, b) -> {
                int order = Integer.compare(a.kind(), b.kind());
                return order != 0 || a.video == null ? order : Long.compare(b.video.startedAt, a.video.startedAt);
            });
        }
        if (byLive) cards.sort((a, b) -> Boolean.compare(b.kind() == 0, a.kind() == 0));
        if (total > 0 && cards.size() > total) cards.subList(total, cards.size()).clear();
        return cards;
    }

    private int kind() {
        return video != null ? 1 : channel.live ? 0 : 2;
    }
}
