package app.carhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Lightweight static road-map decoration drawn once into a cached Bitmap sized to the widget.
 * Zero network, zero real blur, zero fake ETA or street names — pure decorative vector art.
 */
final class MapArt extends View {
    private final boolean light;
    private boolean navigating;
    private Bitmap cache;
    private int cacheW, cacheH;

    MapArt(Context c, boolean light) {
        super(c);
        this.light = light;
    }

    /** Hide the decorative route while real navigation details are displayed. */
    void setNavigating(boolean on) {
        if (navigating == on) return;
        navigating = on;
        if (cache != null) {
            // The previous bitmap may still be referenced by a rendered frame.
            cache = cacheW > 0 && cacheH > 0 ? render(cacheW, cacheH) : null;
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        if (cache != null && cacheW == w && cacheH == h) return;
        if (cache != null) cache.recycle();
        cacheW = w;
        cacheH = h;
        cache = render(w, h);
    }

    @Override protected void onDraw(Canvas c) {
        if (cache != null) c.drawBitmap(cache, 0, 0, null);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (cache != null) { cache.recycle(); cache = null; }
    }

    private Bitmap render(int w, int h) {
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // Subtle base map tint.
        p.setShader(new LinearGradient(0, 0, w, h,
                light ? 0xFFE6ECF7 : 0xFF151C2F,
                light ? 0xFFD9E3F2 : 0xFF0E1424,
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Soft park / block patches.
        p.setColor(light ? 0x55A7D7B8 : 0x261B4D3E);
        c.drawRoundRect(w * 0.56f, h * 0.08f, w * 0.80f, h * 0.42f, 16, 16, p);
        c.drawRoundRect(w * 0.06f, h * 0.48f, w * 0.30f, h * 0.78f, 14, 14, p);
        p.setColor(light ? 0x45B9CBE6 : 0x222A3958);
        c.drawRoundRect(w * 0.32f, h * 0.14f, w * 0.50f, h * 0.52f, 10, 10, p);
        c.drawRoundRect(w * 0.82f, h * 0.35f, w * 0.98f, h * 0.75f, 10, 10, p);

        // Fine secondary street grid.
        p.setStyle(Paint.Style.STROKE);
        p.setColor(light ? 0x99FFFFFF : 0x24A8C0FF);
        p.setStrokeWidth(Math.max(1.5f, w * 0.005f));
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i <= 5; i++) {
            float y = h * (i * 0.16f);
            c.drawLine(-10, y - 14, w + 10, y + 22, p);
        }
        for (int i = 1; i <= 6; i++) {
            float x = w * (i * 0.15f);
            c.drawLine(x - 18, -10, x + 28, h + 10, p);
        }

        // Major arterial roads.
        p.setColor(light ? 0xE6FFFFFF : 0x40C6D6FF);
        p.setStrokeWidth(Math.max(4f, w * 0.015f));
        Path road1 = new Path();
        road1.moveTo(-10, h * 0.72f);
        road1.cubicTo(w * 0.30f, h * 0.58f, w * 0.52f, h * 0.25f, w + 10, h * 0.18f);
        c.drawPath(road1, p);

        Path road2 = new Path();
        road2.moveTo(w * 0.22f, -10);
        road2.cubicTo(w * 0.38f, h * 0.35f, w * 0.65f, h * 0.55f, w * 0.92f, h + 10);
        c.drawPath(road2, p);

        // The decorative route is only shown when navigation is idle.
        if (!navigating) {
        float sx = w * 0.50f, sy = h * 0.68f, ex = w * 0.79f, ey = h * 0.44f;
        Path route = new Path();
        route.moveTo(sx, sy);
        route.cubicTo(w * 0.60f, h * 0.62f, w * 0.66f, h * 0.38f, ex, ey);

        p.setColor(light ? 0x33007AFF : 0x550A84FF);
        p.setStrokeWidth(Math.max(12f, w * 0.036f));
        c.drawPath(route, p);

        p.setColor(light ? 0xFF007AFF : 0xFF389BFF);
        p.setStrokeWidth(Math.max(4.5f, w * 0.014f));
        c.drawPath(route, p);

        // Destination halo & dot.
        p.setStyle(Paint.Style.FILL);
        float hr = Math.max(22f, w * 0.068f);
        p.setShader(new RadialGradient(ex, ey, hr,
                light ? 0x4D007AFF : 0x770A84FF, 0x000A84FF, Shader.TileMode.CLAMP));
        c.drawCircle(ex, ey, hr, p);
        p.setShader(null);

        p.setColor(0xFFFFFFFF);
        c.drawCircle(ex, ey, Math.max(9f, w * 0.025f), p);
        p.setColor(light ? 0xFF007AFF : 0xFF0A84FF);
        c.drawCircle(ex, ey, Math.max(5.5f, w * 0.015f), p);
        }

        // Subtle left-to-right readability scrim so title text always has high contrast.
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, w * 0.68f, 0,
                light ? 0xD8F8FAFF : 0xC80F1424,
                light ? 0x00F8FAFF : 0x000F1424,
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        return bm;
    }
}
