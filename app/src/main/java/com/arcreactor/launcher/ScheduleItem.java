package com.arcreactor.launcher;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** One thing in the user's day: a time, a label and when it repeats. */
public final class ScheduleItem {

    public enum Repeat {
        TODAY_ONLY("Today only"), EVERY_DAY("Every day"), WEEKDAYS("Weekdays"), WEEKENDS("Weekends");

        public final String label;
        Repeat(String label) { this.label = label; }
    }

    public final String label;
    public final int minuteOfDay;
    public final Repeat repeat;
    /** The date of a TODAY_ONLY item; null otherwise. */
    public final LocalDate onlyOn;

    public ScheduleItem(String label, int minuteOfDay, Repeat repeat, LocalDate onlyOn) {
        this.label = label;
        this.minuteOfDay = minuteOfDay;
        this.repeat = repeat;
        this.onlyOn = onlyOn;
    }

    public boolean occursOn(LocalDate d) {
        boolean weekend = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
        switch (repeat) {
            case TODAY_ONLY: return d.equals(onlyOn);
            case WEEKDAYS: return !weekend;
            case WEEKENDS: return weekend;
            default: return true;
        }
    }

    /** Same contents. Lists are reloaded from storage, so the same item is often a new object. */
    @Override public boolean equals(Object other) {
        if (!(other instanceof ScheduleItem)) return false;
        ScheduleItem o = (ScheduleItem) other;
        return minuteOfDay == o.minuteOfDay && repeat == o.repeat && label.equals(o.label)
                && Objects.equals(onlyOn, o.onlyOn);
    }

    @Override public int hashCode() { return Objects.hash(label, minuteOfDay, repeat, onlyOn); }

    public String timeText() {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("label", label);
        o.put("minute", minuteOfDay);
        o.put("repeat", repeat.name());
        if (onlyOn != null) o.put("onlyOn", onlyOn.toString());
        return o;
    }

    public static List<ScheduleItem> listFromJson(String json) {
        List<ScheduleItem> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String only = o.optString("onlyOn", "");
                out.add(new ScheduleItem(o.getString("label"), o.getInt("minute"),
                        Repeat.valueOf(o.getString("repeat")), only.isEmpty() ? null : LocalDate.parse(only)));
            }
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return out;
    }

    public static String listToJson(List<ScheduleItem> items) {
        JSONArray a = new JSONArray();
        try {
            for (ScheduleItem i : items) a.put(i.toJson());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return a.toString();
    }
}
