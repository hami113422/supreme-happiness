package com.arcreactor.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** Tap 1 (drained) to 5 (full). Shows the last 7 days as bars. */
public class EnergyActivity extends Activity {

    private Store store;
    private WeekView week;
    private View banner;
    private LinearLayout times;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        LinearLayout page = Ui.page(this);
        banner = Ui.notificationBanner(this);
        page.addView(banner);
        page.addView(Ui.title(this, "HOW'S YOUR ENERGY?"));

        LinearLayout row = new LinearLayout(this);
        for (int level = 1; level <= 5; level++) {
            final int l = level;
            TextView b = Ui.button(this, String.valueOf(level));
            b.setTextSize(26);
            b.setOnClickListener(v -> save(l));
            LinearLayout.LayoutParams lp = Ui.weighted(1);
            if (level < 5) lp.setMarginEnd(Ui.dp(this, 8));
            row.addView(b, lp);
        }
        page.addView(row, Ui.wide());

        LinearLayout labels = new LinearLayout(this);
        TextView drained = Ui.body(this, "1 = drained", 14);
        TextView full = Ui.body(this, "5 = full", 14);
        full.setGravity(Gravity.END);
        labels.addView(drained, Ui.weighted(1));
        labels.addView(full, Ui.weighted(1));
        labels.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 28));
        page.addView(labels, Ui.wide());

        page.addView(Ui.title(this, "LAST 7 DAYS"));
        week = new WeekView(this);
        page.addView(week, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 200)));
        page.addView(Ui.gap(this, 24));

        Switch reminders = new Switch(this);
        reminders.setText("Remind me to check in");
        reminders.setTextColor(Ui.TEXT);
        reminders.setTextSize(16);
        reminders.setChecked(store.checkinsOn());
        reminders.setOnCheckedChangeListener((v, on) -> {
            store.setCheckins(on);
            Alarms.reschedule(this);
        });
        page.addView(reminders, Ui.wide());

        TextView timesHint = Ui.body(this, "Tap a time to change it.", 14);
        timesHint.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 8));
        page.addView(timesHint);
        times = new LinearLayout(this);
        page.addView(times, Ui.wide());
        renderTimes();
        setContentView(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.refreshBanner(this, banner);
        refresh(); // the day may have changed since the screen was last open
    }

    private void renderTimes() {
        times.removeAllViews();
        int[] minutes = store.checkinMinutes();
        for (int i = 0; i < minutes.length; i++) {
            final int index = i;
            TextView b = Ui.button(this, Ui.clock(minutes[i]));
            b.setTextSize(18);
            b.setOnClickListener(v -> editTime(index));
            LinearLayout.LayoutParams lp = Ui.weighted(1);
            if (i < minutes.length - 1) lp.setMarginEnd(Ui.dp(this, 8));
            times.addView(b, lp);
        }
    }

    private void editTime(int index) {
        int[] minutes = store.checkinMinutes();
        new android.app.TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert, (v, h, m) -> {
            minutes[index] = h * 60 + m;
            store.setCheckinMinutes(minutes);
            Alarms.reschedule(this);
            renderTimes();
        }, minutes[index] / 60, minutes[index] % 60,
                android.text.format.DateFormat.is24HourFormat(this)).show();
    }

    private void save(int level) {
        List<EnergyLog.Entry> log = store.loadEnergy();
        log.add(new EnergyLog.Entry(LocalDateTime.now().withNano(0), level));
        store.saveEnergy(log);
        Toast.makeText(this, "Saved. Thank you.", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void refresh() {
        week.setData(EnergyLog.weekAverages(store.loadEnergy(), LocalDate.now()), LocalDate.now());
    }

    /** Seven bars, oldest on the left, today on the right. Empty days show a faint stub. */
    static final class WeekView extends View {
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double[] avg = new double[7];
        private LocalDate today = LocalDate.now();

        WeekView(Context c) {
            super(c);
            label.setColor(Ui.TEXT);
            label.setTextAlign(Paint.Align.CENTER);
            label.setTypeface(Typeface.MONOSPACE);
            label.setTextSize(Ui.dp(c, 12));
        }

        void setData(double[] avg, LocalDate today) {
            this.avg = avg;
            this.today = today;
            StringBuilder said = new StringBuilder("Energy, last 7 days: ");
            for (int i = 0; i < 7; i++) {
                if (i > 0) said.append(", ");
                said.append(today.minusDays(6 - i).getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
                said.append(Double.isNaN(avg[i]) ? " no check-in" : String.format(Locale.ROOT, " %.1f", avg[i]));
            }
            setContentDescription(said);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth() / 7f;
            float labelH = label.getTextSize() * 2.2f;
            float maxH = getHeight() - labelH * 2;
            for (int i = 0; i < 7; i++) {
                float cx = w * i + w / 2f;
                float bottom = getHeight() - labelH;
                LocalDate d = today.minusDays(6 - i);
                c.drawText(d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        cx, getHeight() - label.getTextSize() * 0.5f, label);
                boolean empty = Double.isNaN(avg[i]);
                float h = empty ? Ui.dp(getContext(), 3) : (float) (maxH * avg[i] / 5.0);
                bar.setColor(empty ? Ui.CYAN_DIM : Ui.CYAN);
                bar.setAlpha(empty ? 60 : 230);
                c.drawRoundRect(cx - w * 0.3f, bottom - h, cx + w * 0.3f, bottom, 8, 8, bar);
                if (!empty) {
                    c.drawText(String.format(Locale.ROOT, "%.1f", avg[i]), cx, bottom - h - label.getTextSize() * 0.5f, label);
                }
            }
        }
    }
}
