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
        Event best = null;
        LocalDate today = now.toLocalDate();
        for (int d = 0; d <= 8; d++) {
            LocalDate day = today.plusDays(d);
            for (ScheduleItem item : items) {
                if (!item.occursOn(day)) continue;
                LocalDateTime itemTime = day.atStartOfDay().plusMinutes(item.minuteOfDay);
                for (int before : WARN_MINUTES) {
                    LocalDateTime t = itemTime.minusMinutes(before);
                    if (t.isAfter(now) && (best == null || t.isBefore(best.at))) {
                        best = new Event(t, Kind.WARNING, item, before);
                    }
                }
            }
            if (checkins) {
                for (int m : CHECKIN_MINUTES) {
                    LocalDateTime t = day.atStartOfDay().plusMinutes(m);
                    if (t.isAfter(now) && (best == null || t.isBefore(best.at))) {
                        best = new Event(t, Kind.CHECKIN, null, 0);
                    }
                }
            }
            if (best != null && best.at.toLocalDate().isBefore(day)) break;
        }
        return best;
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
}
