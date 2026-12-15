package app.rewind;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Device status: its readings, and one panel per screen in the stream at its corner. */
public class DevicePanelTest {
    /** Rewind's CPU is its share of all the cores over the span, never above 100%; no span, no reading. */
    @Test
    public void cpuShareOfAllCores() {
        assertEquals(10, Diagnostics.Device.cpuPercent(800, 2000, 4)); // 0.8 s of CPU in 2 s on 4 cores
        assertEquals(40, Diagnostics.Device.cpuPercent(800, 2000, 1));
        assertEquals(100, Diagnostics.Device.cpuPercent(9000, 2000, 4));
        assertEquals(-1, Diagnostics.Device.cpuPercent(800, 0, 4));
    }

    /** The device's load is the last minute's number from /proc/loadavg (the Fire TV's real line); unreadable: left out. */
    @Test
    public void loadFromLoadavg() {
        assertEquals("Load 6.7", Diagnostics.Device.load("6.66 7.68 8.89 2/3039 13139\n", 4));
        assertEquals("", Diagnostics.Device.load(null, 4));
        assertEquals("", Diagnostics.Device.load("nonsense", 4));
    }

    /** A TV that refuses /proc/loadavg (logging each refusal) isn't asked again. */
    @Test
    public void loadAskedUntilRefused() throws Exception {
        String src = DriftTest.src("Diagnostics.java");
        assertTrue(src.contains("String avg = noLoad ? null : read(\"/proc/loadavg\");\n            if (avg == null) noLoad = true;"));
        assertEquals(1, src.split("read\\(\"/proc/loadavg\"\\)", -1).length - 1);
    }

    /** The app's memory in use is VmRSS (kB) from /proc/self/status. */
    @Test
    public void memoryFromStatus() {
        assertEquals(210_000L * 1024, Diagnostics.Device.vmRss("Name:\tapp.rewind\nVmHWM:\t  250000 kB\nVmRSS:\t  210000 kB\nRssAnon:\t 90000 kB\n"));
        assertEquals(0, Diagnostics.Device.vmRss(null));
    }

    @Test
    public void downloadRate() {
        assertEquals("6.4 Mbps", Diagnostics.Device.rate(800_000, 1000));
        assertEquals("320 kbps", Diagnostics.Device.rate(40_000, 1000));
        assertEquals("", Diagnostics.Device.rate(40_000, 0));
    }

    /** The title's state is the worst: hot, then low on memory, then warm, else normal. */
    @Test
    public void worstStateFirst() {
        String[] s = Diagnostics.Device.STATES;
        assertEquals("Normal", s[Diagnostics.Device.state(false, 0)]);
        assertEquals("Normal", s[Diagnostics.Device.state(false, -1)]); // a TV that can't tell its heat
        assertEquals("Warm", s[Diagnostics.Device.state(false, 1)]);
        assertEquals("Low on memory", s[Diagnostics.Device.state(true, 1)]);
        assertEquals("Hot", s[Diagnostics.Device.state(true, 2)]);
        assertEquals(s.length, Diagnostics.Device.STATE_COLORS.length);
        assertEquals("12% · Load 6.7 · 4 cores", Diagnostics.Device.join("12%", "", "Load 6.7", null, "4 cores"));
    }

    /** Heat: how near the TV is to slowing itself down, when it can tell (its temperatures aren't open to apps). */
    @Test
    public void heatNearItsLimit() {
        assertEquals("48% of its limit", Diagnostics.Device.nearLimit(0.48f));
        assertEquals("100% of its limit", Diagnostics.Device.nearLimit(1f));
        assertEquals("", Diagnostics.Device.nearLimit(Float.NaN)); // asked too soon, or the TV can't tell
        assertEquals("", Diagnostics.Device.nearLimit(0f));
    }

    /** It goes to the stream at its corner of the screen: whole screen, side by side, a 2x2 grid, and focus. */
    @Test
    public void streamAtTheCorner() {
        int tl = 0, tr = 1, bl = 2, br = 3;
        int[][] one = {{0, 0, 1920, 1080}};
        assertEquals(0, DevicePanel.cornerPane(one, br, 1920, 1080));
        int[][] two = {{0, 270, 960, 540}, {960, 270, 960, 540}};
        assertEquals(0, DevicePanel.cornerPane(two, tl, 1920, 1080));
        assertEquals(1, DevicePanel.cornerPane(two, tr, 1920, 1080));
        assertEquals(1, DevicePanel.cornerPane(two, br, 1920, 1080));
        int[][] three = {{0, 0, 960, 540}, {960, 0, 960, 540}, {480, 540, 960, 540}}; // the third centred below
        assertEquals(1, DevicePanel.cornerPane(three, tr, 1920, 1080));
        assertEquals(2, DevicePanel.cornerPane(three, bl, 1920, 1080));
        assertEquals(2, DevicePanel.cornerPane(three, br, 1920, 1080)); // its bottom-right is nearer than the one above's
        int[][] focus = {{0, 0, 1382, 1080}, {1382, 0, 538, 540}, {1382, 540, 538, 540}}; // one large, the rest on the side
        assertEquals(0, DevicePanel.cornerPane(focus, tl, 1920, 1080));
        assertEquals(1, DevicePanel.cornerPane(focus, tr, 1920, 1080));
        assertEquals(2, DevicePanel.cornerPane(focus, br, 1920, 1080));
        assertEquals(-1, DevicePanel.cornerPane(new int[0][], tl, 1920, 1080));
    }

    /** One panel per screen: made by the player screen alone (never by each stream), and placed at each layout. */
    @Test
    public void madeOncePerScreen() throws Exception {
        File dir = new File("src/main/java/app/rewind");
        int made = 0;
        for (File f : dir.listFiles()) {
            String src = new String(Files.readAllBytes(f.toPath()));
            int n = src.split("new DevicePanel\\(", -1).length - 1;
            if (n > 0) assertEquals(f.getName(), "MultiView.java", f.getName());
            made += n;
        }
        assertEquals(1, made);
        String mv = DriftTest.src("MultiView.java");
        assertTrue(mv.contains("        placeDevice(r);\n    }")); // at the end of every layout
        assertFalse(DriftTest.src("StreamHealth.java").contains("new DevicePanel"));
    }

    /** A bottom corner lifts over the bar along the bottom only while that keeps it off the panels in the top corner above. */
    @Test
    public void bottomPanelsKeepOffTheTop() {
        assertEquals(150, StreamHealth.bottomGap(10, 150, 1080, 300, 0)); // nothing above: over the bar
        assertEquals(150, StreamHealth.bottomGap(10, 150, 1080, 300, 500)); // room enough: 1080-150-300 = 630 > 500
        assertEquals(10, StreamHealth.bottomGap(10, 150, 1080, 300, 700)); // lifting would run into it: stays down
        assertEquals(10, StreamHealth.bottomGap(10, 0, 1080, 300, 700)); // no bar: the usual gap
    }
}
