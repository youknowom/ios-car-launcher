package app.carhome.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import java.util.function.IntConsumer;

/** Lightweight horizontal 2-page pager supporting swipe gestures and indicator taps at 60fps. */
final class Pager extends ViewGroup {
    private final int touchSlop;
    private final IntConsumer onPage;
    private VelocityTracker velocity;
    private float downX, downY, lastX;
    private boolean dragging;
    private int page;
    private ValueAnimator snap;

    Pager(Context c, IntConsumer onPage) {
        super(c);
        this.touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        this.onPage = onPage;
    }

    int page() { return page; }

    void goTo(int target, boolean animate) {
        int max = Math.max(0, getChildCount() - 1);
        target = Math.max(0, Math.min(max, target));
        boolean changed = target != page;
        page = target;
        int endX = target * getWidth();
        if (snap != null) snap.cancel();
        if (!animate || !ValueAnimator.areAnimatorsEnabled() || getWidth() == 0) {
            scrollTo(endX, 0);
        } else {
            snap = ValueAnimator.ofInt(getScrollX(), endX);
            snap.setDuration(280);
            snap.setInterpolator(new PathInterpolator(.22f, .61f, .36f, 1f));
            snap.addUpdateListener(a -> scrollTo((int) a.getAnimatedValue(), 0));
            snap.start();
        }
        if (changed && onPage != null) onPage.accept(page);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
        int cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
        int ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(cw, ch);
        setMeasuredDimension(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, h);
        }
        if (changed) scrollTo(page * w, 0);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = lastX = e.getX();
            downY = e.getY();
            dragging = false;
            if (snap != null) snap.cancel();
        } else if (action == MotionEvent.ACTION_MOVE) {
            float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
            if (dx > touchSlop && dx > dy) {
                dragging = true;
                return true;
            }
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) {
            float x = e.getX();
            int dx = Math.round(lastX - x);
            lastX = x;
            int maxX = Math.max(0, (getChildCount() - 1) * getWidth());
            int next = Math.max(0, Math.min(maxX, getScrollX() + dx));
            scrollTo(next, 0);
            dragging = true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (action == MotionEvent.ACTION_UP && !dragging) performClick();
            velocity.computeCurrentVelocity(1000);
            float vx = velocity.getXVelocity();
            int w = Math.max(1, getWidth());
            int target = page;
            if (Math.abs(vx) > 450) {
                target = vx < 0 ? page + 1 : page - 1;
            } else {
                target = Math.round(getScrollX() / (float) w);
            }
            goTo(target, true);
            dragging = false;
            velocity.recycle();
            velocity = null;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
