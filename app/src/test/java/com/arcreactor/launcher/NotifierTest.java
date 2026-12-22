package com.arcreactor.launcher;

import static org.junit.Assert.*;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NotifierTest {

    @Test public void fiveMinuteWarningStillBuzzesWhenFifteenMinuteOneIsShowing() {
        Context c = RuntimeEnvironment.getApplication();
        Notifier.warning(c, "Leave", 15);
        Notifier.warning(c, "Leave", 5);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        Notification n = nm.getActiveNotifications()[0].getNotification();
        assertEquals(0, n.flags & Notification.FLAG_ONLY_ALERT_ONCE);
        assertEquals("In 5 min: Leave", n.extras.getString(Notification.EXTRA_TITLE));
    }
}
