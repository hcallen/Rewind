package app.rewind;

import java.io.IOException;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

/** Version numbers compare as numbers, part by part, so the update check offers 1.0 over 0.10.x. */
public class UpdaterTest {
    @Test
    public void oneZeroIsNewerThanZeroTen() {
        assertTrue(Updater.compare("1.0.0", "0.10.13") > 0);
        assertTrue(Updater.compare("v1.0.0", "0.10.13") > 0);
        assertTrue(Updater.compare("1.0", "0.10.13") > 0);
        assertEquals(0, Updater.compare("1.0", "1.0.0"));
        assertTrue(Updater.compare("0.10.13", "0.9.20") > 0);
        assertTrue(Updater.compare("1.0.1", "1.0.0") > 0);
    }

    private static JSONObject asset(String name, String url, long size) throws Exception {
        return new JSONObject().put("name", name).put("browser_download_url", url).put("size", size);
    }

    /** GitHub's answer for a newer release: its version, notes, and the Sidestream.apk asset even when other APKs are listed first. */
    @Test
    public void newerReleaseOffersSidestreamApk() throws Exception {
        JSONObject o = new JSONObject().put("tag_name", "v1.2.0").put("body", "- Faster chat")
                .put("assets", new JSONArray()
                        .put(asset("notes.txt", "https://example.com/notes.txt", 10))
                        .put(asset("Rewind.apk", "https://example.com/Rewind.apk", 99))
                        .put(asset("Sidestream.apk", "https://example.com/Sidestream.apk", 1_200_000)));
        Updater.Release r = Updater.releaseFrom(o, "1.1.1");
        assertEquals("1.2.0", r.version);
        assertEquals("- Faster chat", r.notes);
        assertEquals("https://example.com/Sidestream.apk", r.apkUrl);
        assertEquals(1_200_000, r.size);
    }

    @Test
    public void sameOrOlderReleaseOffersNothing() throws Exception {
        JSONObject apk = new JSONObject().put("assets", new JSONArray().put(asset("Sidestream.apk", "https://example.com/Sidestream.apk", 1)));
        assertNull(Updater.releaseFrom(new JSONObject(apk.toString()).put("tag_name", "v1.1.1"), "1.1.1"));
        assertNull(Updater.releaseFrom(new JSONObject(apk.toString()).put("tag_name", "1.0.0"), "1.1.1"));
        assertNull(Updater.releaseFrom(new JSONObject(apk.toString()), "1.1.1")); // no tag at all
    }

    /** A release published before its APK was uploaded (or with only notes) says so rather than offering nothing to install. */
    @Test
    public void releaseWithoutApkSaysSo() throws Exception {
        JSONObject o = new JSONObject().put("tag_name", "v2.0.0")
                .put("assets", new JSONArray().put(asset("notes.txt", "https://example.com/n", 1)).put(asset("Sidestream.apk", "", 5)));
        IOException e = assertThrows(IOException.class, () -> Updater.releaseFrom(o, "1.1.1"));
        assertTrue(e.getMessage().contains("2.0.0"));
        assertThrows(IOException.class, () -> Updater.releaseFrom(new JSONObject().put("tag_name", "v2.0.0"), "1.1.1"));
    }

    /** A release with only the app's first file name (or any other APK): that one is offered. */
    @Test
    public void anyApkWhenNoSidestreamApk() throws Exception {
        JSONObject o = new JSONObject().put("tag_name", "v1.1.2")
                .put("assets", new JSONArray().put(asset("Rewind.apk", "https://example.com/r.apk", 7)));
        assertEquals("https://example.com/r.apk", Updater.releaseFrom(o, "1.1.1").apkUrl);
    }
}
