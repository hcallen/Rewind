package app.rewind;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** How busy chat was across a past stream, drawn above the progress bar to find the big moments. */
final class Heat extends View {
    private float[] values;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    Heat(Context c) {
        super(c);
    }

    void set(float[] v) {
        values = v;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (values == null || values.length == 0) return;
        float w = getWidth() / (float) values.length, h = getHeight();
        for (int i = 0; i < values.length; i++) {
            float v = values[i];
            paint.setColor(v > 0.66f ? 0xFFFF6B4A : v > 0.33f ? 0xFFFFC34A : 0x995EE37A);
            float bh = Math.max(1f, v * h);
            c.drawRect(i * w + 1, h - bh, (i + 1) * w - 1, h, paint);
        }
    }

    /** Messages per second at `n` points through the stream, scaled 0..1. Slow: call off the main thread. */
    static float[] compute(ChatSource src, long startedAt, long durMs, int n) {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<Float>> parts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final long at = startedAt + durMs * i / n + durMs / (2L * n);
            parts.add(pool.submit(() -> {
                List<ChatSource.Message> m = src.after(at);
                if (m.size() < 2) return (float) m.size() / 60f;
                long span = Math.max(1000, m.get(m.size() - 1).at - Math.max(at, m.get(0).at));
                return m.size() * 1000f / span;
            }));
        }
        float[] out = new float[n];
        float max = 0;
        for (int i = 0; i < n; i++) {
            try {
                out[i] = parts.get(i).get();
            } catch (Exception e) {
                out[i] = 0;
            }
            max = Math.max(max, out[i]);
        }
        pool.shutdownNow();
        if (max <= 0) return null;
        for (int i = 0; i < n; i++) out[i] = (float) Math.sqrt(out[i] / max); // sqrt: quieter parts stay visible
        return out;
    }
}
