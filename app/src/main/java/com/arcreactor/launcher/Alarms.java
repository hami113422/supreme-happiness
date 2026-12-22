package com.arcreactor.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;

/** Keeps exactly one alarm set: the next warning or check-in. */
public final class Alarms {

    static final String ACTION_FIRE = "com.arcreactor.launcher.FIRE";
    /** The local time the alarm was set for, as ISO text. */
    static final String EXTRA_AT = "at";
    /** Reminders later than this are dropped: "In 15 min" is wrong by then. */
    static final int MAX_LATE_MINUTES = 60;

    private Alarms() {}

    /** Everything to show for an alarm set for {@code at} that is being handled at {@code now}. */
    static List<Scheduler.Event> due(Store store, String at, LocalDateTime now) {
        if (at == null) return Collections.emptyList();
        LocalDateTime after = LocalDateTime.parse(at).minusNanos(1);
        LocalDateTime oldest = now.minusMinutes(MAX_LATE_MINUTES);
        return Scheduler.due(store.loadSchedule(), store.warnMinutes(),
                store.checkinsOn() ? store.checkinMinutes() : new int[0],
                after.isBefore(oldest) ? oldest : after, now);
    }

    /**
     * When the clocks go back, an hour happens twice. If the first pass is already over, this uses
     * the second, so the alarm is never set in the past (where it would go off again and again).
     */
    static long triggerMillis(LocalDateTime at, ZoneId zone, Instant now) {
        ZonedDateTime z = at.atZone(zone);
        if (z.toInstant().isBefore(now)) z = z.withLaterOffsetAtOverlap();
        return z.toInstant().toEpochMilli();
    }

    public static void reschedule(Context context) {
        Store store = new Store(context);
        Scheduler.Event next = Scheduler.next(store.loadSchedule(), store.warnMinutes(),
                store.checkinsOn() ? store.checkinMinutes() : new int[0], LocalDateTime.now());

        Intent intent = new Intent(context, AlarmReceiver.class).setAction(ACTION_FIRE);
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (next == null) {
            PendingIntent old = PendingIntent.getBroadcast(context, 1, intent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (old != null) am.cancel(old);
            return;
        }
        intent.putExtra(EXTRA_AT, next.at.toString());
        PendingIntent pi = PendingIntent.getBroadcast(context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long when = triggerMillis(next.at, ZoneId.systemDefault(), Instant.now());
        boolean exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms();
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }
}
