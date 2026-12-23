package com.arcreactor.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Overload button: dim screen, slow breathing, then 5-4-3-2-1 grounding. */
public class CalmActivity extends Activity {

    static final String[] GROUNDING = {
            "Name 5 things you can see.",
            "Name 4 things you can touch.",
            "Name 3 things you can hear.",
            "Name 2 things you can smell.",
            "Name 1 thing you can taste.",
            "Well done."};

    private BreathView breath;
    private TextView phase;
    private LinearLayout page;
    private int step = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 0.1f;
        getWindow().setAttributes(lp);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        page = Ui.page(this);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        showBreathing();
        setContentView(page);
    }

    private void showBreathing() {
        page.removeAllViews();
        breath = new BreathView(this);
        page.addView(breath, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        phase = Ui.body(this, "Breathe in", 32);
        phase.setTextColor(Ui.CYAN);
        phase.setGravity(Gravity.CENTER);
        phase.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(phase, Ui.wide());
        breath.setOnPhaseChange(() -> phase.setText(BreathView.phaseLabel(breath.elapsed())));

        TextView hint = Ui.body(this, "In for 4 · hold for 4 · out for 6", 16);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 24));
        page.addView(hint, Ui.wide());

        LinearLayout row = new LinearLayout(this);
        TextView ground = Ui.button(this, "GROUND ME");
        ground.setOnClickListener(v -> { step = 0; showGrounding(); });
        TextView close = Ui.button(this, "CLOSE");
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams l = Ui.weighted(1);
        l.setMarginEnd(Ui.dp(this, 12));
        row.addView(ground, l);
        row.addView(close, Ui.weighted(1));
        page.addView(row, Ui.wide());
        breath.setRunning(true);
    }

    private void showGrounding() {
        if (breath != null) breath.setRunning(false);
        page.removeAllViews();
        TextView prompt = Ui.body(this, GROUNDING[step], 34);
        prompt.setGravity(Gravity.CENTER);
        page.addView(prompt, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        prompt.setGravity(Gravity.CENTER);

        boolean last = step == GROUNDING.length - 1;
        LinearLayout row = new LinearLayout(this);
        TextView again = Ui.button(this, "BREATHE");
        again.setOnClickListener(v -> showBreathing());
        TextView next = Ui.button(this, last ? "CLOSE" : "NEXT");
        next.setOnClickListener(v -> {
            if (last) finish();
            else { step++; showGrounding(); }
        });
        LinearLayout.LayoutParams l = Ui.weighted(1);
        l.setMarginEnd(Ui.dp(this, 12));
        row.addView(again, l);
        row.addView(next, Ui.weighted(1));
        page.addView(row, Ui.wide());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (breath != null && breath.isAttachedToWindow()) breath.setRunning(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (breath != null) breath.setRunning(false);
    }
}
