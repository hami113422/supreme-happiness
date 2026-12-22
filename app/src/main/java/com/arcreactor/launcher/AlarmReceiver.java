package com.arcreactor.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Fires a warning or check-in, then sets the next alarm. Also re-arms after reboot, clock changes and updates. */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Alarms.ACTION_FIRE.equals(intent.getAction())) {
            // Several things can share one minute, so show everything that is due, not just one.
            List<Scheduler.Event> due = Alarms.due(new Store(context),
                    intent.getStringExtra(Alarms.EXTRA_AT), LocalDateTime.now());
            List<Scheduler.Event> warnings = new ArrayList<>();
            for (Scheduler.Event e : due) {
                if (e.kind == Scheduler.Kind.CHECKIN) Notifier.checkin(context);
                else warnings.add(e);
            }
            if (!warnings.isEmpty()) Notifier.warnings(context, warnings);
        }
        Alarms.reschedule(context);
    }
}
