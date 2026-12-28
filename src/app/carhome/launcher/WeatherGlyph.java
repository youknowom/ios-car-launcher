package app.carhome.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Small, resolution-independent weather illustrations. No bitmap or blur layers. */
final class WeatherGlyph extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cloud = new Path();
    private final Shader sun = new RadialGradient(37, 30, 23, 0xFFFFE994, 0xFFFFA52C, Shader.TileMode.CLAMP);
    private final Shader cloudFill = new LinearGradient(0, 33, 0, 74, 0xFFFFFFFF, 0xFFC5D7EB, Shader.TileMode.CLAMP);
    private String condition = "offline";

    WeatherGlyph(Context context) {
        super(context);
        cloud.moveTo(24, 72);
        cloud.cubicTo(7, 72, 6, 50, 24, 47);
        cloud.cubicTo(25, 34, 36, 28, 47, 34);
        cloud.cubicTo(58, 22, 76, 31, 79, 44);
        cloud.cubicTo(96, 43, 100, 70, 83, 72);
        cloud.close();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setCondition(String value) {
        if (value != null && !value.equals(condition)) {
            condition = value;
            invalidate();
        }
    }

    private void sun(Canvas c, float x, float y, float scale) {
        c.save();
        c.translate(x, y);
        c.scale(scale, scale);
        paint.setShader(null);
        paint.setColor(0xFFFFD45E);
        paint.setStrokeWidth(3.5f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            c.drawLine(37, 2, 37, 8, paint);
            c.rotate(45, 37, 30);
        }
        paint.setShader(sun);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(37, 30, 19, paint);
        paint.setShader(null);
        c.restore();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float scale = Math.min(getWidth() / 100f, getHeight() / 86f);
        c.save();
        c.translate((getWidth() - 100 * scale) / 2, (getHeight() - 86 * scale) / 2);
        c.scale(scale, scale);
        if (condition.equals("sun")) {
            sun(c, 13, 10, 1.3f);
        } else if (condition.equals("moon")) {
            paint.setColor(0xFFFFE6A0);
            c.drawCircle(49, 40, 25, paint);
            paint.setColor(0xFF3A8CC5);
            c.drawCircle(59, 29, 23, paint);
        } else if (condition.equals("offline")) {
            paint.setColor(0x66FFFFFF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            c.drawPath(cloud, paint);
            paint.setStyle(Paint.Style.FILL);
        } else {
            if (condition.equals("cloud")) sun(c, 0, 0, 1);
            paint.setColor(0xFFFFFFFF);
            paint.setShader(cloudFill);
            c.drawPath(cloud, paint);
            paint.setShader(null);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(3);
            if (condition.equals("rain") || condition.equals("storm")) {
                paint.setColor(0xFF9EDBFF);
                for (int x = 32; x <= 70; x += 18) c.drawLine(x, 77, x - 4, 84, paint);
            } else if (condition.equals("snow")) {
                paint.setColor(0xFFFFFFFF);
                for (int x = 30; x <= 72; x += 20) c.drawCircle(x, 80, 2.5f, paint);
            } else if (condition.equals("fog")) {
                paint.setColor(0xBBFFFFFF);
                c.drawLine(23, 78, 78, 78, paint);
            }
        }
        c.restore();
    }
}
