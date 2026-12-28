package app.carhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import java.time.ZonedDateTime;

/** Reference scenery with independently rotating wheel layers. */
final class CarClock extends View {
    static final int SCENE_MORNING = 0, SCENE_EVENING = 1, SCENE_NIGHT = 2;
    private static final int[] SCENES = {R.drawable.reference_scene_morning, R.drawable.reference_scene_evening, R.drawable.reference_scene_night};
    private static final int[] EXPOSURES = {0, 20, 40, 80};
    private static final int[][][] WHEEL_EXPOSURES = {
        {{R.drawable.wheel_motion_front_morning_0, R.drawable.wheel_motion_front_morning_20, R.drawable.wheel_motion_front_morning_40, R.drawable.wheel_motion_front_morning_80}, {R.drawable.wheel_motion_rear_morning_0, R.drawable.wheel_motion_rear_morning_20, R.drawable.wheel_motion_rear_morning_40, R.drawable.wheel_motion_rear_morning_80}},
        {{R.drawable.wheel_motion_front_evening_0, R.drawable.wheel_motion_front_evening_20, R.drawable.wheel_motion_front_evening_40, R.drawable.wheel_motion_front_evening_80}, {R.drawable.wheel_motion_rear_evening_0, R.drawable.wheel_motion_rear_evening_20, R.drawable.wheel_motion_rear_evening_40, R.drawable.wheel_motion_rear_evening_80}},
        {{R.drawable.wheel_motion_front_night_0, R.drawable.wheel_motion_front_night_20, R.drawable.wheel_motion_front_night_40, R.drawable.wheel_motion_front_night_80}, {R.drawable.wheel_motion_rear_night_0, R.drawable.wheel_motion_rear_night_20, R.drawable.wheel_motion_rear_night_40, R.drawable.wheel_motion_rear_night_80}}
    };
    private static final float[][][] CENTERS = {
        {{88f,167.5f},{286f,167.5f}},
        {{88f,167f},{286f,166.5f}},
        {{88.5f,167.5f},{286.5f,167.5f}}
    };
    private final Bitmap[] scenes = new Bitmap[3];
    private final Bitmap[][][] wheels = new Bitmap[3][2][4];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private AuroraBg aurora;
    private int scene, previous, override = -1;
    private float fade = 1, angle, road, speed, demo = -1;
    private double gps;
    private boolean enabled = true, paused, ticking;
    private long last;

    CarClock(Context c, Palette p, android.graphics.Typeface figures, android.graphics.Typeface words, CarArt ignored) {
        super(c);
        for (int i = 0; i < 3; i++) {
            scenes[i] = BitmapFactory.decodeResource(getResources(), SCENES[i]);
            for (int j = 0; j < 2; j++) for (int k = 0; k < 4; k++)
                wheels[i][j][k] = BitmapFactory.decodeResource(getResources(), WHEEL_EXPOSURES[i][j][k]);
        }
        scene = previous = sceneForTime(java.time.LocalTime.now().getHour(), java.time.LocalTime.now().getMinute());
    }

    static int sceneForTime(int hour, int minute) {
        int m = hour * 60 + minute;
        return m >= 360 && m < 960 ? 0 : m >= 960 && m < 1170 ? 1 : 2;
    }
    void setAurora(AuroraBg a) { aurora = a; if (a != null) a.setScene(previous, scene, fade); }
    void updateTimeScene(ZonedDateTime now) {
        if (override < 0 && now != null) transition(sceneForTime(now.getHour(), now.getMinute()));
    }
    void setSceneOverride(int s) { override = s; transition(s < 0 ? sceneForTime(java.time.LocalTime.now().getHour(), java.time.LocalTime.now().getMinute()) : Math.min(2, s)); }
    private void transition(int s) {
        if (scene == s) return;
        previous = scene; scene = s; fade = 0;
        if (aurora != null) aurora.setScene(previous, scene, fade);
        schedule(); invalidate();
    }
    void setDemoSpeed(float s) { demo = s; schedule(); }
    float demoSpeed() { return demo; }
    void setAnimationEnabled(boolean on) { enabled = on; schedule(); invalidate(); }
    void setPaused(boolean on) { paused = on; schedule(); }
    void speed(String text, String unit, boolean over, double kmh) { gps = Math.max(0, kmh); schedule(); }
    void driving(boolean on, boolean animate) { /* Clock remains visible during a drive. */ }

    private boolean moving() { return enabled && (demo >= 0 ? demo : gps) > 0.1; }
    private void schedule() {
        boolean need = isAttachedToWindow() && !paused && (fade < 1 || moving() || speed > .1f);
        if (need && !ticking) { ticking = true; last = SystemClock.elapsedRealtimeNanos(); postOnAnimation(tick); }
        else if (!need && ticking) { ticking = false; removeCallbacks(tick); if (!enabled) speed = 0; }
    }
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (paused || !isAttachedToWindow()) { ticking = false; return; }
            long now = SystemClock.elapsedRealtimeNanos();
            float dt = Math.min(.05f, Math.max(0, (now-last)/1e9f)); last = now;
            if (fade < 1) {
                fade = Math.min(1, fade + dt/2);
                if (aurora != null) aurora.setScene(previous, scene, fade);
            }
            float target = enabled ? (float)(demo >= 0 ? demo : gps) : 0;
            speed += (target-speed) * Math.min(1, dt*5);
            if (Math.abs(speed-target) < .1f) speed = target;
            if (enabled) {
                angle = (angle - speed/3.6f/1.95f*360f*dt) % 360;
                road = (road + speed/3.6f*dt*18) % 140;
            }
            invalidate();
            ticking = false; schedule();
        }
    };
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); schedule(); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); ticking = false; super.onDetachedFromWindow(); }

    private void drawScene(Canvas c, int n) {
        paint.setColor(0xffffffff); paint.setAlpha(255);
        box.set(0, 0, 784, 246);
        c.drawBitmap(scenes[n], null, box, paint);
        // Blend shutter exposures as speed changes. The tire and body stay aligned.
        float kph = Math.min(80f, Math.max(0f, speed));
        int lo = 0;
        while (lo < 2 && kph > EXPOSURES[lo + 1]) lo++;
        int hi = lo + 1;
        float mix = (kph - EXPOSURES[lo]) / (EXPOSURES[hi] - EXPOSURES[lo]);
        for (int i=0; i<2; i++) {
            c.save();
            c.translate(CENTERS[n][i][0], CENTERS[n][i][1]);
            c.rotate(angle);
            box.set(-24.5f,-24.5f,24.5f,24.5f);
            c.drawBitmap(wheels[n][i][lo], null, box, paint);
            if (mix > 0) {
                paint.setAlpha(Math.round(255 * Math.min(1, mix)));
                c.drawBitmap(wheels[n][i][hi], null, box, paint);
                paint.setAlpha(255);
            }
            c.restore();
        }
        // The road markings move to the right as the left-facing vehicle advances.
        c.save(); c.clipRect(0, 200, 362, 216);
        paint.setColor(0xffe5f0ff);
        for (int i=-1; i<4; i++) {
            float x = 37 + i*140 + road;
            box.set(x,205,x+63,211);
            c.drawRoundRect(box,3,3,paint);
        }
        c.restore();
    }
    @Override protected void onDraw(Canvas c) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        c.save(); c.scale(getWidth()/784f, getHeight()/246f);
        if (fade < 1) {
            drawScene(c, previous);
            int layer = c.saveLayerAlpha(0,0,784,246,Math.round(255*fade));
            drawScene(c, scene); c.restoreToCount(layer);
        } else drawScene(c, scene);
        c.restore();
    }
}
