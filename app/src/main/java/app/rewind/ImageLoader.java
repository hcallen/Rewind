package app.rewind;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/** Minimal logo loader: background download, downsampling, memory cache. */
final class ImageLoader {
    /** One cache for every screen (each used to keep its own 24 MB), sized to what the device allows. */
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(
            (int) Math.min(32L << 20, Runtime.getRuntime().maxMemory() / 6)) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private final java.util.Map<String, Long> failed = Collections.synchronizedMap(new java.util.HashMap<>());
    private final java.util.Map<ImageView, String> targets = Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private final ExecutorService pool = Workers.IMAGES;
    /** The screen closed: nothing more is fetched for it. */
    private volatile boolean closed;
    /** Pictures being fetched: a second card wanting one waits for the same download. */
    private final Set<String> loading = Collections.synchronizedSet(new HashSet<>());
    private final Handler main = new Handler(Looper.getMainLooper());

    void load(final String url, final ImageView iv, final int maxPx) {
        final String key = url + "@" + maxPx;
        iv.setTag(key);
        targets.put(iv, key);
        Long failedAt = url == null ? null : failed.get(url);
        if (url == null || url.isEmpty() || (failedAt != null && System.currentTimeMillis() - failedAt < 60_000)) {
            iv.setImageDrawable(null);
            return;
        }
        Bitmap hit = cache.get(key);
        if (hit != null) {
            iv.setImageBitmap(hit);
            return;
        }
        iv.setImageDrawable(null);
        if (closed) return; // the screen is closing
        if (!loading.add(key)) return; // already on its way: shown on every card waiting for it
        try {
            pool.execute(() -> {
                if (closed || !targets.containsValue(key)) { // every card that wanted it was recycled before we started
                    loading.remove(key);
                    return;
                }
                Bitmap bmp = null;
                try {
                    byte[] data = Http.getImage(url, 3 * 1024 * 1024);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int sample = 1;
                    if (maxPx > 0) {
                        while (o.outWidth / (sample * 2) >= maxPx && o.outHeight / (sample * 2) >= maxPx / 2) sample *= 2;
                    }
                    boolean opaque = "image/jpeg".equals(o.outMimeType); // no see-through parts: half the memory
                    o = new BitmapFactory.Options();
                    o.inSampleSize = sample;
                    if (opaque) {
                        o.inPreferredConfig = Bitmap.Config.RGB_565;
                        o.inDither = true;
                    }
                    bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                } catch (Exception | OutOfMemoryError ignored) {
                }
                final Bitmap result = bmp;
                if (result == null) failed.put(url, System.currentTimeMillis());
                else cache.put(key, result);
                main.post(() -> {
                    loading.remove(key);
                    if (result == null) return;
                    java.util.List<ImageView> waiting = new java.util.ArrayList<>();
                    synchronized (targets) {
                        for (java.util.Map.Entry<ImageView, String> e : targets.entrySet())
                            if (key.equals(e.getValue())) waiting.add(e.getKey());
                    }
                    for (ImageView v : waiting) if (key.equals(v.getTag())) v.setImageBitmap(result);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            loading.remove(key);
        }
    }

    void shutdown() {
        closed = true;
        main.removeCallbacksAndMessages(null);
    }
}
