package com.arcreactor.launcher;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Energy check-ins (1 = drained .. 5 = full) and the 7-day summary. No Android code. */
public final class EnergyLog {

    public static final class Entry {
        public final LocalDateTime at;
        public final int level;

        public Entry(LocalDateTime at, int level) {
            this.at = at;
            this.level = level;
        }
    }

    private EnergyLog() {}

    /** Index 0 is six days ago, index 6 is today. NaN marks a day with no check-ins. */
    public static double[] weekAverages(List<Entry> entries, LocalDate today) {
        double[] sum = new double[7];
        int[] count = new int[7];
        for (Entry e : entries) {
            long ago = ChronoUnit.DAYS.between(e.at.toLocalDate(), today);
            if (ago < 0 || ago > 6) continue;
            int i = 6 - (int) ago;
            sum[i] += e.level;
            count[i]++;
        }
        double[] avg = new double[7];
        for (int i = 0; i < 7; i++) avg[i] = count[i] == 0 ? Double.NaN : sum[i] / count[i];
        return avg;
    }

    /** Keeps only the last 30 days so storage never grows without limit. */
    public static List<Entry> trim(List<Entry> entries, LocalDate today) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) {
            if (ChronoUnit.DAYS.between(e.at.toLocalDate(), today) <= 30) out.add(e);
        }
        return out;
    }

    public static List<Entry> fromJson(String json) {
        List<Entry> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Entry(LocalDateTime.parse(o.getString("at")), o.getInt("level")));
            }
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return out;
    }

    public static String toJson(List<Entry> entries) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : entries) {
                JSONObject o = new JSONObject();
                o.put("at", e.at.toString());
                o.put("level", e.level);
                a.put(o);
            }
        } catch (JSONException ex) {
            throw new IllegalStateException(ex);
        }
        return a.toString();
    }
}
