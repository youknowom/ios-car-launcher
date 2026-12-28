package app.carhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Ambient CarPlay aurora background synced to the car widget's morning / evening / night cycle.
 * Three tiny half-res cached bitmaps cross-faded cleanly via alpha (zero blur, 60fps on 1 GB RAM).
 */
final class AuroraBg extends View {
    private final boolean light;
    private final Bitmap[] caches = new Bitmap[3];
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Rect destination = new android.graphics.Rect();
    private int cw, ch;
    private int prevScene = 0, activeScene = 0;
    private float fade = 1f;

    AuroraBg(Context c, boolean light) {
        super(c);
        this.light = light;
    }

    void setScene(int prev, int active, float f) {
        if (prev == prevScene && active == activeScene && Math.abs(f - fade) < 0.01f) return;
        prevScene = prev;
        activeScene = active;
        fade = f;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        if (cw == w && ch == h && caches[0] != null) return;
        for (int i = 0; i < 3; i++) {
            if (caches[i] != null) { caches[i].recycle(); caches[i] = null; }
        }
        cw = w;
        ch = h;
        int bw = Math.max(1, w / 2), bh = Math.max(1, h / 2);
        caches[0] = renderScene(bw, bh, 0); // Morning: cool sky-blue ambient glow
        caches[1] = renderScene(bw, bh, 1); // Evening: warm sunset orange + violet glow
        caches[2] = renderScene(bw, bh, 2); // Night: deep midnight indigo-purple glow
    }

    private Bitmap renderScene(int bw, int bh, int scene) {
        Bitmap bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (light) {
            p.setShader(new LinearGradient(0, 0, bw, bh,
                    new int[] {0xFFDAE8F8, 0xFFE9EDF9, 0xFFD7DFF2}, null, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, bw, bh, p);
            return bm;
        }
        int[] colors = scene == 0
            ? new int[] {0xFFB9D7EE, 0xFF8BB9DF, 0xFF4B245F, 0xFF3A114E, 0xFF1B0932}
            : scene == 1
            ? new int[] {0xFFFFB694, 0xFFEAA397, 0xFFAA687D, 0xFF46244F, 0xFF25233F}
            : new int[] {0xFF121736, 0xFF1C2444, 0xFF1B2043, 0xFF191E3D, 0xFF171C36};
        p.setShader(new LinearGradient(0, 0, bw, 0, colors,
            new float[] {0f, .32f, .55f, .78f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, bw, bh, p);
        p.setShader(new LinearGradient(0, 0, 0, bh,
            new int[] {0x00000000, 0x00000000, 0x66303751, 0xAA171C36},
            new float[] {0f, .47f, .78f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, bw, bh, p);
        return bm;
    }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int color) {
        p.setShader(new RadialGradient(x, y, r, color, 0x00000000, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    @Override protected void onDraw(Canvas c) {
        if (caches[0] == null) return;
        destination.set(0, 0, getWidth(), getHeight());
        android.graphics.Rect dst = destination;
        if (fade < 1f && prevScene >= 0 && prevScene < 3 && caches[prevScene] != null) {
            paint.setAlpha(255);
            c.drawBitmap(caches[prevScene], null, dst, paint);
            paint.setAlpha(Math.round(255 * fade));
            c.drawBitmap(caches[activeScene], null, dst, paint);
            paint.setAlpha(255);
        } else {
            paint.setAlpha(255);
            c.drawBitmap(caches[activeScene], null, dst, paint);
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        for (int i = 0; i < 3; i++) {
            if (caches[i] != null) { caches[i].recycle(); caches[i] = null; }
        }
    }
}
