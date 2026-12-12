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
    private static volatile boolean lowMemory;
    private static volatile long pressureUntil;
    private static long lastArrow, movingUntil;

    static void configure(boolean low) {
        lowMemory = low;
        cache.resize((int) Math.min((low ? 8L : 32L) << 20, Runtime.getRuntime().maxMemory() / (low ? 12 : 6)));
    }

    static void trim(boolean critical) {
        pressureUntil = android.os.SystemClock.uptimeMillis() + 60_000;
        cache.trimToSize(critical ? 0 : cache.maxSize() / 2);
    }

    static void navigation(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() != android.view.KeyEvent.ACTION_DOWN || k < android.view.KeyEvent.KEYCODE_DPAD_UP || k > android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastArrow < 180) movingUntil = now + 180;
        lastArrow = now;
    }

    private final java.util.Map<String, Long> failed = Collections.synchronizedMap(new java.util.HashMap<>());
    private final java.util.Map<ImageView, String> targets = Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private final ExecutorService pool = Workers.IMAGES;
    /** While a screen opens, pictures you can see come first; the rest wait this long from its opening. */
    private static final long OPENING_MS = 4000;
    private final long openedAt = android.os.SystemClock.uptimeMillis();
    private final android.graphics.Rect seen = new android.graphics.Rect();

    /** The screen closed: nothing more is fetched for it. */
    private volatile boolean closed;
    /** Pictures being fetched: a second card wanting one waits for the same download. */
    private final Set<String> loading = Collections.synchronizedSet(new HashSet<>());
    private final Handler main = new Handler(Looper.getMainLooper());

    void load(final String url, final ImageView iv, final int requested) {
        load(url, iv, requested, false);
    }

    private void load(final String url, final ImageView iv, final int requested, final boolean lookedAgain) {
        long now = android.os.SystemClock.uptimeMillis();
        boolean small = lowMemory || now < pressureUntil;
        int maxPx = small && requested > 0 ? Math.min(requested, 240) : requested;
        final String key = url + "@" + maxPx + (small ? "s" : "");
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
        if (now - openedAt < OPENING_MS && !(iv.getWidth() > 0 && iv.isShown() && iv.getGlobalVisibleRect(seen))) {
            if (iv.getWidth() == 0 && !lookedAgain) {
                // Not laid out yet: look again once the screen is (whether it's on screen isn't known before).
                final android.view.ViewTreeObserver.OnGlobalLayoutListener[] once = {null};
                once[0] = () -> {
                    iv.getViewTreeObserver().removeOnGlobalLayoutListener(once[0]);
                    main.post(() -> {
                        if (!closed && key.equals(iv.getTag())) load(url, iv, requested, true);
                    });
                };
                iv.getViewTreeObserver().addOnGlobalLayoutListener(once[0]);
                return;
            }
            // Off screen (or in a hidden row): after the opening.
            main.postDelayed(() -> {
                if (!closed && key.equals(iv.getTag()) && iv.isAttachedToWindow()) load(url, iv, requested, true);
            }, openedAt + OPENING_MS - now);
            return;
        }
        if (now < movingUntil) {
            main.postDelayed(() -> {
                if (!closed && key.equals(iv.getTag()) && iv.isAttachedToWindow()) load(url, iv, requested, true);
            }, movingUntil - now);
            return;
        }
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
                    // A very wide or tall source must still fit the per-picture allocation budget.
                    while ((long) (o.outWidth / sample) * (o.outHeight / sample) > (small ? 160_000 : 1_000_000)) sample *= 2;
                    boolean opaque = "image/jpeg".equals(o.outMimeType); // no see-through parts: half the memory
                    o = new BitmapFactory.Options();
                    o.inSampleSize = sample;
                    if (opaque) {
                        o.inPreferredConfig = Bitmap.Config.RGB_565;
                        o.inDither = true;
                    }
                    bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                } catch (OutOfMemoryError exhausted) {
                    trim(true);
                } catch (Exception ignored) {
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
                    for (ImageView v : waiting) if (key.equals(v.getTag())) {
                        long wait = movingUntil - android.os.SystemClock.uptimeMillis();
                        if (wait <= 0) v.setImageBitmap(result);
                        else main.postDelayed(() -> {
                            if (!closed && key.equals(v.getTag())) v.setImageBitmap(result);
                        }, wait);
                    }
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
