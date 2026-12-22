package com.arcreactor.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Everything the Calm & Plan tools save. All of it stays on the phone. */
public final class Store {

    static final List<String> DEFAULT_SCRIPTS = Arrays.asList(
            "I need a few minutes of quiet.",
            "Can you write that down for me?",
            "I'm finding this too loud. Can we move somewhere quieter?",
            "Please give me a moment to think before I answer.",
            "I don't understand. Can you say it another way?",
            "I'm feeling overloaded and need to leave for a bit.");

    private final SharedPreferences prefs;

    public Store(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("calm", Context.MODE_PRIVATE);
    }

    /** The schedule, with "Today only" items from earlier days removed. */
    public List<ScheduleItem> loadSchedule() {
        List<ScheduleItem> all = ScheduleItem.listFromJson(prefs.getString("schedule", null));
        List<ScheduleItem> kept = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (ScheduleItem i : all) {
            if (i.repeat != ScheduleItem.Repeat.TODAY_ONLY || !i.onlyOn.isBefore(today)) kept.add(i);
        }
        return kept;
    }

    public void saveSchedule(List<ScheduleItem> items) {
        prefs.edit().putString("schedule", ScheduleItem.listToJson(items)).apply();
    }

    public List<EnergyLog.Entry> loadEnergy() {
        return EnergyLog.fromJson(prefs.getString("energy", null));
    }

    public void saveEnergy(List<EnergyLog.Entry> entries) {
        prefs.edit().putString("energy", EnergyLog.toJson(EnergyLog.trim(entries, LocalDate.now()))).apply();
    }

    public List<String> loadScripts() {
        String json = prefs.getString("scripts", null);
        if (json == null) return new ArrayList<>(DEFAULT_SCRIPTS);
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception e) {
            return new ArrayList<>(DEFAULT_SCRIPTS);
        }
        return out;
    }

    public void saveScripts(List<String> scripts) {
        prefs.edit().putString("scripts", new JSONArray(scripts).toString()).apply();
    }

    public boolean checkinsOn() { return prefs.getBoolean("checkins", true); }

    public void setCheckins(boolean on) { prefs.edit().putBoolean("checkins", on).apply(); }

    /** How long before each item the warnings come, e.g. {15, 5, 0}. */
    public int[] warnMinutes() {
        return Scheduler.parseMinutes(prefs.getString("warn", null), Scheduler.WARN_MINUTES.clone());
    }

    public void setWarnMinutes(int[] minutes) {
        prefs.edit().putString("warn", Scheduler.joinMinutes(minutes)).apply();
    }

    /** Check-in times as minutes after midnight, earliest first. */
    public int[] checkinMinutes() {
        return Scheduler.parseMinutes(prefs.getString("checkinTimes", null), Scheduler.CHECKIN_MINUTES.clone());
    }

    public void setCheckinMinutes(int[] minutes) {
        int[] sorted = minutes.clone();
        java.util.Arrays.sort(sorted);
        prefs.edit().putString("checkinTimes", Scheduler.joinMinutes(sorted)).apply();
    }

    public boolean askedForNotifications() { return prefs.getBoolean("askedNotif", false); }

    public void setAskedForNotifications() { prefs.edit().putBoolean("askedNotif", true).apply(); }
}
