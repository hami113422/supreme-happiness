package com.arcreactor.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One energy / overload check-in. Both scales run 1 (low) to 5 (high). */
public final class CheckIn {
    public static final int MAX = 200;
    private static final long DAY = 24L * 60 * 60 * 1000;

    public final long time;
    public final int energy;
    public final int overload;
    public final String note;

    public CheckIn(long time, int energy, int overload, String note) {
        this.time = time;
        this.energy = energy;
        this.overload = overload;
        this.note = note == null ? "" : note;
    }

    /** Adds newest first and keeps at most MAX entries. */
    public static void add(List<CheckIn> list, CheckIn c) {
        list.add(0, c);
        while (list.size() > MAX) list.remove(list.size() - 1);
    }

    /** Average {energy, overload} over the last {@code days} days; NaN when there are none. */
    public static double[] average(List<CheckIn> list, long now, int days) {
        long from = now - days * DAY;
        double e = 0, o = 0;
        int n = 0;
        for (CheckIn c : list) {
            if (c.time < from || c.time > now) continue;
            e += c.energy;
            o += c.overload;
            n++;
        }
        return n == 0 ? new double[]{Double.NaN, Double.NaN} : new double[]{e / n, o / n};
    }

    public static List<CheckIn> listFromJson(String json) {
        List<CheckIn> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new CheckIn(o.getLong("t"), o.getInt("e"), o.getInt("o"), o.optString("n", "")));
            }
        } catch (Exception e) {
            out.clear();
        }
        return out;
    }

    public static String listToJson(List<CheckIn> list) {
        JSONArray arr = new JSONArray();
        try {
            for (CheckIn c : list) {
                JSONObject o = new JSONObject();
                o.put("t", c.time);
                o.put("e", c.energy);
                o.put("o", c.overload);
                o.put("n", c.note);
                arr.put(o);
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return arr.toString();
    }
}
