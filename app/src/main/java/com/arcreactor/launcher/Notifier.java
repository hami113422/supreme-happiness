package com.arcreactor.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.List;

/** Gentle notifications: default importance, one short buzz, never repeated. */
public final class Notifier {

    private static final String PLAN = "plan";
    private static final String ENERGY = "energy";
    private static final int ID_PLAN = 100;
    private static final int ID_ENERGY = 200;

    private Notifier() {}

    static String warningText(String label, int minutesBefore) {
        return minutesBefore == 0 ? "Now: " + label : "In " + minutesBefore + " min: " + label;
    }

    public static void warning(Context context, String label, int minutesBefore) {
        post(context, PLAN, "Schedule warnings", ID_PLAN, warningText(label, minutesBefore),
                "Coming up in your plan", PlanActivity.class);
    }

    /** One notification for everything due now, so nothing hides anything else. */
    static void warnings(Context context, List<Scheduler.Event> due) {
        if (due.size() == 1) {
            warning(context, due.get(0).item.label, due.get(0).minutesBefore);
            return;
        }
        StringBuilder lines = new StringBuilder();
        for (Scheduler.Event e : due) {
            if (lines.length() > 0) lines.append('\n');
            lines.append(warningText(e.item.label, e.minutesBefore));
        }
        post(context, PLAN, "Schedule warnings", ID_PLAN, due.size() + " things in your plan",
                lines.toString(), PlanActivity.class);
    }

    public static void checkin(Context context) {
        post(context, ENERGY, "Energy check-ins", ID_ENERGY, "How's your energy?",
                "Tap to check in.", EnergyActivity.class);
    }

    private static void post(Context context, String channelId, String channelName, int id,
                             String title, String text, Class<?> target) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(channelId) == null) {
            NotificationChannel ch = new NotificationChannel(channelId, channelName,
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.enableVibration(true);
            ch.setVibrationPattern(new long[]{0, 200});
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(context, id,
                new Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_reactor_fg)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(id, n);
        } catch (SecurityException ignored) {
            // Notifications not allowed: nothing to show, nothing to crash.
        }
    }
}
