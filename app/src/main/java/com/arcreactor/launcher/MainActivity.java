package com.arcreactor.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The home screen: an animated arc reactor plus a slide-up app drawer. */
public class MainActivity extends Activity {

    private static final int CYAN = Color.rgb(79, 227, 255);

    private ReactorView reactor;
    private LinearLayout helperPanel;
    private TextView routineStrip;
    private LinearLayout drawer;
    private EditText search;
    private AppAdapter adapter;
    private final List<App> allApps = new ArrayList<>();

    private final BroadcastReceiver clockReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateClock(); }
    };

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateBattery(intent); }
    };

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { loadApps(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setDecorFitsSystemWindows(false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        reactor = new ReactorView(this);
        root.addView(reactor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        helperPanel = buildHelperPanel();
        root.addView(helperPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        drawer = buildDrawer();
        drawer.setVisibility(View.GONE);
        root.addView(drawer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            drawer.setPadding(dp(12), bars.top + dp(12), dp(12), bars.bottom + dp(8));
            helperPanel.setPadding(dp(10), 0, dp(10), bars.bottom + dp(10));
            return insets;
        });

        GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (reactor.hitReactor(e.getX(), e.getY())) openDrawer();
                return true;
            }

            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (vy < -800 && Math.abs(vy) > Math.abs(vx)) { openDrawer(); return true; }
                return false;
            }

            @Override public void onLongPress(MotionEvent e) {
                startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            }
        });
        reactor.setOnTouchListener((v, ev) -> gestures.onTouchEvent(ev));

        setContentView(root);
        loadApps();

        IntentFilter pkg = new IntentFilter();
        pkg.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkg.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkg.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkg.addDataScheme("package");
        registerReceiver(packageReceiver, pkg);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter time = new IntentFilter();
        time.addAction(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(clockReceiver, time);
        Intent sticky = registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) updateBattery(sticky);
        updateClock();
        reactor.setRunning(drawer.getVisibility() != View.VISIBLE);
    }

    @Override
    protected void onPause() {
        super.onPause();
        reactor.setRunning(false);
        unregisterReceiver(clockReceiver);
        unregisterReceiver(batteryReceiver);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterReceiver(packageReceiver);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Pressing Home while already home closes the drawer.
        closeDrawer();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // A launcher never exits on Back; it only closes the drawer.
        if (drawer.getVisibility() == View.VISIBLE) closeDrawer();
    }

    // ---- HUD ----

    private void updateClock() {
        Date now = new Date();
        String time = DateFormat.is24HourFormat(this)
                ? DateFormat.format("HH:mm", now).toString()
                : DateFormat.format("h:mm", now).toString();
        String date = DateFormat.format("EEEE, MMMM d", now).toString();
        reactor.setClock(time, date);
        int hour = Integer.parseInt(DateFormat.format("H", now).toString());
        String greet = hour < 5 ? "WORKING LATE, SIR" : hour < 12 ? "GOOD MORNING, SIR"
                : hour < 18 ? "GOOD AFTERNOON, SIR" : "GOOD EVENING, SIR";
        reactor.setStatus("SYSTEMS ONLINE  \u2022  " + greet);
        updateRoutineStrip();
    }

    // ---- Helper panel: routine strip + Calm / Routines / Ask Jarvis / Check-in ----

    private LinearLayout buildHelperPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);

        routineStrip = Ui.text(this, "", 15);
        routineStrip.setGravity(Gravity.CENTER);
        routineStrip.setPadding(dp(14), dp(10), dp(14), dp(10));
        routineStrip.setBackground(Ui.outline(this, Color.argb(30, 79, 227, 255), Color.argb(90, 79, 227, 255), 18));
        routineStrip.setOnClickListener(v -> stepDone());
        routineStrip.setOnLongClickListener(v -> { open(RoutinesActivity.class); return true; });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = sp.rightMargin = dp(4);
        sp.bottomMargin = dp(10);
        panel.addView(routineStrip, sp);

        LinearLayout bar = new LinearLayout(this);
        bar.addView(barButton("CALM", CalmActivity.class), Ui.weighted(this, 4));
        bar.addView(barButton("ROUTINE", RoutinesActivity.class), Ui.weighted(this, 4));
        bar.addView(barButton("JARVIS", AskJarvisActivity.class), Ui.weighted(this, 4));
        bar.addView(barButton("CHECK-IN", CheckInActivity.class), Ui.weighted(this, 4));
        panel.addView(bar);
        return panel;
    }

    private TextView barButton(String label, Class<?> target) {
        TextView b = Ui.button(this, label, v -> open(target));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setPadding(0, dp(14), 0, dp(14));
        return b;
    }

    private void open(Class<?> target) {
        startActivity(new Intent(this, target));
    }

    private void updateRoutineStrip() {
        if (routineStrip == null) return;
        String today = Ui.today();
        List<Routine> all = Ui.loadRoutines(this);
        Routine r = Routine.active(all, today, Ui.nowMinutes());
        if (r == null) {
            routineStrip.setText(all.isEmpty()
                    ? "No routine yet \u2022 hold here to make one\nTap the core or swipe up for apps"
                    : "Nothing on right now \u2022 tap the core or swipe up for apps");
            routineStrip.setTextColor(Ui.DIM);
            return;
        }
        int i = r.currentStep(today);
        String next = i + 1 < r.steps.size() ? "\nthen: " + r.steps.get(i + 1) : "\nlast step";
        routineStrip.setText(r.name.toUpperCase(Locale.ROOT) + " " + (i + 1) + "/" + r.steps.size()
                + "  \u25B6  " + r.steps.get(i) + next + "   (tap when done)");
        routineStrip.setTextColor(Ui.TEXT);
    }

    /** Tap on the strip: tick off the step shown and move to the next one. */
    private void stepDone() {
        String today = Ui.today();
        List<Routine> all = Ui.loadRoutines(this);
        Routine r = Routine.active(all, today, Ui.nowMinutes());
        if (r == null) { open(RoutinesActivity.class); return; }
        int i = r.currentStep(today);
        r.markDone(i, today);
        Ui.saveRoutines(this, all);
        if (r.currentStep(today) < 0) {
            Toast.makeText(this, r.name + " done. Nice work.", Toast.LENGTH_SHORT).show();
        }
        updateRoutineStrip();
    }

    private void updateBattery(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL;
        if (level >= 0 && scale > 0) reactor.setBattery(Math.round(level * 100f / scale), charging);
    }

    // ---- App drawer ----

    private LinearLayout buildDrawer() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.argb(235, 0, 8, 14));
        box.setClickable(true);

        search = new EditText(this);
        search.setHint(R.string.search_hint);
        search.setSingleLine(true);
        search.setTextColor(CYAN);
        search.setHintTextColor(Color.argb(120, 79, 227, 255));
        search.setTypeface(android.graphics.Typeface.MONOSPACE);
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), CYAN);
        bg.setColor(Color.argb(40, 79, 227, 255));
        search.setBackground(bg);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { adapter.filter(s.toString()); }
            public void afterTextChanged(Editable s) {}
        });
        box.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setVerticalSpacing(dp(18));
        grid.setPadding(0, dp(16), 0, 0);
        grid.setClipToPadding(false);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> launch(adapter.getItem(pos)));
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            App app = adapter.getItem(pos);
            Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", app.component.getPackageName(), null));
            startActivity(info);
            return true;
        });
        box.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return box;
    }

    private void openDrawer() {
        if (drawer.getVisibility() == View.VISIBLE) return;
        drawer.setAlpha(0f);
        drawer.setTranslationY(dp(60));
        drawer.setVisibility(View.VISIBLE);
        drawer.animate().alpha(1f).translationY(0f).setDuration(220).start();
        reactor.setRunning(false);
    }

    private void closeDrawer() {
        if (drawer.getVisibility() != View.VISIBLE) return;
        search.setText("");
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        drawer.animate().alpha(0f).translationY(dp(60)).setDuration(180)
                .withEndAction(() -> drawer.setVisibility(View.GONE)).start();
        reactor.setRunning(true);
    }

    private void launch(App app) {
        try {
            LauncherApps la = getSystemService(LauncherApps.class);
            la.startMainActivity(app.component, Process.myUserHandle(), null, null);
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open " + app.label, Toast.LENGTH_SHORT).show();
        }
    }

    private void loadApps() {
        LauncherApps la = getSystemService(LauncherApps.class);
        List<LauncherActivityInfo> infos = la.getActivityList(null, Process.myUserHandle());
        allApps.clear();
        for (LauncherActivityInfo info : infos) {
            if (info.getComponentName().getPackageName().equals(getPackageName())) continue;
            allApps.add(new App(info.getLabel().toString(), info.getComponentName(), info));
        }
        Collections.sort(allApps, (a, b) -> a.label.compareToIgnoreCase(b.label));
        if (adapter != null) adapter.filter(search == null ? "" : search.getText().toString());
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private static final class App {
        final String label;
        final ComponentName component;
        final LauncherActivityInfo info;
        Drawable icon;

        App(String label, ComponentName component, LauncherActivityInfo info) {
            this.label = label;
            this.component = component;
            this.info = info;
        }
    }

    private final class AppAdapter extends BaseAdapter {
        private final List<App> shown = new ArrayList<>();

        void filter(String q) {
            shown.clear();
            String needle = q.trim().toLowerCase(Locale.ROOT);
            for (App a : allApps) {
                if (needle.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(needle)) shown.add(a);
            }
            notifyDataSetChanged();
        }

        @Override public int getCount() { return shown.size(); }
        @Override public App getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            LinearLayout cell;
            ImageView icon;
            TextView label;
            if (convert == null) {
                cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                icon = new ImageView(MainActivity.this);
                cell.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
                label = new TextView(MainActivity.this);
                label.setTextColor(Color.rgb(200, 245, 255));
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(1);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setPadding(dp(2), dp(6), dp(2), 0);
                cell.addView(label, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                cell = (LinearLayout) convert;
                icon = (ImageView) cell.getChildAt(0);
                label = (TextView) cell.getChildAt(1);
            }
            App app = getItem(pos);
            if (app.icon == null) app.icon = app.info.getBadgedIcon(0);
            icon.setImageDrawable(app.icon);
            label.setText(app.label);
            return cell;
        }
    }
}
