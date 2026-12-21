package com.arcreactor.launcher;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.time.LocalDateTime;
import java.time.ZoneId;

/** Keeps exactly one alarm set: the next warning or check-in. */
public final class Alarms {

    static final String ACTION_FIRE = "com.arcreactor.launcher.FIRE";
    static final String EXTRA_KIND = "kind";
    static final String EXTRA_LABEL = "label";
    static final String EXTRA_BEFORE = "before";

    private Alarms() {}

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
        intent.putExtra(EXTRA_KIND, next.kind.name());
        intent.putExtra(EXTRA_LABEL, next.item == null ? "" : next.item.label);
        intent.putExtra(EXTRA_BEFORE, next.minutesBefore);
        PendingIntent pi = PendingIntent.getBroadcast(context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long when = next.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        boolean exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms();
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }
}
