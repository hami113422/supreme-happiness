package com.arcreactor.launcher;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.NotificationManager;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BannerTest {

    private static void setNotifications(boolean on) {
        NotificationManager nm = RuntimeEnvironment.getApplication().getSystemService(NotificationManager.class);
        shadowOf(nm).setNotificationsEnabled(on);
    }

    @Test public void bannerShowsWhenNotificationsAreOff() {
        setNotifications(false);
        Activity a = Robolectric.setupActivity(PlanActivity.class);
        View banner = Ui.notificationBanner(a);
        Ui.refreshBanner(a, banner);
        assertEquals(View.VISIBLE, banner.getVisibility());
    }

    @Test public void bannerHiddenWhenNotificationsAreOn() {
        setNotifications(true);
        Activity a = Robolectric.setupActivity(PlanActivity.class);
        View banner = Ui.notificationBanner(a);
        Ui.refreshBanner(a, banner);
        assertEquals(View.GONE, banner.getVisibility());
    }
}
