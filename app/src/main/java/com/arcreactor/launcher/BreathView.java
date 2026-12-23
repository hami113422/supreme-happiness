package com.arcreactor.launcher;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** A soft reactor-style circle that grows (in 4 s), holds (4 s) and shrinks (out 6 s). */
public class BreathView extends View {

    static final long IN = 4000, HOLD = 4000, OUT = 6000, CYCLE = IN + HOLD + OUT;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long start = SystemClock.uptimeMillis();
    // Built once at radius 1 and placed with a matrix each frame, instead of a new gradient per frame.
    private final android.graphics.Matrix place = new android.graphics.Matrix();
    private final RadialGradient glowShader = new RadialGradient(0, 0, 1,
            new int[]{Color.argb(200, 232, 253, 255), Color.argb(120, 79, 227, 255), Color.argb(0, 79, 227, 255)},
            new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    private boolean running;
    private Runnable onPhase;
    private String lastPhase = "";

    public BreathView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Ui.CYAN);
        ring.setMaskFilter(new BlurMaskFilter(12f, BlurMaskFilter.Blur.SOLID));
    }

    static String phaseLabel(long ms) {
        long t = ms % CYCLE;
        if (t < IN) return "Breathe in";
        if (t < IN + HOLD) return "Hold";
        return "Breathe out";
    }

    /** 0 = smallest, 1 = largest. */
    static float size(long ms) {
        long t = ms % CYCLE;
        if (t < IN) return t / (float) IN;
        if (t < IN + HOLD) return 1f;
        return 1f - (t - IN - HOLD) / (float) OUT;
    }

    long elapsed() { return SystemClock.uptimeMillis() - start; }

    void setOnPhaseChange(Runnable r) { onPhase = r; }

    void setRunning(boolean run) {
        running = run;
        if (run) invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        long ms = elapsed();
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float max = Math.min(getWidth(), getHeight()) * 0.42f;
        // Ease so the motion feels smooth rather than mechanical.
        float s = size(ms);
        float eased = (float) (0.5 - 0.5 * Math.cos(Math.PI * s));
        float r = max * (0.35f + 0.65f * eased);

        place.setScale(r * 1.3f, r * 1.3f);
        place.postTranslate(cx, cy);
        glowShader.setLocalMatrix(place);
        fill.setShader(glowShader);
        c.drawCircle(cx, cy, r * 1.3f, fill);
        ring.setStrokeWidth(max * 0.025f);
        c.drawCircle(cx, cy, r, ring);

        String phase = phaseLabel(ms);
        if (!phase.equals(lastPhase)) {
            lastPhase = phase;
            if (onPhase != null) post(onPhase);
        }
        if (running) postInvalidateOnAnimation();
    }
}
