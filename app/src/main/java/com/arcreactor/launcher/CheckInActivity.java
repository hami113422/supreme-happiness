package com.arcreactor.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Quick energy / overload check-in, kept only on the phone, with a 7-day average. */
public class CheckInActivity extends Activity {

    private static final String[] ENERGY = {"Empty", "Low", "OK", "Good", "Full"};
    private static final String[] OVERLOAD = {"Calm", "A bit", "Some", "A lot", "Too much"};

    private int energy = 0, overload = 0;
    private TextView[] eButtons = new TextView[5], oButtons = new TextView[5];
    private EditText note;
    private LinearLayout history;
    private TextView summary;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = Ui.screen(this, "Check-in");
        col.addView(Ui.label(this, "Energy right now"));
        col.addView(scale(eButtons, ENERGY, true));
        col.addView(Ui.label(this, "How overloaded do you feel?"));
        col.addView(scale(oButtons, OVERLOAD, false));
        col.addView(Ui.label(this, "Note (optional)"));
        note = Ui.input(this, "What's going on? e.g. loud office, slept badly", true);
        note.setMinLines(2);
        col.addView(note);
        col.addView(Ui.button(this, "SAVE", v -> save()), Ui.fullWidth(this, 14));

        summary = Ui.text(this, "", 15);
        summary.setPadding(0, Ui.dp(this, 20), 0, 0);
        col.addView(summary);
        col.addView(Ui.label(this, "Recent"));
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        col.addView(history);
        render();
    }

    private LinearLayout scale(TextView[] holder, String[] names, boolean isEnergy) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < 5; i++) {
            final int value = i + 1;
            TextView t = Ui.button(this, (i + 1) + "\n" + names[i], v -> {
                if (isEnergy) energy = value; else overload = value;
                highlight();
            });
            t.setTextSize(12);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
            t.setMaxLines(2);
            t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            holder[i] = t;
            row.addView(t, Ui.weighted(this, 3));
        }
        return row;
    }

    private void highlight() {
        for (int i = 0; i < 5; i++) {
            eButtons[i].setAlpha(energy == i + 1 ? 1f : 0.4f);
            oButtons[i].setAlpha(overload == i + 1 ? 1f : 0.4f);
        }
    }

    private void save() {
        if (energy == 0 || overload == 0) {
            Toast.makeText(this, "Pick a number for both energy and overload.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<CheckIn> all = Ui.loadCheckIns(this);
        CheckIn.add(all, new CheckIn(System.currentTimeMillis(), energy, overload, note.getText().toString().trim()));
        Ui.saveCheckIns(this, all);
        int o = overload;
        energy = overload = 0;
        note.setText("");
        render();
        if (o >= 4) {
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setMessage("That sounds like a lot. Want a few minutes of calm breathing?")
                    .setPositiveButton("Calm mode", (d, w) -> startActivity(new Intent(this, CalmActivity.class)))
                    .setNegativeButton("Not now", null)
                    .show();
        } else {
            Toast.makeText(this, "Saved.", Toast.LENGTH_SHORT).show();
        }
    }

    private void render() {
        highlight();
        List<CheckIn> all = Ui.loadCheckIns(this);
        double[] avg = CheckIn.average(all, System.currentTimeMillis(), 7);
        summary.setText(Double.isNaN(avg[0]) ? "No check-ins in the last 7 days yet."
                : String.format(Locale.US, "Last 7 days: energy %.1f / 5, overload %.1f / 5", avg[0], avg[1]));
        history.removeAllViews();
        int shown = 0;
        for (CheckIn c : all) {
            if (shown++ >= 30) break;
            String when = DateFormat.format("EEE d MMM, HH:mm", new Date(c.time)).toString();
            String line = when + "   E " + c.energy + "  O " + c.overload + (c.note.isEmpty() ? "" : "\n" + c.note);
            TextView t = Ui.text(this, line, 14);
            t.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            if (c.overload >= 4) t.setTextColor(Color.rgb(255, 200, 170));
            history.addView(t);
        }
    }
}
