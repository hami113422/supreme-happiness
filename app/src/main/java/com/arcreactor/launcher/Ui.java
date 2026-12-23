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
        b.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName()); // TalkBack says "button"
            }
        });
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

    /**
     * A notice shown while notifications are off, with a button to Android's setting for them.
     * Hidden (GONE) while notifications are on. Call {@link #refreshBanner} from onResume.
     */
    static LinearLayout notificationBanner(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        GradientDrawable bg = outline(a, 0);
        bg.setStroke(dp(a, 2), Color.rgb(255, 196, 92));
        bg.setColor(Color.argb(40, 255, 196, 92));
        box.setBackground(bg);
        TextView msg = body(a, "Notifications are off, so your warnings and check-ins can't reach you.", 16);
        msg.setTextColor(Color.rgb(255, 225, 170));
        box.addView(msg);
        TextView fix = button(a, "TURN ON NOTIFICATIONS");
        fix.setOnClickListener(v -> a.startActivity(
                new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.getPackageName())));
        LinearLayout.LayoutParams lp = wide();
        lp.topMargin = dp(a, 10);
        box.addView(fix, lp);
        LinearLayout.LayoutParams outer = wide();
        outer.bottomMargin = dp(a, 14);
        box.setLayoutParams(outer);
        return box;
    }

    static void refreshBanner(Activity a, View banner) {
        boolean on = a.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();
        banner.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    static String clock(int minuteOfDay) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }
}
