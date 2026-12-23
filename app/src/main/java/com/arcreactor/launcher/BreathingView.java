package com.arcreactor.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/** A soft glowing circle that grows as you breathe in and shrinks as you breathe out. */
public class BreathingView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long start = SystemClock.uptimeMillis();
    private boolean running;

    public BreathingView(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Color.argb(90, 79, 227, 255));
        big.setColor(Color.rgb(205, 245, 255));
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        small.setColor(Color.argb(160, 160, 230, 245));
        small.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(Typeface.MONOSPACE);
    }

    public void setRunning(boolean r) {
        if (r && !running) start = SystemClock.uptimeMillis();
        running = r;
        invalidate();
    }

    /** Whole breaths completed since start. */
    public int cycles() {
        return (int) (((SystemClock.uptimeMillis() - start) / 1000f) / Breathing.CYCLE);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        float t = (SystemClock.uptimeMillis() - start) / 1000f;
        float s = Breathing.scale(t);
        float cx = w / 2f, cy = h * 0.45f;
        float maxR = Math.min(w, h) * 0.38f;
        float r = maxR * (0.35f + 0.65f * s);

        ring.setStrokeWidth(maxR * 0.01f);
        c.drawCircle(cx, cy, maxR, ring);
        c.drawCircle(cx, cy, maxR * 0.35f, ring);

        fill.setShader(new RadialGradient(cx, cy, r,
                new int[]{Color.argb(170, 180, 245, 255), Color.argb(90, 79, 227, 255), Color.argb(0, 79, 227, 255)},
                new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, fill);

        big.setTextSize(w * 0.08f);
        c.drawText(Breathing.label(Breathing.phase(t)), cx, cy + maxR + w * 0.16f, big);
        small.setTextSize(w * 0.045f);
        c.drawText(String.valueOf(Breathing.secondsLeft(t)), cx, cy + maxR + w * 0.24f, small);

        if (running) postInvalidateOnAnimation();
    }
}
