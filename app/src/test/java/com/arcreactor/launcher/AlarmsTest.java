package com.arcreactor.launcher;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.service.notification.StatusBarNotification;

import com.arcreactor.launcher.ScheduleItem.Repeat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmsTest {

    private final Context context = RuntimeEnvironment.getApplication();
    private final NotificationManager nm = context.getSystemService(NotificationManager.class);
    private Store store;

    @Before public void setUp() {
        store = new Store(context);
        store.setCheckins(false);
    }

    private static ScheduleItem at(String label, LocalDateTime t) {
        return new ScheduleItem(label, t.getHour() * 60 + t.getMinute(), Repeat.EVERY_DAY, null);
    }

    private void fire(LocalDateTime at) {
        new AlarmReceiver().onReceive(context, new Intent(context, AlarmReceiver.class)
                .setAction(Alarms.ACTION_FIRE).putExtra(Alarms.EXTRA_AT, at.toString()));
    }

    @Test public void twoItemsAtTheSameTimeAreBothShown() {
        LocalDateTime t = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        store.saveSchedule(Arrays.asList(at("Meds", t), at("Leave", t)));
        fire(t);
        StatusBarNotification[] shown = nm.getActiveNotifications();
        assertEquals(1, shown.length);
        assertEquals("Now: Meds\nNow: Leave",
                shown[0].getNotification().extras.getCharSequence(Notification.EXTRA_TEXT).toString());
    }

    @Test public void warningAndCheckinAtTheSameTimeAreBothShown() {
        LocalDateTime t = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        store.saveSchedule(Collections.singletonList(at("Leave", t)));
        store.setCheckins(true);
        store.setCheckinMinutes(new int[]{t.getHour() * 60 + t.getMinute()});
        fire(t);
        assertEquals(2, nm.getActiveNotifications().length);
    }

    @Test public void restartSetsTheNextAlarmAgain() {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        store.saveSchedule(Collections.singletonList(at("Leave", LocalDateTime.now().plusHours(2))));
        assertNull(shadowOf(am).getNextScheduledAlarm());
        new AlarmReceiver().onReceive(context, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNotNull(shadowOf(am).getNextScheduledAlarm());
        assertEquals(0, nm.getActiveNotifications().length);
    }

    @Test public void repeatedHourUsesTheSecondPassOnceTheFirstIsOver() {
        // New York, 2026-11-01: 01:00-02:00 happens twice, first at UTC-4 and then at UTC-5.
        ZoneId ny = ZoneId.of("America/New_York");
        LocalDateTime at = LocalDateTime.of(2026, 11, 1, 1, 40);
        Instant firstPass = Instant.parse("2026-11-01T05:40:00Z");
        Instant secondPass = Instant.parse("2026-11-01T06:40:00Z");
        assertEquals(firstPass.toEpochMilli(), Alarms.triggerMillis(at, ny, firstPass.minusSeconds(60)));
        assertEquals(secondPass.toEpochMilli(), Alarms.triggerMillis(at, ny, firstPass.plusSeconds(1500)));
    }
}
