package app.carhome.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Bottom-centre assistant overlay. Only transforms and opacity change during animation. */
final class SarthiPill extends FrameLayout {
    private final float scale;
    private final FrameLayout capsule;
    private final View orb;
    private final TextView transcript, check;
    private final View[] bars = new View[23];
    private ValueAnimator wave;
    private float level;
    private String state = "hidden";
    private boolean animate;

    SarthiPill(Context c, float scale) {
        super(c);
        this.scale = scale;
        animate = ValueAnimator.areAnimatorsEnabled();
        setClipChildren(false);
        capsule = new FrameLayout(c);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF282932, 0xFF1C2025});
        bg.setCornerRadius(px(54)); bg.setStroke(Math.max(1, px(1)), 0x335C6377);
        capsule.setBackground(bg); setElevation(px(6));
        add(capsule, 0, 2, 670, 104);
        orb = new View(c) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            Shader base, glow, highlight;
            @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
                base = new LinearGradient(w*.15f, h*.85f, w*.85f, h*.15f,
                        new int[] {0xFF248DEB, 0xFF31C9F5, 0xFF8C5DE9, 0xFFE653C9}, null, Shader.TileMode.CLAMP);
                glow = new RadialGradient(w*.5f, h*.5f, w*.5f,
                        new int[] {0x005B9DFF, 0x006A8CFF, 0x665E8BFF, 0x005E8BFF},
                        new float[] {0f, .72f, .84f, 1f}, Shader.TileMode.CLAMP);
                highlight = new RadialGradient(w*.46f, h*.46f, w*.36f,
                        new int[] {0xFFFFFFFF, 0xFFE3FFFF, 0x001EEAFF},
                        new float[] {0f, .20f, 1f}, Shader.TileMode.CLAMP);
            }
            @Override protected void onDraw(Canvas cv) {
                float x = getWidth()/2f, y = getHeight()/2f, r = getWidth()*.43f;
                paint.setShader(glow); cv.drawCircle(x, y, getWidth()*.5f, paint);
                paint.setShader(base); cv.drawCircle(x, y, r, paint);
                paint.setShader(highlight); cv.drawCircle(x, y, r, paint);
            }
        };
        add(orb, 16, 13, 80, 80);
        for (int i = 0; i < bars.length; i++) {
            View v = new View(c);
            GradientDrawable g = new GradientDrawable(); g.setColor(0xFFB7B8C2); g.setCornerRadius(px(3));
            v.setBackground(g); bars[i] = v;
            add(v, 105 + i * 7, 30, 3, 48);
        }
        transcript = new TextView(c);
        transcript.setTextColor(0xFFFFFFFF); transcript.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(25));
        transcript.setGravity(Gravity.CENTER_VERTICAL); transcript.setSingleLine(true);
        transcript.setEllipsize(TextUtils.TruncateAt.END);
        add(transcript, 297, 14, 283, 80);
        check = new TextView(c);
        GradientDrawable green = new GradientDrawable(); green.setShape(GradientDrawable.OVAL); green.setColor(0xFF24E958);
        check.setBackground(green); check.setText("✓"); check.setTextColor(0xFF073E1A);
        check.setGravity(Gravity.CENTER); check.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(37));
        add(check, 595, 22, 62, 62);
        setVisibility(GONE);
        wave = ValueAnimator.ofFloat(0, 6.283185f);
        wave.setDuration(1100); wave.setRepeatCount(ValueAnimator.INFINITE);
        wave.setInterpolator(new android.view.animation.LinearInterpolator());
        wave.addUpdateListener(a -> {
            float phase = (float) a.getAnimatedValue();
            float strength = state.equals("listening") ? Math.max(.18f, Math.min(1f, (level + 3f)/14f)) : .64f;
            for (int i = 0; i < bars.length; i++) {
                float envelope = (float)Math.sin(Math.PI * (i+1)/(bars.length+1));
                float pulse = .15f + .85f * Math.abs((float)Math.sin(phase*3 + i*.82f) * (float)Math.cos(phase+i*.19f));
                bars[i].setScaleY(.08f + envelope * pulse * strength);
            }
            orb.setRotation(phase * 57.3f);
        });
    }
    private int px(float n) { return Math.max(1, Math.round(n * scale)); }
    private void add(View v, int x, int y, int w, int h) {
        LayoutParams lp = new LayoutParams(px(w), px(h)); lp.leftMargin = Math.round(x*scale); lp.topMargin = Math.round(y*scale); addView(v, lp);
    }
    void level(float v) { level = v; }
    void show(String next, String text) {
        if (next.equals("hidden")) {
            state = next; wave.cancel();
            animate().cancel();
            if (!animate) { setVisibility(GONE); return; }
            transcript.animate().alpha(0).setDuration(100); check.animate().alpha(0).setDuration(100);
            for (View b : bars) b.animate().alpha(0).setDuration(100);
            capsule.animate().scaleX(.12f).setDuration(320).start();
            orb.animate().translationX(px(279)).setDuration(320).start();
            animate().alpha(0).setDuration(360).withEndAction(() -> { if (state.equals("hidden")) setVisibility(GONE); }).start();
            return;
        }
        boolean opening = getVisibility() != VISIBLE || state.equals("hidden");
        state = next;
        setVisibility(VISIBLE); animate().cancel(); setAlpha(1);
        transcript.setText(text);
        boolean done = next.equals("done");
        if (opening) {
            capsule.animate().cancel(); orb.animate().cancel();
            capsule.setPivotX(getWidth() > 0 ? getWidth()/2f : px(335)); capsule.setScaleX(animate ? .12f : 1f);
            orb.setTranslationX(animate ? px(279) : 0);
            if (animate) {
                capsule.animate().scaleX(1).setDuration(420).setInterpolator(new OvershootInterpolator(.65f)).start();
                orb.animate().translationX(0).setDuration(420).setInterpolator(new OvershootInterpolator(.65f)).start();
            } else { capsule.setScaleX(1); orb.setTranslationX(0); }
        }
        transcript.setAlpha(1); check.setAlpha(done ? 1 : 0);
        for (View b : bars) b.setAlpha(1);
        if (animate && !wave.isStarted()) wave.start();
        if (!animate) for (View b : bars) b.setScaleY(.35f);
    }
    @Override protected void onDetachedFromWindow() { wave.cancel(); super.onDetachedFromWindow(); }
}
