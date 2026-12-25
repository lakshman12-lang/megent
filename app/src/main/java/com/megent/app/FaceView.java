package com.megent.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

/** Megent's animated face: glowing blue square eyes with emotions. */
public class FaceView extends View {
    public static final int IDLE = 0, THINKING = 1, SPEAKING = 2;
    private static final int BLUE = 0xFF2FB4FF;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int state = IDLE;
    private String mood = "neutral";

    public FaceView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // needed for the glow
    }

    public void setState(int s) { state = s; invalidate(); }

    public void setMood(String m) { mood = m; invalidate(); }

    private void fill() {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(BLUE);
    }

    private void stroke(float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(BLUE);
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float u = Math.min(getWidth(), getHeight()) * 0.12f;
        float cx = getWidth() / 2f, cy = getHeight() * 0.45f;
        float look = state == THINKING ? (float) Math.sin(now / 300.0) * u * 0.4f : 0;
        float open = now % 4000 < 160 ? 0.1f : 1f;
        boolean listen = mood.equals("listen"), surprised = mood.equals("surprised");
        float half = u * (listen || surprised ? 1.15f : 1f);
        paint.setShadowLayer(u * 0.5f, 0, 0, BLUE);

        for (int side = -1; side <= 1; side += 2) {
            float x = cx + side * u * 1.7f + look, y = cy;
            if (mood.equals("happy")) {
                stroke(u * 0.3f);
                c.drawArc(x - u, y - u * 0.6f, x + u, y + u, 200, 140, false, paint);
            } else if (mood.equals("love")) {
                fill();
                Path heart = new Path();
                heart.moveTo(x, y + u);
                heart.cubicTo(x - u * 2, y - u * 0.3f, x - u * 0.6f, y - u * 1.5f, x, y - u * 0.4f);
                heart.cubicTo(x + u * 0.6f, y - u * 1.5f, x + u * 2, y - u * 0.3f, x, y + u);
                c.drawPath(heart, paint);
            } else {
                fill();
                float h = half * open * (mood.equals("sad") ? 0.65f : mood.equals("angry") ? 0.55f : 1f);
                c.drawRoundRect(x - half, y - h, x + half, y + h, u * 0.3f, u * 0.3f, paint);
                if (mood.equals("sad") || mood.equals("angry")) {
                    stroke(u * 0.18f);
                    float tilt = mood.equals("sad") ? -u * 0.3f : u * 0.3f;
                    // inner end is nearer the middle of the face
                    c.drawLine(x + side * u, y - u * 1.3f - tilt, x - side * u, y - u * 1.3f + tilt, paint);
                }
            }
        }

        float my = cy + u * 2.2f;
        if (state == SPEAKING) {
            fill();
            float m = u * (0.12f + 0.3f * (float) Math.abs(Math.sin(now / 130.0)));
            c.drawOval(cx - u * 0.5f, my - m, cx + u * 0.5f, my + m, paint);
        } else if (surprised || listen) {
            fill();
            c.drawCircle(cx, my, u * 0.22f, paint);
        } else {
            stroke(u * 0.15f);
            if (mood.equals("sad")) c.drawArc(cx - u * 0.6f, my, cx + u * 0.6f, my + u * 0.8f, 210, 120, false, paint);
            else c.drawArc(cx - u * 0.6f, my - u * 0.6f, cx + u * 0.6f, my + u * 0.2f, 30, 120, false, paint);
        }
        postInvalidateDelayed(state == IDLE ? 90 : 50); // fewer redraws when resting = less battery
    }
}
