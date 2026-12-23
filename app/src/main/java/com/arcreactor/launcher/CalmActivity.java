package com.arcreactor.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Calm mode: dim screen, paced breathing, then a 5-4-3-2-1 grounding walk-through. */
public class CalmActivity extends Activity {

    private static final String[][] GROUNDING = {
            {"5", "Name 5 things you can SEE.", "Look around slowly. Say each one in your head."},
            {"4", "Name 4 things you can FEEL.", "Your feet on the floor. Your clothes. The air. Something in your hand."},
            {"3", "Name 3 things you can HEAR.", "Near sounds and far sounds. It is OK if one is silence."},
            {"2", "Name 2 things you can SMELL.", "Or 2 smells you like, if nothing is around."},
            {"1", "Name 1 thing you can TASTE.", "Or take one sip of water."},
            {"\u2713", "Well done.", "You can breathe some more, or go back when you are ready."},
    };

    private BreathingView breathing;
    private LinearLayout grounding;
    private TextView gNum, gTitle, gBody, gNext, modeButton;
    private int step;
    private float savedBrightness;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        savedBrightness = lp.screenBrightness;
        lp.screenBrightness = 0.15f; // dim, only while this screen is open
        getWindow().setAttributes(lp);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        breathing = new BreathingView(this);
        root.addView(breathing, new FrameLayout.LayoutParams(-1, -1));

        grounding = new LinearLayout(this);
        grounding.setOrientation(LinearLayout.VERTICAL);
        grounding.setGravity(Gravity.CENTER);
        int p = Ui.dp(this, 28);
        grounding.setPadding(p, p, p, p);
        gNum = Ui.title(this, "");
        gNum.setTextSize(72);
        gNum.setGravity(Gravity.CENTER);
        gTitle = Ui.text(this, "", 24);
        gTitle.setGravity(Gravity.CENTER);
        gBody = Ui.text(this, "", 16);
        gBody.setTextColor(Ui.DIM);
        gBody.setGravity(Gravity.CENTER);
        gBody.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 28));
        gNext = Ui.button(this, "NEXT", v -> showStep(step + 1));
        grounding.addView(gNum);
        grounding.addView(gTitle);
        grounding.addView(gBody);
        grounding.addView(gNext, new LinearLayout.LayoutParams(Ui.dp(this, 200), ViewGroup.LayoutParams.WRAP_CONTENT));
        grounding.setVisibility(View.GONE);
        root.addView(grounding, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(this);
        int bp = Ui.dp(this, 14);
        bar.setPadding(bp, bp, bp, bp);
        modeButton = Ui.button(this, "GROUNDING", v -> toggleMode());
        bar.addView(modeButton, Ui.weighted(this, 6));
        bar.addView(Ui.button(this, "I'M OK", v -> finish()), Ui.weighted(this, 6));
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        TextView top = Ui.text(this, "Follow the circle. Nothing else needs doing right now.", 15);
        top.setTextColor(Ui.DIM);
        top.setGravity(Gravity.CENTER);
        top.setPadding(bp, Ui.dp(this, 24), bp, 0);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        setContentView(root);
    }

    private void toggleMode() {
        boolean toGrounding = grounding.getVisibility() != View.VISIBLE;
        grounding.setVisibility(toGrounding ? View.VISIBLE : View.GONE);
        breathing.setVisibility(toGrounding ? View.GONE : View.VISIBLE);
        breathing.setRunning(!toGrounding);
        modeButton.setText(toGrounding ? "BREATHING" : "GROUNDING");
        if (toGrounding) showStep(0);
    }

    private void showStep(int i) {
        if (i >= GROUNDING.length) { toggleMode(); return; }
        step = i;
        gNum.setText(GROUNDING[i][0]);
        gTitle.setText(GROUNDING[i][1]);
        gBody.setText(GROUNDING[i][2]);
        gNext.setText(i == GROUNDING.length - 1 ? "BACK TO BREATHING" : "NEXT");
    }

    @Override protected void onResume() {
        super.onResume();
        if (breathing.getVisibility() == View.VISIBLE) breathing.setRunning(true);
    }

    @Override protected void onPause() {
        super.onPause();
        breathing.setRunning(false);
    }

    @Override public void finish() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = savedBrightness;
        getWindow().setAttributes(lp);
        super.finish();
    }
}
