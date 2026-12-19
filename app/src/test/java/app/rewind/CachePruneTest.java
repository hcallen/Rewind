package app.rewind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import org.junit.Test;

/**
 * The picture cache is pruned on a background thread while chats save and touch pictures. A file's time read again
 * during the sort could change under it, and the sort then threw "Comparison method violates its general contract!",
 * which closed Sidestream (seen on the Fire TV turning Merge chats off with four Twitch streams).
 */
public class CachePruneTest {
    /** A picture whose time is different each time it's read, as if touched in the middle of the sort; it counts deletes. */
    static final class Touched extends File {
        final java.util.Random touches;
        final long size;
        boolean deleted;

        Touched(int i, long size, java.util.Random touches) {
            super("p" + i);
            this.size = size;
            this.touches = touches;
        }

        @Override
        public long lastModified() {
            return touches.nextInt(1000);
        }

        @Override
        public long length() {
            return size;
        }

        @Override
        public boolean delete() {
            deleted = true;
            return true;
        }
    }

    /** 50 caches, each touched in its own (repeatable) way: sorting by times read during the sort threw for several. */
    @Test
    public void timesChangingDuringTheSortDontThrow() {
        for (int seed = 0; seed < 50; seed++) {
            java.util.Random touches = new java.util.Random(seed);
            Touched[] files = new Touched[3000];
            for (int i = 0; i < files.length; i++) files[i] = new Touched(i, 10, touches);
            Emotes.prune(files, 1000, 500); // 30,000 bytes: prune to 500
            int left = 0;
            for (Touched f : files) if (!f.deleted) left++;
            assertEquals("cache " + seed, 50, left); // 500 bytes of 10-byte files
        }
    }

    /** Fixed times: the oldest go first, until no more than {@code keep} bytes remain. */
    @Test
    public void oldestGoFirst() {
        long[] times = {500, 100, 400, 200, 300};
        File[] files = new File[times.length];
        boolean[] gone = new boolean[times.length];
        for (int i = 0; i < times.length; i++) {
            final int k = i;
            files[i] = new File("q" + i) {
                @Override
                public long lastModified() {
                    return times[k];
                }

                @Override
                public long length() {
                    return 100;
                }

                @Override
                public boolean delete() {
                    gone[k] = true;
                    return true;
                }
            };
        }
        Emotes.prune(files, 400, 250); // 500 bytes: the 3 oldest go (times 100, 200, 300), 200 bytes left
        assertTrue(gone[1] && gone[3] && gone[4]);
        assertFalse(gone[0] || gone[2]);
    }

    /** Chat stats and stream heat maps keep their newest files: the older ones go. */
    @Test
    public void keepNewestKeepsTheNewest() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("prune").toFile();
        try {
            long[] times = {3_000_000, 1_000_000, 5_000_000, 2_000_000, 4_000_000};
            for (int i = 0; i < times.length; i++) {
                File f = new File(dir, "f" + i);
                assertTrue(f.createNewFile());
                assertTrue(f.setLastModified(times[i]));
            }
            CacheLimit.keepNewest(dir, 2);
            java.util.Set<String> left = new java.util.TreeSet<>(java.util.Arrays.asList(dir.list()));
            assertEquals("[f2, f4]", left.toString()); // times 5,000,000 and 4,000,000
            CacheLimit.keepNewest(dir, 5); // already under: nothing goes
            assertEquals(2, dir.list().length);
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
    }

    /** No sort reads a file's date while sorting (CacheLimit.oldestFirst reads each once). */
    @Test
    public void noSortReadsDatesWhileSorting() throws Exception {
        // Every way of reading a date: lastModified(), File::lastModified, and through a comparator kept in a variable.
        java.util.regex.Pattern date = java.util.regex.Pattern.compile("lastModified\\b");
        StringBuilder found = new StringBuilder();
        for (File f : Sources.mainFiles()) {
            String[] lines = Sources.main(f.getName()).split("\n");
            for (int i = 0; i < lines.length; i++) {
                if (!date.matcher(lines[i]).find()) continue;
                // Allowed only where CacheLimit reads each file's date once, before sorting.
                if (lines[i].contains("::lastModified") || lines[i].contains("Comparator") || lines[i].contains("sort(")
                        || lines[i].contains("compare("))
                    found.append(f.getName()).append(':').append(i + 1).append(' ');
            }
        }
        assertEquals("", found.toString());
    }
}
