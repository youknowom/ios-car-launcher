package app.carhome.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.time.ZonedDateTime;

/**
 * Full-bleed CarPlay car widget powered by Nano-generated photorealistic i20 Active scenes
 * (scene_nano_morning / evening / night .webp, 1024x332 exact widget ratio) and a high-res
 * photorealistic Nano alloy wheel disc (wheel_nano_disc.png, 192x192 RGBA).
 *
 * - Time-of-day scenes: Morning (06:00-16:00), Evening (16:00-19:30), Night (19:30-06:00),
 *   cross-fading smoothly over 2s and syncing the whole-screen AuroraBg ambient glow.
 * - Real GPS speed physics: rev/s = (km/h / 3.6) / 1.95 m wheel circumference.
 *   Car faces LEFT so wheels rotate counter-clockwise while road dashes & subtle parallax
 *   drift linearly right. Smooth accel/decel; completely stopped at 0 km/h; spoke motion blur
 *   at highway speed; scene-matched wheel lighting dim at night.
 */
final class CarClock extends View {
    static final int SCENE_MORNING = 0, SCENE_EVENING = 1, SCENE_NIGHT = 2;

    private static final float SRC_W = 1024f, SRC_H = 332f;
    // Pixel-perfect outer tyre alignment on 1024x332 Nano scenes (verified via sweep preview).
    private static final float FRONT_X = 128.2f, FRONT_Y = 225.5f;
    private static final float REAR_X = 436.1f, REAR_Y = 226.0f;
    private static final float WHEEL_R = 39.0f;
    private static final float WHEEL_CIRCUMFERENCE_M = 1.95f;
    private static final float DASH_Y = 286f;
    private static final float FADE_SEC = 2.0f;

    private final Palette p;
    private final Typeface figures, words;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint wheelPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint parallaxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wheelClip = new Path();
    private final RectF dst = new RectF();
    private final Matrix wheelMtx = new Matrix();

    private Bitmap[] scenes;
    private Bitmap wheelDisc;
    private AuroraBg aurora;

    private int cachedW, cachedH;
    private Shader dashShader, parallaxShader;
    private int lastTintColor = 0;

    private String speed = "--", unit = "km/h";
    private double gpsKmh = 0;
    private float demoKmh = -1f; // >= 0 overrides GPS speed for emulator proof demo.
    private int sceneOverride = -1; // -1 = auto by local clock; 0/1/2 = forced preview.
    private boolean over, driving, animEnabled = true, pausedExternally;

    private int activeScene = SCENE_MORNING, prevScene = SCENE_MORNING;
    private float sceneFade = 1f;
    private float animKmh = 0f; // smoothed speed driving wheels, dashes, parallax & bob.
    private float shown, wheelDeg, roadOffset, parallaxOffset, bobPhase;
    private long lastNs;
    private boolean ticking;

    CarClock(Context c, Palette p, Typeface figures, Typeface words, CarArt ignored) {
        super(c);
        this.p = p;
        this.figures = figures;
        this.words = words;
        loadBitmaps(c);
        int initial = sceneForNow();
        activeScene = prevScene = initial;
        sceneFade = 1f;
    }

    void setAurora(AuroraBg aurora) {
        this.aurora = aurora;
        if (aurora != null) aurora.setScene(prevScene, activeScene, sceneFade);
    }

    private void loadBitmaps(Context c) {
        BitmapFactory.Options opaque = new BitmapFactory.Options();
        opaque.inPreferredConfig = Bitmap.Config.RGB_565;
        scenes = new Bitmap[] {
            BitmapFactory.decodeResource(c.getResources(), R.drawable.scene_nano_morning, opaque),
            BitmapFactory.decodeResource(c.getResources(), R.drawable.scene_nano_evening, opaque),
            BitmapFactory.decodeResource(c.getResources(), R.drawable.scene_nano_night, opaque),
        };
        wheelDisc = BitmapFactory.decodeResource(c.getResources(), R.drawable.wheel_nano_disc);
    }

    static int sceneForTime(int hour, int minute) {
        int mins = hour * 60 + minute;
        if (mins >= 6 * 60 && mins < 16 * 60) return SCENE_MORNING;          // 06:00 - 16:00
        if (mins >= 16 * 60 && mins < 19 * 60 + 30) return SCENE_EVENING;    // 16:00 - 19:30
        return SCENE_NIGHT;                                                  // 19:30 - 06:00
    }

