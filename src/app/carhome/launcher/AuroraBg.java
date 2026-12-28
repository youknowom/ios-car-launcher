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

        p.setShader(new LinearGradient(0, 0, bw, bh,
                scene == 0 ? 0xFF0E1B3A : scene == 1 ? 0xFF1A1024 : 0xFF070A1D,
                0xFF090B1A, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, bw, bh, p);

        if (scene == 0) {
            glow(cv, p, bw * 0.22f, bh * 0.78f, bw * 0.56f, 0x88357AD6);
            glow(cv, p, bw * 0.14f, bh * 0.20f, bw * 0.45f, 0x552256A6);
            glow(cv, p, bw * 0.76f, bh * 0.22f, bw * 0.44f, 0x55422B82);
        } else if (scene == 1) {
            glow(cv, p, bw * 0.20f, bh * 0.74f, bw * 0.55f, 0x88CC5B29);
            glow(cv, p, bw * 0.36f, bh * 0.88f, bw * 0.45f, 0x66A83254);
            glow(cv, p, bw * 0.78f, bh * 0.18f, bw * 0.46f, 0x775E2485);
        } else {
            glow(cv, p, bw * 0.18f, bh * 0.24f, bw * 0.52f, 0x771C3B88);
            glow(cv, p, bw * 0.76f, bh * 0.16f, bw * 0.48f, 0x885A1C8C);
            glow(cv, p, bw * 0.58f, bh * 0.88f, bw * 0.52f, 0x5575185F);
            glow(cv, p, bw * 0.12f, bh * 0.80f, bw * 0.42f, 0x66163F7A);
        }
        return bm;
    }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int color) {
        p.setShader(new RadialGradient(x, y, r, color, 0x00000000, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    @Override protected void onDraw(Canvas c) {
        if (caches[0] == null) return;
        android.graphics.Rect dst = new android.graphics.Rect(0, 0, getWidth(), getHeight());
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
