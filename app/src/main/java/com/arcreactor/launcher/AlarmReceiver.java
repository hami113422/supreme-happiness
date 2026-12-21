package com.arcreactor.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires a warning or check-in, then sets the next alarm. Also re-arms after reboot, clock changes and updates. */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Alarms.ACTION_FIRE.equals(intent.getAction())) {
            String kind = intent.getStringExtra(Alarms.EXTRA_KIND);
            if (Scheduler.Kind.CHECKIN.name().equals(kind)) {
                Notifier.checkin(context);
            } else {
                Notifier.warning(context, intent.getStringExtra(Alarms.EXTRA_LABEL),
                        intent.getIntExtra(Alarms.EXTRA_BEFORE, 0));
            }
        }
        Alarms.reschedule(context);
    }
}
