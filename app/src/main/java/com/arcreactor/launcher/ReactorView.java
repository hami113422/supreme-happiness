package com.arcreactor.launcher;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Full-screen animated arc reactor with a HUD (time, date, battery) drawn around it.
 * The animation only runs while the view is "running" (the home screen is visible),
 * so it costs no battery while you are in another app.
 */
public class ReactorView extends View {

    private static final int CYAN = Color.rgb(79, 227, 255);
    private static final int CYAN_SOFT = Color.argb(90, 79, 227, 255);
    private static final int WHITE_HOT = Color.rgb(232, 253, 255);

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    // Built once and reused every frame (60 times a second), so drawing doesn't churn memory or battery.
    // Gradients are made at radius 1 around (0, 0) and placed with a matrix.
    private final android.graphics.Matrix place = new android.graphics.Matrix();
    private final RadialGradient haloShader = new RadialGradient(0, 0, 1,
            new int[]{Color.argb(255, 79, 227, 255), Color.argb(0, 79, 227, 255)},
            new float[]{0.35f, 1f}, Shader.TileMode.CLAMP);
    private final RadialGradient coreShader = new RadialGradient(0, 0, 1,
            new int[]{Color.WHITE, WHITE_HOT, CYAN, Color.argb(0, 79, 227, 255)},
            new float[]{0f, 0.3f, 0.6f, 1f}, Shader.TileMode.CLAMP);
    private BlurMaskFilter coilBlur;
    private float coilBlurFor = -1;

    private boolean running;
    private long startTime = SystemClock.uptimeMillis();

    private String time = "";
    private String date = "";
    private int battery = -1;
    private boolean charging;
    private String status = "SYSTEMS ONLINE";
    private String next = "";
    private int bottomReserve;

    public ReactorView(Context context) { this(context, null); }

    public ReactorView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // needed for BlurMaskFilter glow

        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(CYAN);

        glow.setStyle(Paint.Style.STROKE);
        glow.setColor(CYAN);

        fill.setStyle(Paint.Style.FILL);

        text.setColor(CYAN);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        text.setShadowLayer(18f, 0, 0, CYAN);

        smallText.setColor(CYAN);
        smallText.setTextAlign(Paint.Align.CENTER);
        smallText.setTypeface(Typeface.MONOSPACE);
        smallText.setShadowLayer(10f, 0, 0, CYAN);

        // TalkBack: say what the reactor is and that double-tapping opens the apps.
        setContentDescription("Arc reactor. Double-tap to open your apps.");
        setFocusable(true);
        setClickable(true);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    public void setRunning(boolean run) {
        if (running == run) return;
        running = run;
        if (run) invalidate();
    }

    public void setClock(String time, String date) {
        this.time = time;
        this.date = date;
        invalidate();
    }

    public void setBattery(int percent, boolean charging) {
        this.battery = percent;
        this.charging = charging;
        invalidate();
    }

    public void setStatus(String status) {
        this.status = status;
        invalidate();
    }

    /** The schedule line shown under the status line. */
    public void setNext(String next) {
        this.next = next;
        invalidate();
    }

    /** Pixels at the bottom covered by the Calm & Plan buttons. */
    public void setBottomReserve(int px) {
        bottomReserve = px;
        invalidate();
    }

    /** HUD text is all capitals. */
    static String hudCase(String s) {
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    /** True if (x, y) is on the reactor itself. */
    public boolean hitReactor(float x, float y) {
        float cx = getWidth() / 2f, cy = reactorCenterY();
        float r = reactorRadius();
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= r * r;
    }

    private float reactorRadius() { return Math.min(getWidth(), getHeight()) * 0.36f; }

    private float reactorCenterY() { return getHeight() * 0.50f; }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        float t = (SystemClock.uptimeMillis() - startTime) / 1000f;
        float cx = w / 2f, cy = reactorCenterY();
        float R = reactorRadius();
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 2.2);

        drawBackgroundGrid(c, w, h, t);

        // Outer halo
        placeShader(haloShader, cx, cy, R * 1.6f);
        fill.setShader(haloShader);
        fill.setAlpha((int) (70 + 50 * pulse)); // the halo's brightness pulses
        c.drawCircle(cx, cy, R * 1.6f, fill);
        fill.setAlpha(255);
        fill.setShader(null);

        // Rotating outer tick ring
        c.save();
        c.rotate(t * 12f, cx, cy);
        ring.setStrokeWidth(R * 0.012f);
        ring.setAlpha(170);
        for (int i = 0; i < 72; i++) {
            float len = (i % 6 == 0) ? R * 0.07f : R * 0.035f;
            c.drawLine(cx, cy - R, cx, cy - R + len, ring);
            c.rotate(5f, cx, cy);
        }
        c.restore();

        // Counter-rotating dashed arcs
        drawArcBand(c, cx, cy, R * 0.92f, R * 0.025f, -t * 25f, 8, 32f, 200);
        drawArcBand(c, cx, cy, R * 0.86f, R * 0.012f, t * 40f, 3, 80f, 140);

        // Casing ring
        ring.setAlpha(255);
        ring.setStrokeWidth(R * 0.03f);
        c.drawCircle(cx, cy, R * 0.78f, ring);

