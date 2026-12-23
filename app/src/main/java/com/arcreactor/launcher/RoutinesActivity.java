package com.arcreactor.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Make and follow routines: a list of steps, optionally with a daily start time and reminder. */
public class RoutinesActivity extends Activity {

    private LinearLayout list;
    private List<Routine> routines;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = Ui.screen(this, "Routines");
        TextView intro = Ui.text(this, "Tap a step when it's done. Ticks clear at midnight, so each day starts fresh. "
                + "The home screen shows the step you're on.", 14);
        intro.setTextColor(Ui.DIM);
        col.addView(intro);
        col.addView(Ui.button(this, "+ NEW ROUTINE", v -> edit(-1)), Ui.fullWidth(this, 16));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, Ui.fullWidth(this, 8));
    }

    @Override
    protected void onResume() {
        super.onResume();
        routines = Ui.loadRoutines(this);
        render();
    }

    private void save() {
        Ui.saveRoutines(this, routines);
        ReminderReceiver.scheduleAll(this);
        render();
    }

    private void render() {
        list.removeAllViews();
        String today = Ui.today();
        if (routines.isEmpty()) {
            TextView t = Ui.text(this, "No routines yet. Try a morning one: wake up, water, teeth, shower, dress, breakfast.", 15);
            t.setTextColor(Ui.DIM);
            t.setPadding(0, Ui.dp(this, 20), 0, 0);
            list.addView(t);
        }
        for (int i = 0; i < routines.size(); i++) {
            final int idx = i;
            Routine r = routines.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 14);
            card.setPadding(p, p, p, p);
            card.setBackground(Ui.outline(this, Ui.PANEL, Color.argb(120, 79, 227, 255), 16));

            TextView name = Ui.text(this, r.name + (r.isTimed() ? "   \u2022 " + Ui.hhmm(r.hour, r.minute) : "   \u2022 any time"), 18);
            name.setTextColor(Ui.CYAN);
            card.addView(name);

            int current = r.currentStep(today);
            for (int s = 0; s < r.steps.size(); s++) {
                final int step = s;
                boolean done = r.done.contains(s);
                TextView st = Ui.text(this, (done ? "\u2611  " : "\u2610  ") + r.steps.get(s), 16);
                st.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
                if (done) st.setTextColor(Ui.DIM);
                if (s == current) st.setText("\u25B6  " + r.steps.get(s));
                st.setOnClickListener(v -> {
                    if (r.done.contains(step)) r.done.remove(step); else r.markDone(step, Ui.today());
                    save();
                });
                card.addView(st);
            }
            if (current < 0 && !r.steps.isEmpty()) {
                TextView all = Ui.text(this, "All done for today. Nice work.", 14);
                all.setTextColor(Ui.CYAN);
                all.setPadding(0, Ui.dp(this, 8), 0, 0);
                card.addView(all);
            }

            LinearLayout row = new LinearLayout(this);
            row.addView(Ui.button(this, "EDIT", v -> edit(idx)), Ui.weighted(this, 4));
            row.addView(Ui.button(this, "RESET", v -> { r.resetToday(Ui.today()); save(); }), Ui.weighted(this, 4));
            row.addView(Ui.button(this, "DELETE", v -> confirmDelete(idx)), Ui.weighted(this, 4));
            card.addView(row, Ui.fullWidth(this, 12));
            list.addView(card, Ui.fullWidth(this, 14));
        }
    }

    private void confirmDelete(int idx) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage("Delete \"" + routines.get(idx).name + "\"?")
                .setPositiveButton("Delete", (d, w) -> { routines.remove(idx); save(); })
                .setNegativeButton("Keep", null)
                .show();
    }

    private void edit(int idx) {
        Routine r = idx >= 0 ? routines.get(idx) : new Routine();
        final int[] time = {r.hour, r.minute};

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        form.setPadding(p, p, p, 0);
        EditText name = Ui.input(this, "Name, e.g. Morning", false);
        name.setText(r.name);
        form.addView(name);
        EditText steps = Ui.input(this, "Steps, one per line", true);
        steps.setMinLines(5);
        steps.setText(TextUtils.join("\n", r.steps));
        form.addView(steps, Ui.fullWidth(this, 10));
        TextView timeBtn = Ui.button(this, timeLabel(time), null);
        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, android.R.style.Theme_Material_Dialog_Alert,
                (tp, h, m) -> { time[0] = h; time[1] = m; timeBtn.setText(timeLabel(time)); },
                time[0] < 0 ? 7 : time[0], time[1], android.text.format.DateFormat.is24HourFormat(this)).show());
        form.addView(timeBtn, Ui.fullWidth(this, 10));
        TextView anyTime = Ui.button(this, "NO START TIME", v -> { time[0] = -1; timeBtn.setText(timeLabel(time)); });
        form.addView(anyTime, Ui.fullWidth(this, 8));

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(idx >= 0 ? "Edit routine" : "New routine")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String n = name.getText().toString().trim();
                    List<String> s = new ArrayList<>();
                    for (String line : steps.getText().toString().split("\n")) if (!line.trim().isEmpty()) s.add(line.trim());
                    if (n.isEmpty()) n = "Routine";
                    boolean changedSteps = !s.equals(r.steps);
                    r.name = n;
                    r.hour = time[0];
                    r.minute = time[1];
                    r.steps.clear();
                    r.steps.addAll(s);
                    if (changedSteps) r.resetToday(Ui.today());
                    if (idx < 0) routines.add(r);
                    if (r.isTimed()) askNotificationPermission();
                    save();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static String timeLabel(int[] t) {
        return t[0] < 0 ? "START TIME: NONE (TAP TO SET)" : "START TIME: " + Ui.hhmm(t[0], t[1]) + " (REMINDER)";
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }
}
