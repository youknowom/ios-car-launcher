package app.carhome.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.util.Locale;

/** Lightweight vector turn-by-turn arrow parsed from Maps navigation text. */
final class TurnArrowView extends View {
    static final int NONE = 0, STRAIGHT = 1, LEFT = 2, RIGHT = 3,
            SLIGHT_LEFT = 4, SLIGHT_RIGHT = 5, UTURN = 6, ROUNDABOUT = 7, ARRIVE = 8;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int direction = NONE;

    TurnArrowView(Context c) {
        super(c);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Color.WHITE);
    }

    static int parseDirection(String instruction) {
        if (instruction == null || instruction.isEmpty()) return NONE;
        String s = instruction.toLowerCase(Locale.ROOT);
        if (s.contains("u-turn") || s.contains("u turn") || s.contains("turn around")) return UTURN;
        if (s.contains("roundabout")) return ROUNDABOUT;
        if (s.contains("arriv")) return ARRIVE;
        if (s.contains("slight left") || s.contains("keep left") || s.contains("bear left")) return SLIGHT_LEFT;
        if (s.contains("slight right") || s.contains("keep right") || s.contains("bear right")) return SLIGHT_RIGHT;
        if (s.contains("left") || s.contains("डावीकडे") || s.contains("बाएं")) return LEFT;
        if (s.contains("right") || s.contains("उजवीकडे") || s.contains("दाएं")) return RIGHT;
        if (s.contains("straight") || s.contains("continue") || s.contains("head ")) return STRAIGHT;
        return STRAIGHT;
    }

    void setInstruction(String instruction) {
        int next = parseDirection(instruction);
        if (next == direction) return;
        direction = next;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || direction == NONE) return;
        float s = Math.min(w, h);
        paint.setStrokeWidth(Math.max(3f, s * 0.11f));
        float cx = w * 0.5f, cy = h * 0.5f;
        path.reset();

        if (direction == LEFT || direction == RIGHT) {
            float dir = direction == LEFT ? -1f : 1f;
            float ax = cx - dir * s * 0.08f, bx = cx + dir * s * 0.28f, ay = cy - s * 0.12f;
            path.moveTo(ax, cy + s * 0.32f);
            path.lineTo(ax, ay);
            path.lineTo(bx, ay);
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(bx - dir * s * 0.18f, ay - s * 0.18f);
            path.lineTo(bx, ay);
            path.lineTo(bx - dir * s * 0.18f, ay + s * 0.18f);
            c.drawPath(path, paint);
        } else if (direction == SLIGHT_LEFT || direction == SLIGHT_RIGHT) {
            float dir = direction == SLIGHT_LEFT ? -1f : 1f;
            path.moveTo(cx - dir * s * 0.12f, cy + s * 0.32f);
            path.lineTo(cx - dir * s * 0.12f, cy + s * 0.06f);
            float tx = cx + dir * s * 0.22f, ty = cy - s * 0.28f;
            path.lineTo(tx, ty);
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(tx - dir * s * 0.20f, ty + s * 0.03f);
            path.lineTo(tx, ty);
            path.lineTo(tx - dir * s * 0.02f, ty + s * 0.20f);
            c.drawPath(path, paint);
        } else if (direction == UTURN) {
            path.moveTo(cx + s * 0.18f, cy + s * 0.30f);
            path.lineTo(cx + s * 0.18f, cy - s * 0.10f);
            path.cubicTo(cx + s * 0.18f, cy - s * 0.34f, cx - s * 0.18f, cy - s * 0.34f, cx - s * 0.18f, cy - s * 0.10f);
            path.lineTo(cx - s * 0.18f, cy + s * 0.24f);
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(cx - s * 0.32f, cy + s * 0.08f);
            path.lineTo(cx - s * 0.18f, cy + s * 0.26f);
            path.lineTo(cx - s * 0.04f, cy + s * 0.08f);
            c.drawPath(path, paint);
        } else if (direction == ROUNDABOUT) {
            c.drawCircle(cx, cy + s * 0.04f, s * 0.18f, paint);
            path.moveTo(cx, cy + s * 0.34f);
            path.lineTo(cx, cy + s * 0.22f);
            path.moveTo(cx + s * 0.13f, cy - s * 0.09f);
            path.lineTo(cx + s * 0.28f, cy - s * 0.24f);
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(cx + s * 0.12f, cy - s * 0.24f);
            path.lineTo(cx + s * 0.28f, cy - s * 0.24f);
            path.lineTo(cx + s * 0.28f, cy - s * 0.08f);
            c.drawPath(path, paint);
        } else if (direction == ARRIVE) {
            c.drawCircle(cx, cy - s * 0.08f, s * 0.18f, paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy - s * 0.08f, s * 0.06f, paint);
            paint.setStyle(Paint.Style.STROKE);
        } else {
            // STRAIGHT
            path.moveTo(cx, cy + s * 0.32f);
            path.lineTo(cx, cy - s * 0.28f);
            c.drawPath(path, paint);
            path.reset();
            path.moveTo(cx - s * 0.20f, cy - s * 0.08f);
            path.lineTo(cx, cy - s * 0.28f);
            path.lineTo(cx + s * 0.20f, cy - s * 0.08f);
            c.drawPath(path, paint);
        }
    }
}
