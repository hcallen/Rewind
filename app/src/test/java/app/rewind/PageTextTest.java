package app.rewind;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

/** Reading pages and pasted text: the right parts found, and no text that takes forever. */
public class PageTextTest {
    private static final String QUOTE = "\"";

    private static String many(String s) {
        StringBuilder b = new StringBuilder();
        while (b.length() < 2 << 20) b.append(s);
        return b.toString();
    }

    @Test
    public void linksAndNames() {
        assertEquals("demo", J.before("demo/live?x#y", "/?#"));
        assertEquals("demo", J.before("demo", "/?#"));
        assertEquals("", J.before("", "/?#"));
        assertEquals("demo", BitChuteProvider.clean(" https://www.bitchute.com/channel/demo/?a=1 "));
        assertEquals("demo", VaughnProvider.clean("https://vaughn.live/Demo#chat"));
        assertEquals(Arrays.asList("demo_one", "demo_two"), Importer.twitchLogins("@Demo_One, https://www.twitch.tv/demo_two/videos?x=1 demo_one"));
    }

    @Test
    public void popUpsStayShort() {
        assertEquals("Imported 1 channel.", J.brief("Imported 1 channel."));
        assertEquals(301, J.brief(many("#")).length());
    }

    @Test
    public void tags() {
        assertEquals(" Demo  <> end", J.stripTags("<b class='x'>Demo</b> <> end"));
        assertEquals("a < b", J.stripTags("a < b"));
        assertEquals("a<", J.stripTags("a<"));
        assertEquals(Arrays.asList("1", "2"), J.between("<i>1</i><i>2</i><i>3", "<i>", "</i>"));
    }

    @Test
    public void rumblePages() {
        Map<String, Channel> out = new LinkedHashMap<>();
        Importer.parseRumbleHtml("<a href=\"/c/DemoOne\" class=\"x\"><img src='a'> <b>Demo  One</b></A>"
                + "<a href='https://rumble.com/user/demo2'>Demo &amp; Two</a><a href=\"/c/cut", out);
        assertEquals(2, out.size());
        assertEquals("Demo One", out.get("rumble:c/demoone").name);
        assertEquals("Demo & Two", out.get("rumble:user/demo2").name);
        assertEquals("{\"items\":[1]}", RumbleProvider.itemsJson("<script type=\"application/json\">{\"a\":1}</script>"
                + "<script type=\"application/json\">\n {\"items\":[1]} \n</script>"));
        assertEquals("", RumbleProvider.itemsJson("<html></html>"));
        assertEquals("https://x/a.jpg", RumbleProvider.thumb("<img class=\"thumbnail__image a\" alt=\"b\" src=\"https://x/a.jpg\">"));
        assertEquals("", RumbleProvider.thumb("<img class=\"thumbnail__image\"><img src=\"https://x/other.jpg\">"));
        assertEquals("Demo & live", RumbleProvider.title("<h3 class=\"a\" title=\"Demo &amp; live\">"));
        assertEquals(12_300, RumbleProvider.followers("<span>12.3K&nbsp;\n   Followers</span>"));
        assertEquals(Collections.singletonMap("12", "https://x/a.jpg"),
                RumbleProvider.cssAvatars("i.user-image--img--id-9 { color: red } i.user-image--img--id-12 { color: red; background-image: url('https://x/a.jpg'); }"));
    }

    @Test
    public void kickPage() {
        assertEquals(Arrays.asList("demo-one"), Importer.parseKickFollowingHtml("kick.com <a href=\"/outside\">x</a>"
                + "<section class=\"a\" id=\"channels\"><a class=\"[&>b]:c\" href=\"/Demo-One\">x</a></section><a href=\"/after\">y</a>"));
    }

    @Test
    public void bitChutePlaylist() {
        assertEquals("https://x/a.m3u8?b=1", BitChuteProvider.playlist("var media_url = 'https://x/a.mp4'; media_url = 'https://x/a.m3u8?b=1';"));
        assertEquals("", BitChuteProvider.playlist("var media_url = '';"));
    }

    @Test
    public void youTube() {
        assertEquals("Demo", YouTubeWeb.withoutSite(" Demo - YouTube "));
        assertEquals("Demo YouTube", YouTubeWeb.withoutSite("Demo YouTube"));
        assertEquals("", YouTubeWeb.withoutSite(" - YouTube"));
        assertEquals(1_770_091_506_000L /* 2026-02-03 04:05:06 UTC */, YouTubeWeb.newestEntry("<feed><published>2026-09-09T00:00:00+00:00</published>"
                + "<entry><published>2026-01-01T00:00:00+00:00</published></entry>"
                + "<entry><published>2026-02-03T04:05:06+00:00</published></entry></feed>"));
        assertEquals(0, YouTubeWeb.newestEntry("<feed><published>2026-09-09T00:00:00+00:00</published></feed>"));
    }

    /** 2 MB of each text that used to take minutes or hours. */
    @Test(timeout = 20_000)
    public void hostileTextStaysQuick() {
        Map<String, Channel> out = new LinkedHashMap<>();
        BitChuteProvider.clean(many("#") + " x");
        VaughnProvider.clean(many("/") + " x");
        Importer.twitchLogins(many("#") + " x");
        Importer.parseRumbleHtml(many("href=\"/c/!\""), out);
        Importer.parseRumbleHtml(many("href=\"/c/!\">a"), out);
        Importer.parseRumbleHtml("href=\"/c/demo\">" + many("<") + "</a>", out);
        Importer.parseKickFollowingHtml("kick.com " + many("<section b"));
        Importer.parseKickFollowingHtml("kick.com " + many("<a b"));
        Importer.parseKickFollowingHtml("kick.com " + many("<a b" + QUOTE));
        RumbleProvider.itemsJson("<script type=\"application/json\">{\"items\"" + many("\t"));
        RumbleProvider.itemsJson(many("<script type=\"application/json\">"));
        RumbleProvider.thumb(many("class=\"thumbnail__image\""));
        RumbleProvider.cssAvatars(many("i.user-image--img--id-0{background-image:url(("));
        RumbleProvider.cssAvatars("i.user-image--img--id-0{" + many("background-image:url(("));
        RumbleProvider.title(many("<h3"));
        RumbleProvider.followers(many(","));
        RumbleProvider.followers(many("1 "));
        YouTubeWeb.withoutSite(many("\t") + "x");
        YouTubeWeb.newestEntry(many("<entry><yt:videoId>;</yt:videoId>"));
        BitChuteProvider.playlist(many("media_url='https://!.m3u8"));
        BitChuteProvider.playlist("media_url='https://!" + many(".m3u8"));
    }
}
