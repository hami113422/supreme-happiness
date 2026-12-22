package com.arcreactor.launcher;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Works out what happens next: schedule warnings and energy check-ins. No Android code. */
public final class Scheduler {

    public enum Kind { WARNING, CHECKIN }

    /** Warnings go off this many minutes before each item (0 = at the time itself). */
    public static final int[] WARN_MINUTES = {15, 5, 0};
    /** Energy check-ins at 10:00, 14:00 and 19:00. */
    public static final int[] CHECKIN_MINUTES = {600, 840, 1140};
    /** Warning choices offered on the Plan screen. Each ends with 0: a buzz at the time itself. */
    public static final int[][] WARN_PRESETS = {{30, 10, 0}, {15, 5, 0}, {10, 2, 0}, {5, 0}};

    public static final class Event {
        public final LocalDateTime at;
        public final Kind kind;
        public final ScheduleItem item;
        public final int minutesBefore;

        public Event(LocalDateTime at, Kind kind, ScheduleItem item, int minutesBefore) {
            this.at = at;
            this.kind = kind;
            this.item = item;
            this.minutesBefore = minutesBefore;
        }
    }

    private Scheduler() {}

    /** The earliest event strictly after {@code now}, looking up to 8 days ahead; null if none. */
    public static Event next(List<ScheduleItem> items, boolean checkins, LocalDateTime now) {
        return next(items, WARN_MINUTES, checkins ? CHECKIN_MINUTES : new int[0], now);
    }

    /** Same, with the user's own warning and check-in times (empty check-ins = off). */
    public static Event next(List<ScheduleItem> items, int[] warnMinutes, int[] checkinMinutes, LocalDateTime now) {
        Event best = null;
        LocalDate today = now.toLocalDate();
        for (int d = 0; d <= 8; d++) {
            LocalDate day = today.plusDays(d);
            for (ScheduleItem item : items) {
                if (!item.occursOn(day)) continue;
                LocalDateTime itemTime = day.atStartOfDay().plusMinutes(item.minuteOfDay);
                for (int before : warnMinutes) {
                    LocalDateTime t = itemTime.minusMinutes(before);
                    if (t.isAfter(now) && (best == null || t.isBefore(best.at))) {
                        best = new Event(t, Kind.WARNING, item, before);
                    }
                }
            }
            for (int m : checkinMinutes) {
                LocalDateTime t = day.atStartOfDay().plusMinutes(m);
                if (t.isAfter(now) && (best == null || t.isBefore(best.at))) {
                    best = new Event(t, Kind.CHECKIN, null, 0);
                }
            }
            if (best != null && best.at.toLocalDate().isBefore(day)) break;
        }
        return best;
    }

    /**
     * Everything that falls after {@code after}, up to and including {@code upTo}, in time order.
     * Things that land on the same minute are all returned. An item with several warnings in the
     * window appears once, with its latest one, and check-ins appear at most once.
     */
    public static List<Event> due(List<ScheduleItem> items, int[] warnMinutes, int[] checkinMinutes,
                                  LocalDateTime after, LocalDateTime upTo) {
        List<Event> out = new ArrayList<>();
        LocalDate last = upTo.toLocalDate().plusDays(1); // early warnings can belong to tomorrow's items
        for (LocalDate day = after.toLocalDate(); !day.isAfter(last); day = day.plusDays(1)) {
            for (ScheduleItem item : items) {
                if (!item.occursOn(day)) continue;
                Event latest = null;
                for (int before : warnMinutes) {
                    LocalDateTime t = day.atStartOfDay().plusMinutes(item.minuteOfDay - before);
                    if (t.isAfter(after) && !t.isAfter(upTo) && (latest == null || t.isAfter(latest.at))) {
                        latest = new Event(t, Kind.WARNING, item, before);
                    }
                }
                if (latest != null) out.add(latest);
            }
            for (int m : checkinMinutes) {
                LocalDateTime t = day.atStartOfDay().plusMinutes(m);
                if (t.isAfter(after) && !t.isAfter(upTo)) {
                    out.removeIf(e -> e.kind == Kind.CHECKIN);
                    out.add(new Event(t, Kind.CHECKIN, null, 0));
                }
            }
        }
        out.sort((a, b) -> a.at.compareTo(b.at));
        return out;
    }

    /** Items that happen on {@code day}, sorted by time. */
    public static List<ScheduleItem> forDay(List<ScheduleItem> items, LocalDate day) {
        List<ScheduleItem> out = new ArrayList<>();
        for (ScheduleItem i : items) if (i.occursOn(day)) out.add(i);
        out.sort((a, b) -> Integer.compare(a.minuteOfDay, b.minuteOfDay));
        return out;
    }

    /** The first item today at or after the current minute; null if none is left. */
    public static ScheduleItem nextItemToday(List<ScheduleItem> items, LocalDateTime now) {
        int minute = now.getHour() * 60 + now.getMinute();
        for (ScheduleItem i : forDay(items, now.toLocalDate())) {
            if (i.minuteOfDay >= minute) return i;
        }
        return null;
    }

    /** The home screen's "NEXT" line, e.g. "NEXT 11:00 LEAVE · IN 25 MIN". */
    public static String nextLine(List<ScheduleItem> items, LocalDateTime now) {
        ScheduleItem next = nextItemToday(items, now);
        if (next == null) return "NOTHING ELSE PLANNED TODAY";
        int mins = next.minuteOfDay - (now.getHour() * 60 + now.getMinute());
        String when = mins == 0 ? "NOW"
                : mins < 60 ? "IN " + mins + " MIN"
                : mins % 60 == 0 ? "IN " + mins / 60 + " H"
                : "IN " + mins / 60 + " H " + mins % 60 + " MIN";
        return "NEXT " + next.timeText() + " " + next.label.toUpperCase(java.util.Locale.ROOT) + " \u00b7 " + when;
    }

    /** "15 & 5 min before" for {15, 5, 0}; "5 min before" for {5, 0}. */
    public static String presetLabel(int[] preset) {
        StringBuilder b = new StringBuilder();
        for (int m : preset) {
            if (m == 0) continue;
            if (b.length() > 0) b.append(" & ");
            b.append(m);
        }
        return b + " min before";
    }

    /** Reads "600,840,1140"; anything unreadable gives {@code fallback}. */
    public static int[] parseMinutes(String text, int[] fallback) {
        if (text == null || text.isEmpty()) return fallback;
        try {
            String[] parts = text.split(",");
            int[] out = new int[parts.length];
            for (int i = 0; i < parts.length; i++) out[i] = Integer.parseInt(parts[i].trim());
            return out;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String joinMinutes(int[] minutes) {
        StringBuilder b = new StringBuilder();
        for (int m : minutes) {
            if (b.length() > 0) b.append(',');
            b.append(m);
        }
        return b.toString();
    }
}
