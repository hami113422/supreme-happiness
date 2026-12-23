package com.arcreactor.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Shared look (cyan on black, rounded outlines) and storage helpers for the helper screens. */
final class Ui {
    static final int CYAN = Color.rgb(79, 227, 255);
    static final int TEXT = Color.rgb(205, 245, 255);
    static final int DIM = Color.argb(150, 160, 230, 245);
    static final int PANEL = Color.argb(40, 79, 227, 255);

    private static final String PREFS = "helper";
    static final String KEY_ROUTINES = "routines";
    static final String KEY_CHECKINS = "checkins";
    static final String KEY_JARVIS_URL = "jarvis_url";
    static final String KEY_JARVIS_MODEL = "jarvis_model";

    private Ui() {}

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    static List<Routine> loadRoutines(Context c) { return Routine.listFromJson(prefs(c).getString(KEY_ROUTINES, null)); }

    static void saveRoutines(Context c, List<Routine> list) {
        prefs(c).edit().putString(KEY_ROUTINES, Routine.listToJson(list)).apply();
    }

    static List<CheckIn> loadCheckIns(Context c) { return CheckIn.listFromJson(prefs(c).getString(KEY_CHECKINS, null)); }

    static void saveCheckIns(Context c, List<CheckIn> list) {
        prefs(c).edit().putString(KEY_CHECKINS, CheckIn.listToJson(list)).apply();
    }

    static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }

    static int nowMinutes() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    static String hhmm(int h, int m) { return String.format(Locale.US, "%02d:%02d", h, m); }

    static GradientDrawable outline(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, radiusDp));
        g.setColor(fill);
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    /** A screen: black, scrolling column with a title. Returns the column to fill. */
    static LinearLayout screen(Activity a, String title) {
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = dp(a, 18);
        col.setPadding(p, p, p, p);
        scroll.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(title(a, title));
        a.setContentView(scroll);
        return col;
    }

    static TextView title(Context c, String s) {
        TextView t = text(c, s, 24);
        t.setTextColor(CYAN);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setShadowLayer(14f, 0, 0, CYAN);
        t.setPadding(0, 0, 0, dp(c, 12));
        return t;
    }

    static TextView label(Context c, String s) {
        TextView t = text(c, s.toUpperCase(Locale.ROOT), 12);
        t.setTextColor(CYAN);
        t.setTypeface(Typeface.MONOSPACE);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, dp(c, 16), 0, dp(c, 6));
        return t;
    }

    static TextView text(Context c, String s, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    static TextView button(Context c, String s, View.OnClickListener l) {
        TextView b = text(c, s, 15);
        b.setTextColor(CYAN);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        int ph = dp(c, 14), pv = dp(c, 12);
        b.setPadding(ph, pv, ph, pv);
        b.setBackground(outline(c, PANEL, CYAN, 22));
        b.setOnClickListener(l);
        b.setClickable(true);
        return b;
    }

    static EditText input(Context c, String hint, boolean multiLine) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(DIM);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setBackground(outline(c, PANEL, Color.argb(140, 79, 227, 255), 14));
        int p = dp(c, 12);
        e.setPadding(p, p, p, p);
        if (multiLine) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(3);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setSingleLine(true);
        }
        return e;
    }

    static LinearLayout.LayoutParams fullWidth(Context c, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topMarginDp);
        return lp;
    }

    static LinearLayout.LayoutParams weighted(Context c, int sideMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = lp.rightMargin = dp(c, sideMarginDp);
        return lp;
    }
}
