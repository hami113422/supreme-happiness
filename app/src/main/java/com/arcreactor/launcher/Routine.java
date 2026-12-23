package com.arcreactor.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A named list of steps, optionally starting at a time of day. Ticked-off steps reset each day. */
public final class Routine {
    public String name = "";
    /** Start hour 0-23, or -1 for "any time". */
    public int hour = -1;
    public int minute = 0;
    public final List<String> steps = new ArrayList<>();
    final Set<Integer> done = new HashSet<>();
    String doneDay = "";

    public boolean isTimed() { return hour >= 0; }

    public int startMinutes() { return hour * 60 + minute; }

    private void rollDay(String today) {
        if (!today.equals(doneDay)) { done.clear(); doneDay = today; }
    }

    /** Index of the first step not yet done today, or -1 when there is none left. */
    public int currentStep(String today) {
        rollDay(today);
        for (int i = 0; i < steps.size(); i++) if (!done.contains(i)) return i;
        return -1;
    }

    public void markDone(int i, String today) {
        rollDay(today);
        if (i >= 0 && i < steps.size()) done.add(i);
    }

    public void resetToday(String today) {
        rollDay(today);
        done.clear();
    }

    /**
     * The routine to show on the home screen: the timed one that started most recently and is
     * not finished; otherwise the first unfinished "any time" routine; otherwise null.
     */
    public static Routine active(List<Routine> all, String today, int nowMinutes) {
        Routine best = null;
        for (Routine r : all) {
            if (!r.isTimed() || r.startMinutes() > nowMinutes || r.currentStep(today) < 0) continue;
            if (best == null || r.startMinutes() > best.startMinutes()) best = r;
        }
        if (best != null) return best;
        for (Routine r : all) if (!r.isTimed() && r.currentStep(today) >= 0) return r;
        return null;
    }

    public static List<Routine> listFromJson(String json) {
        List<Routine> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Routine r = new Routine();
                r.name = o.optString("name", "");
                r.hour = o.optInt("hour", -1);
                r.minute = o.optInt("minute", 0);
                JSONArray s = o.optJSONArray("steps");
                if (s != null) for (int j = 0; j < s.length(); j++) r.steps.add(s.getString(j));
                JSONArray d = o.optJSONArray("done");
                if (d != null) for (int j = 0; j < d.length(); j++) r.done.add(d.getInt(j));
                r.doneDay = o.optString("doneDay", "");
                out.add(r);
            }
        } catch (Exception e) {
            out.clear();
        }
        return out;
    }

    public static String listToJson(List<Routine> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Routine r : list) {
                JSONObject o = new JSONObject();
                o.put("name", r.name);
                o.put("hour", r.hour);
                o.put("minute", r.minute);
                JSONArray s = new JSONArray();
                for (String step : r.steps) s.put(step);
                o.put("steps", s);
                JSONArray d = new JSONArray();
                for (int i : r.done) d.put(i);
                o.put("done", d);
                o.put("doneDay", r.doneDay);
                arr.put(o);
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return arr.toString();
    }
}
