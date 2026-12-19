package app.rewind;

import org.junit.Test;

import static org.junit.Assert.*;

/** A link that names a moment ("t=…") opens the past stream at that moment, on every service's link form. */
public class LinkStartTest {
    @Test public void readsEveryFormOfMoment() {
        assertEquals(3_480_000, SiteLinks.startMs("youtube.com/watch?v=abcdefghijk&t=3480"));
        assertEquals(3_480_000, SiteLinks.startMs("youtu.be/abcdefghijk?t=3480s"));
        assertEquals(3_723_000, SiteLinks.startMs("twitch.tv/videos/123?t=1h2m3s"));
        assertEquals(120_000, SiteLinks.startMs("twitch.tv/videos/123?t=2m"));
        assertEquals(90_000, SiteLinks.startMs("rumble.com/v7demo-a-demo.html?start=90"));
        assertEquals(45_000, SiteLinks.startMs("odysee.com/@demo/a-demo?t=45&lang=en"));
    }

    @Test public void noMomentMeansNone() {
        assertEquals(0, SiteLinks.startMs("youtube.com/watch?v=abcdefghijk"));
        assertEquals(0, SiteLinks.startMs("youtube.com/watch?v=abcdefghijk&list=xyz"));
        assertEquals(0, SiteLinks.startMs("example.com/?at=99")); // another parameter ending in t
        assertEquals(0, SiteLinks.startMs("twitch.tv/videos/123?t="));
        assertEquals(0, SiteLinks.startMs(null));
    }

    /** The links Sidestream's own "Open on your phone" codes make open back at the same second. */
    @Test public void sidestreamsOwnLinksComeBackAtTheSameMoment() {
        long at = 3_723_000;
        for (Service s : new Service[]{Service.TWITCH, Service.YOUTUBE, Service.KICK, Service.RUMBLE, Service.ODYSEE}) {
            Video v = new Video();
            v.service = s;
            v.id = s == Service.RUMBLE ? "v7demo-a-demo" : "abcdefghijk";
            v.channelLogin = "@demo";
            String link = SiteLinks.link(v, at);
            assertEquals(s + ": " + link, at, SiteLinks.startMs(link));
        }
    }
}
