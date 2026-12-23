package com.arcreactor.launcher;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;
import java.util.List;

/**
 * Daily routine reminders. Each timed routine gets an inexact alarm (no special permission needed);
 * when it fires we post a quiet notification and set the next day's alarm. Also re-arms after reboot.
 */
public class ReminderReceiver extends BroadcastReceiver {
    static final String ACTION_REMIND = "com.arcreactor.launcher.REMIND";
    private static final String EXTRA_INDEX = "index";
    private static final String CHANNEL = "routines";
    private static final int MAX_SLOTS = 64;

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ACTION_REMIND.equals(intent.getAction())) {
            int i = intent.getIntExtra(EXTRA_INDEX, -1);
            List<Routine> all = Ui.loadRoutines(c);
            if (i >= 0 && i < all.size()) notify(c, i, all.get(i));
        }
        scheduleAll(c);
    }

    private static void notify(Context c, int index, Routine r) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Routine reminders",
                NotificationManager.IMPORTANCE_DEFAULT);
        ch.setSound(null, null); // quiet: no surprise sounds
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);

        String first = r.steps.isEmpty() ? "Open it to see your steps." : "First step: " + r.steps.get(0);
        PendingIntent open = PendingIntent.getActivity(c, index,
                new Intent(c, RoutinesActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Time for: " + r.name)
                .setContentText(first)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(1000 + index, n);
        } catch (SecurityException ignored) {
            // Notifications not allowed; the home screen strip still shows the routine.
        }
    }

    /** Cancels all routine alarms and sets one for the next start of each timed routine. */
    static void scheduleAll(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for (int i = 0; i < MAX_SLOTS; i++) am.cancel(pending(c, i));
        List<Routine> all = Ui.loadRoutines(c);
        for (int i = 0; i < all.size() && i < MAX_SLOTS; i++) {
            Routine r = all.get(i);
            if (!r.isTimed()) continue;
            Calendar next = Calendar.getInstance();
            next.set(Calendar.HOUR_OF_DAY, r.hour);
            next.set(Calendar.MINUTE, r.minute);
            next.set(Calendar.SECOND, 0);
            next.set(Calendar.MILLISECOND, 0);
            if (next.getTimeInMillis() <= System.currentTimeMillis() + 30_000) next.add(Calendar.DAY_OF_MONTH, 1);
            // Within a 5 minute window: battery-friendly and needs no exact-alarm permission.
            am.setWindow(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), 5 * 60_000, pending(c, i));
        }
    }

    private static PendingIntent pending(Context c, int i) {
        Intent it = new Intent(c, ReminderReceiver.class).setAction(ACTION_REMIND).putExtra(EXTRA_INDEX, i);
        return PendingIntent.getBroadcast(c, i, it, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