    private static int sceneForNow() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        return sceneForTime(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE));
    }

    void updateTimeScene(ZonedDateTime nowDt) {
        if (sceneOverride >= 0 || nowDt == null) return;
        transitionToScene(sceneForTime(nowDt.getHour(), nowDt.getMinute()));
    }

    void setSceneOverride(int scene) {
        if (scene == sceneOverride) return;
        sceneOverride = scene;
        int target = scene >= 0 ? Math.max(0, Math.min(2, scene)) : sceneForNow();
        transitionToScene(target);
    }

    void setDemoSpeed(float kmh) {
        demoKmh = kmh;
        updateTicker();
        invalidate();
    }

    float demoSpeed() { return demoKmh; }
    int sceneOverride() { return sceneOverride; }

    private void transitionToScene(int target) {
        if (target == activeScene) return;
        prevScene = activeScene;
        activeScene = target;
        sceneFade = ValueAnimator.areAnimatorsEnabled() ? 0f : 1f;
        if (aurora != null) aurora.setScene(prevScene, activeScene, sceneFade);
        updateTicker();
        invalidate();
    }

    void speed(String speed, String unit, boolean over) {
        speed(speed, unit, over, 0);
    }

    void speed(String speed, String unit, boolean over, double kmh) {
        this.gpsKmh = kmh > 0.5 ? Math.min(180, kmh) : 0;
        if (!speed.equals(this.speed) || !unit.equals(this.unit) || over != this.over) {
            this.speed = speed;
            this.unit = unit;
            this.over = over;
            invalidate();
        }
        updateTicker();
    }

    void setAnimationEnabled(boolean on) {
        if (animEnabled == on) return;
        animEnabled = on;
        if (!on) {
            animKmh = 0f;
            bobPhase = 0f;
        }
        updateTicker();
        invalidate();
    }

    void setPaused(boolean paused) {
        if (pausedExternally == paused) return;
        pausedExternally = paused;
        updateTicker();
    }

    void driving(boolean on, boolean animate) {
        driving = on;
        float target = on ? 1f : 0f;
        if (Math.abs(shown - target) > 0.001f) {
            if (!animate || !animEnabled || !ValueAnimator.areAnimatorsEnabled()) {
                shown = target;
            }
            invalidate();
        }
        updateTicker();
    }

    private float targetKmh() {
        if (!animEnabled) return 0f;
        if (demoKmh >= 0f) return demoKmh;
        return (float) gpsKmh;
    }

    private boolean needsTick() {
        if (pausedExternally || !isAttachedToWindow() || getVisibility() != VISIBLE) return false;
        if (!ValueAnimator.areAnimatorsEnabled()) return false;
        if (sceneFade < 1f) return true;
        if (!animEnabled) return false;
        return targetKmh() > 0f || animKmh > 0.05f || Math.abs(shown - (driving ? 1f : 0f)) > 0.005f;
    }

    private void updateTicker() {
        if (needsTick()) {
            if (!ticking) {
                ticking = true;
                lastNs = SystemClock.elapsedRealtimeNanos();
                postOnAnimation(tick);
            }
        } else {
            ticking = false;
            removeCallbacks(tick);
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (pausedExternally || !isAttachedToWindow() || getVisibility() != VISIBLE) {
                ticking = false;
                return;
            }
            long now = SystemClock.elapsedRealtimeNanos();
            float dt = Math.min(0.05f, Math.max(0f, (now - lastNs) / 1e9f));
            lastNs = now;

            // Smooth 2s time-of-day cross-fade synced with AuroraBg.
            if (sceneFade < 1f) {
                sceneFade = Math.min(1f, sceneFade + dt / FADE_SEC);
                if (aurora != null) aurora.setScene(prevScene, activeScene, sceneFade);
            }

            // Smooth acceleration / deceleration toward real GPS (or demo) speed.
            float target = targetKmh();
            float rate = target > animKmh ? 3.2f : 2.6f;
            animKmh += (target - animKmh) * Math.min(1f, dt * rate);
            if (target == 0f && animKmh < 0.25f) animKmh = 0f;

            if (animEnabled && animKmh > 0f) {
                float mps = animKmh / 3.6f;
                // Exact physics: rev/s = speed (m/s) / wheel circumference (1.95 m).
                float revPerSec = mps / WHEEL_CIRCUMFERENCE_M;
                float degPerSec = revPerSec * 360f;
                // Car faces LEFT, so wheels rotate COUNTER-CLOCKWISE while road drifts RIGHT.
                wheelDeg = (wheelDeg - degPerSec * dt) % 360f;
                if (wheelDeg < 0f) wheelDeg += 360f;

                // Road dashes & subtle background parallax scale linearly with actual speed.
                roadOffset = (roadOffset + mps * 52f * dt) % 150f;
                parallaxOffset = (parallaxOffset + mps * 14f * dt) % 240f;
                bobPhase = (bobPhase + dt * (2.5f + mps * 0.35f)) % ((float) (Math.PI * 2));
            }

            float driveTarget = driving ? 1f : 0f;
            if (Math.abs(shown - driveTarget) > 0.005f) {
                shown += (driveTarget - shown) * Math.min(1f, dt * 8f);
            } else {
                shown = driveTarget;
            }

            invalidate();
            if (needsTick()) {
                postOnAnimation(this);
            } else {
                ticking = false;
            }
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateTicker();
    }

    @Override protected void onDetachedFromWindow() {
        ticking = false;
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updateTicker();
    }

    private void ensureShaders(int w, int h, float scale, float oy) {
        if (w == cachedW && h == cachedH && dashShader != null) return;
        cachedW = w;
        cachedH = h;
        float dashMidY = oy + DASH_Y * scale;
        dashShader = new LinearGradient(0, dashMidY, w * 0.62f, dashMidY,
                0xE6FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        parallaxShader = new LinearGradient(0, h * 0.4f, w * 0.56f, h * 0.4f,
                0x36FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        dashPaint.setShader(dashShader);
        parallaxPaint.setShader(parallaxShader);
    }

    private static int sceneWheelTint(int scene) {
        if (scene == SCENE_EVENING) return 0xFFEECBA8; // subtle warm sunset reflection
        if (scene == SCENE_NIGHT) return 0xFF7C88A8;   // dimmed cool night lighting
        return 0xFFFFFFFF;                             // bright morning daylight
    }

    private static int blendColor(int c1, int c2, float f) {
        float inv = 1f - f;
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * f);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * f);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * f);
        return Color.rgb(r, g, b);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || scenes == null) return;

        // Crop-fill full widget edge to edge (zero border, zero inner box, zero stretch).
        // Slight overscale (1.02) lets the car body gently bob on its suspension without exposing edges.
        float scale = Math.max(w / SRC_W, h / SRC_H) * 1.02f;
        float drawW = SRC_W * scale, drawH = SRC_H * scale;
        float speedFactor = Math.min(1f, animKmh / 60f);
        float carBob = (animEnabled && !pausedExternally && animKmh > 0f)
                ? (float) Math.sin(bobPhase) * (0.9f + 1.6f * speedFactor) : 0f;
        float ox = (w - drawW) * 0.5f;
        float oyBase = (h - drawH) * 0.5f;
        float oy = oyBase + carBob;
        dst.set(ox, oy, ox + drawW, oy + drawH);

        // Base indigo fill behind scene.
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setColor(0xFF181B35);
        c.drawRect(0, 0, w, h, paint);

        if (sceneFade < 1f && prevScene >= 0 && scenes[prevScene] != null) {
            paint.setAlpha(255);
            c.drawBitmap(scenes[prevScene], null, dst, paint);
            paint.setAlpha(Math.round(255 * sceneFade));
            if (scenes[activeScene] != null) c.drawBitmap(scenes[activeScene], null, dst, paint);
            paint.setAlpha(255);
        } else if (scenes[activeScene] != null) {
            paint.setAlpha(255);
            c.drawBitmap(scenes[activeScene], null, dst, paint);
        }

        ensureShaders(w, h, scale, oyBase);

        // Layered background parallax streaks (sky/horizon + mid-hills) tied linearly to speed.
        if (animEnabled && animKmh > 1f) {
            float pAlpha = Math.min(0.55f, 0.12f + animKmh / 120f);
            float pStride = 240f * scale;
            float pShift = parallaxOffset * scale;
            float[] ys = { 0.16f, 0.28f, 0.40f, 0.54f };
            float[] ws = { 42f, 58f, 36f, 68f };
            float[] mults = { 0.35f, 0.55f, 0.80f, 1.15f };
            for (int row = 0; row < ys.length; row++) {
                parallaxPaint.setAlpha(Math.round(255 * pAlpha * (0.45f + row * 0.15f)));
                float py = h * ys[row];
                float pw = ws[row] * scale;
                float rowOff = (pShift * mults[row]) % pStride;
                for (float x = ox - pStride + rowOff; x < w * 0.58f; x += pStride) {
                    c.drawRoundRect(x, py, x + pw, py + (1.6f + row * 0.35f) * scale, scale, scale, parallaxPaint);
                }
            }
        }

        // Road dashes: always visible on asphalt when animation is On, frozen when speed = 0.
        if (animEnabled) {
            float dashMidY = oyBase + DASH_Y * scale;
            float dashW = 54f * scale, stride = 150f * scale, halfH = 3.2f * scale;
            float shift = roadOffset * scale;
            dashPaint.setAlpha(235);
            for (float x = ox - stride + shift; x < w * 0.64f; x += stride) {
                c.drawRoundRect(x, dashMidY - halfH, x + dashW, dashMidY + halfH, halfH, halfH, dashPaint);
            }
            // Extra fine asphalt speed streaks below the main dashes when moving fast.
            if (animKmh > 12f) {
                float streakAlpha = Math.min(0.45f, (animKmh - 12f) / 90f);
                dashPaint.setAlpha(Math.round(255 * streakAlpha));
                float sy = dashMidY + 13f * scale;
                float sStride = 110f * scale;
                float sShift = (roadOffset * 1.45f) * scale % sStride;
                for (float x = ox - sStride + sShift; x < w * 0.60f; x += sStride) {
                    c.drawRoundRect(x, sy - 1.0f * scale, x + 36f * scale, sy + 1.0f * scale, scale, scale, dashPaint);
                }
            }
        }

        // Compute scene-matched wheel lighting tint (smoothly cross-faded).
        int tint = sceneFade < 1f
                ? blendColor(sceneWheelTint(prevScene), sceneWheelTint(activeScene), sceneFade)
                : sceneWheelTint(activeScene);
        if (tint != lastTintColor) {
            lastTintColor = tint;
            wheelPaint.setColorFilter(tint == 0xFFFFFFFF ? null
                    : new PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY));
        }

        // Draw photorealistic rotating Nano alloy wheel discs firmly planted on the road line.
        drawWheel(c, ox + FRONT_X * scale, oyBase + FRONT_Y * scale, scale);
        drawWheel(c, ox + REAR_X * scale, oyBase + REAR_Y * scale, scale);

        // Live speed cross-fade overlay on the left side when driving (real GPS only).
        if (shown > 0f && demoKmh < 0f) {
            int alpha = Math.round(255 * Math.max(0f, Math.min(1f, shown)));
            paint.setColor(0xC00B0E1D);
            paint.setAlpha(alpha);
            c.drawRect(0, 0, w * 0.52f, h, paint);

            float cx = w * 0.25f;
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(over ? p.over : 0xFFFFFFFF);
            paint.setAlpha(alpha);
            paint.setTypeface(figures);
            paint.setFontFeatureSettings("tnum");
            paint.setLetterSpacing(-0.04f);
            paint.setTextSize(h * 0.46f);
            c.drawText(speed, cx, h * 0.56f, paint);
            paint.setTypeface(words);
            paint.setLetterSpacing(0f);
            paint.setTextSize(Math.max(14f, h * 0.11f));
            paint.setColor(over ? p.over : 0xCCDFE4F5);
            paint.setAlpha(alpha);
            c.drawText(unit, cx, h * 0.75f, paint);
            paint.setAlpha(255);
        }
    }

    private void drawWheel(Canvas c, float cx, float cy, float sceneScale) {
        if (wheelDisc == null) return;
        float r = WHEEL_R * sceneScale;
        float s = (r * 2f) / wheelDisc.getWidth();

        c.save();
        wheelClip.reset();
        wheelClip.addCircle(cx, cy, r - 0.3f, Path.Direction.CW);
        c.clipPath(wheelClip);

        // Subtle spoke motion blur at city-to-highway speed (cheap trailing ghost passes).
        if (animEnabled && animKmh > 30f) {
            float blurStrength = Math.min(1f, (animKmh - 30f) / 60f);
            float spread = 4f + blurStrength * 10f;
            int[] alphas = { Math.round(90 * blurStrength), Math.round(55 * blurStrength) };
            for (int i = 0; i < 2; i++) {
                float a = wheelDeg + spread * (i + 1);
                wheelMtx.reset();
                wheelMtx.postTranslate(-wheelDisc.getWidth() * 0.5f, -wheelDisc.getHeight() * 0.5f);
                wheelMtx.postScale(s, s);
                wheelMtx.postRotate(a);
                wheelMtx.postTranslate(cx, cy);
                wheelPaint.setAlpha(alphas[i]);
                c.drawBitmap(wheelDisc, wheelMtx, wheelPaint);
            }
        }

        wheelPaint.setAlpha(255);
        wheelMtx.reset();
        wheelMtx.postTranslate(-wheelDisc.getWidth() * 0.5f, -wheelDisc.getHeight() * 0.5f);
        wheelMtx.postScale(s, s);
        wheelMtx.postRotate(wheelDeg);
        wheelMtx.postTranslate(cx, cy);
        c.drawBitmap(wheelDisc, wheelMtx, wheelPaint);
        c.restore();
    }
}
