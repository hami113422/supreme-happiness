package com.arcreactor.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look for the Calm & Plan screens: black, cyan, big clear text. */
final class Ui {

    static final int CYAN = Color.rgb(79, 227, 255);
    static final int CYAN_DIM = Color.argb(140, 79, 227, 255);
    static final int TEXT = Color.rgb(200, 245, 255);

    private Ui() {}

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable outline(Context c, int fillAlpha) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 18));
        bg.setStroke(dp(c, 1), CYAN);
        bg.setColor(Color.argb(fillAlpha, 79, 227, 255));
        return bg;
    }

    /** A rounded, cyan-outlined button in the HUD style. */
    static TextView button(Context c, String label) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setTextColor(CYAN);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 12), dp(c, 14), dp(c, 12), dp(c, 14));
        b.setBackground(outline(c, 30));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static TextView title(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(CYAN);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setPadding(0, 0, 0, dp(c, 12));
        return t;
    }

    static TextView body(Context c, String text, float sp) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    /** A vertical page that keeps clear of the status and navigation bars. */
    static LinearLayout page(Activity a) {
        a.getWindow().setDecorFitsSystemWindows(false);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.BLACK);
        box.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(dp(a, 20), bars.top + dp(a, 16), dp(a, 20), bars.bottom + dp(a, 16));
            return insets;
        });
        return box;
    }

    static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weighted(float w) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    static View gap(Context c, int dpHeight) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dpHeight)));
        return v;
    }
}
