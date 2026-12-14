package com.megent.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Megent's own animated face: round mint eyes and a small mouth. */
public class FaceView extends View {
    public static final int IDLE = 0, THINKING = 1, SPEAKING = 2;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int state = IDLE;

    public FaceView(Context c) { super(c); }

    public void setState(int s) { state = s; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) * 0.13f;
        float cx = w / 2, cy = h * 0.45f, gap = r * 1.75f;
        // blink for a moment every four seconds
        float open = now % 4000 < 160 ? 0.1f : 1f;
        float look = state == THINKING ? (float) Math.sin(now / 300.0) * r * 0.45f : 0;
        float lift = state == THINKING ? -r * 0.3f : 0;

        for (int side = -1; side <= 1; side += 2) {
            float x = cx + side * gap + look, y = cy + lift;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF5CFFC1);
            c.drawOval(x - r, y - r * open, x + r, y + r * open, paint);
            if (open == 1f) {
                paint.setColor(0xFFFFFFFF);
                c.drawCircle(x + r * 0.35f, y - r * 0.35f, r * 0.2f, paint);
            }
        }

        paint.setColor(0xFF5CFFC1);
        float my = cy + r * 2f;
        if (state == SPEAKING) {
            float m = r * (0.15f + 0.3f * (float) Math.abs(Math.sin(now / 130.0)));
            paint.setStyle(Paint.Style.FILL);
            c.drawOval(cx - r * 0.55f, my - m, cx + r * 0.55f, my + m, paint);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(r * 0.14f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(cx - r * 0.6f, my - r * 0.6f, cx + r * 0.6f, my + r * 0.2f, 30, 120, false, paint);
        }
        postInvalidateDelayed(40);
    }
}