        // Coil segments (10 glowing blocks)
        float coilOuter = R * 0.74f, coilInner = R * 0.52f;
        oval.set(cx - (coilOuter + coilInner) / 2f, cy - (coilOuter + coilInner) / 2f,
                cx + (coilOuter + coilInner) / 2f, cy + (coilOuter + coilInner) / 2f);
        glow.setStrokeWidth(coilOuter - coilInner);
        glow.setStrokeCap(Paint.Cap.BUTT);
        for (int i = 0; i < 10; i++) {
            float wave = 0.5f + 0.5f * (float) Math.sin(t * 3f - i * 0.63f);
            if (coilBlurFor != R) {
                coilBlur = new BlurMaskFilter(R * 0.05f, BlurMaskFilter.Blur.SOLID);
                coilBlurFor = R;
            }
            glow.setMaskFilter(coilBlur);
            glow.setColor(Color.argb((int) (120 + 135 * wave), 79, 227, 255));
            c.drawArc(oval, i * 36f - 90f + 3f, 30f, false, glow);
        }
        glow.setMaskFilter(null);

        // Coil inner edge ring
        ring.setStrokeWidth(R * 0.015f);
        ring.setColor(WHITE_HOT);
        ring.setAlpha(200);
        c.drawCircle(cx, cy, coilInner - R * 0.03f, ring);
        ring.setColor(CYAN);

        // Spokes into the core
        c.save();
        c.rotate(-t * 8f, cx, cy);
        ring.setStrokeWidth(R * 0.02f);
        ring.setAlpha(160);
        for (int i = 0; i < 3; i++) {
            c.drawLine(cx, cy - coilInner + R * 0.05f, cx, cy - R * 0.22f, ring);
            c.rotate(120f, cx, cy);
        }
        c.restore();
        ring.setAlpha(255);

        // Core: glowing white-blue center
        float coreR = R * (0.22f + 0.015f * pulse);
        placeShader(coreShader, cx, cy, coreR * 1.8f);
        fill.setShader(coreShader);
        c.drawCircle(cx, cy, coreR * 1.8f, fill);
        fill.setShader(null);

        ring.setStrokeWidth(R * 0.02f);
        ring.setColor(WHITE_HOT);
        c.drawCircle(cx, cy, coreR, ring);
        ring.setColor(CYAN);

        drawHud(c, w, h, cx, cy, R, t);

        if (running) postInvalidateOnAnimation();
    }

    private void placeShader(Shader s, float cx, float cy, float radius) {
        place.setScale(radius, radius);
        place.postTranslate(cx, cy);
        s.setLocalMatrix(place);
    }

    private void drawArcBand(Canvas c, float cx, float cy, float r, float stroke,
                             float rotation, int count, float sweep, int alpha) {
        oval.set(cx - r, cy - r, cx + r, cy + r);
        ring.setStrokeWidth(stroke);
        ring.setAlpha(alpha);
        float step = 360f / count;
        for (int i = 0; i < count; i++) {
            c.drawArc(oval, rotation + i * step, sweep, false, ring);
        }
        ring.setAlpha(255);
    }

    private void drawBackgroundGrid(Canvas c, int w, int h, float t) {
        ring.setStrokeWidth(1f);
        ring.setColor(CYAN_SOFT);
        ring.setAlpha(22);
        float step = w / 12f;
        float offset = (t * 6f) % step;
        for (float y = offset; y < h; y += step) c.drawLine(0, y, w, y, ring);
        for (float x = 0; x < w; x += step) c.drawLine(x, 0, x, h, ring);
        ring.setColor(CYAN);
        ring.setAlpha(255);
    }

    private void drawHud(Canvas c, int w, int h, float cx, float cy, float R, float t) {
        // Time and date above the reactor
        text.setTextSize(w * 0.17f);
        c.drawText(time, cx, cy - R * 1.45f, text);
        smallText.setTextSize(w * 0.038f);
        smallText.setAlpha(220);
        c.drawText(hudCase(date), cx, cy - R * 1.45f + w * 0.07f, smallText);

        // Battery arc around the reactor
        if (battery >= 0) {
            float r = R * 1.08f;
            oval.set(cx - r, cy - r, cx + r, cy + r);
            ring.setStrokeWidth(R * 0.02f);
            ring.setAlpha(50);
            c.drawArc(oval, 135f, 270f, false, ring);
            ring.setAlpha(255);
            if (battery <= 15 && !charging) ring.setColor(Color.rgb(255, 90, 70));
            c.drawArc(oval, 135f, 270f * battery / 100f, false, ring);
            ring.setColor(CYAN);
        }

        // Status lines below
        float y = cy + R * 1.35f;
        smallText.setTextSize(w * 0.036f);
        String power = battery < 0 ? "POWER --" :
                "POWER " + battery + "%" + (charging ? "  \u26A1 CHARGING" : "");
        c.drawText(power, cx, y, smallText);
        boolean blink = ((int) (t * 1.5f)) % 2 == 0;
        smallText.setAlpha(blink ? 255 : 140);
        c.drawText(status, cx, y + w * 0.06f, smallText);
        if (!next.isEmpty()) {
            smallText.setAlpha(255);
            float size = w * 0.036f;
            smallText.setTextSize(size);
            float fit = smallText.measureText(next);
            if (fit > w * 0.92f) smallText.setTextSize(size * w * 0.92f / fit);
            c.drawText(next, cx, y + w * 0.13f, smallText);
        }
        smallText.setAlpha(150);
        smallText.setTextSize(w * 0.03f);
        c.drawText("TAP CORE OR SWIPE UP FOR APPS", cx, h - bottomReserve - w * 0.04f, smallText);
        smallText.setAlpha(255);
    }
}
