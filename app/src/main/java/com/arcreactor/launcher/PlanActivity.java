package com.arcreactor.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Today's plan. Warnings come 15 and 5 minutes before each item, and at its time. */
public class PlanActivity extends Activity {

    private static final int DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;

    private Store store;
    private List<ScheduleItem> items;
    private LinearLayout list;
    private View banner;
    private TextView hint;
    private TextView warnButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        LinearLayout page = Ui.page(this);
        page.addView(Ui.title(this, "TODAY'S PLAN"));
        banner = Ui.notificationBanner(this);
        page.addView(banner);
        hint = Ui.body(this, "", 14);
        hint.setPadding(0, 0, 0, Ui.dp(this, 10));
        page.addView(hint);
        warnButton = Ui.button(this, "");
        warnButton.setOnClickListener(v -> showWarnPicker());
        LinearLayout.LayoutParams wl = Ui.wide();
        wl.bottomMargin = Ui.dp(this, 14);
        page.addView(warnButton, wl);

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView add = Ui.button(this, "+  ADD TO PLAN");
        add.setOnClickListener(v -> showAddDialog());
        page.addView(add, Ui.wide());
        setContentView(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        items = store.loadSchedule();
        Ui.refreshBanner(this, banner);
        showWarnChoice();
        render();
    }

    private void showWarnChoice() {
        String label = Scheduler.presetLabel(store.warnMinutes());
        hint.setText("You'll get a gentle buzz " + label + " each item, and at its time. "
                + "Long-press an item to delete it.");
        warnButton.setText("WARNINGS: " + label.toUpperCase(java.util.Locale.ROOT));
    }

    private void showWarnPicker() {
        int[][] presets = Scheduler.WARN_PRESETS;
        String[] names = new String[presets.length];
        int checked = -1;
        int[] current = store.warnMinutes();
        for (int i = 0; i < presets.length; i++) {
            names[i] = Scheduler.presetLabel(presets[i]);
            if (java.util.Arrays.equals(presets[i], current)) checked = i;
        }
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("When should warnings come?")
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    store.setWarnMinutes(presets[which]);
                    Alarms.reschedule(this);
                    showWarnChoice();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void render() {
        list.removeAllViews();
        LocalDate today = LocalDate.now();
        List<ScheduleItem> todays = Scheduler.forDay(items, today);
        if (todays.isEmpty()) list.addView(Ui.body(this, "Nothing planned for today yet.", 18));
        for (ScheduleItem i : todays) list.addView(row(i));

        List<ScheduleItem> other = new ArrayList<>();
        for (ScheduleItem i : items) if (!i.occursOn(today)) other.add(i);
        if (!other.isEmpty()) {
            TextView h = Ui.title(this, "OTHER DAYS");
            h.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 8));
            list.addView(h);
            other.sort((a, b) -> Integer.compare(a.minuteOfDay, b.minuteOfDay));
            for (ScheduleItem i : other) list.addView(row(i));
        }
    }

    private TextView row(ScheduleItem item) {
        TextView t = Ui.body(this, item.timeText() + "   " + item.label + "\n" + item.repeat.label, 20);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        t.setBackground(Ui.outline(this, 18));
        LinearLayout.LayoutParams lp = Ui.wide();
        lp.bottomMargin = Ui.dp(this, 10);
        t.setLayoutParams(lp);
        t.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this, DIALOG_THEME)
                    .setMessage("Delete \"" + item.label + "\"?")
                    .setPositiveButton("Delete", (d, w) -> {
                        items.remove(item);
                        save();
                    })
                    .setNegativeButton("Keep", null)
                    .show();
            return true;
        });
        return t;
    }

    private void showAddDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText label = new EditText(this);
        label.setHint("What is it? (e.g. Leave for work)");
        label.setSingleLine(true);
        box.addView(label);

        TimePicker time = new TimePicker(this);
        time.setIs24HourView(DateFormat.is24HourFormat(this));
        box.addView(time);

        Spinner repeat = new Spinner(this);
        String[] names = new String[ScheduleItem.Repeat.values().length];
        for (int i = 0; i < names.length; i++) names[i] = ScheduleItem.Repeat.values()[i].label;
        repeat.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        box.addView(repeat);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Add to plan")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> {
                    String text = label.getText().toString().trim();
                    if (text.isEmpty()) text = "Next thing";
                    ScheduleItem.Repeat r = ScheduleItem.Repeat.values()[repeat.getSelectedItemPosition()];
                    items.add(new ScheduleItem(text, time.getHour() * 60 + time.getMinute(), r,
                            r == ScheduleItem.Repeat.TODAY_ONLY ? LocalDate.now() : null));
                    save();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void save() {
        store.saveSchedule(items);
        Alarms.reschedule(this);
        render();
    }
}
