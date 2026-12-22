package com.arcreactor.launcher;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/** Opens each screen with sample data and saves a picture of it to app/build/screens. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenshotTest {

    @Before public void seed() {
        Store store = new Store(RuntimeEnvironment.getApplication());
        int now = LocalDateTime.now().getHour() * 60 + LocalDateTime.now().getMinute();
        int later = Math.min(now + 25, 23 * 60 + 59);
        store.saveSchedule(Arrays.asList(
                new ScheduleItem("Leave for appointment", later, ScheduleItem.Repeat.TODAY_ONLY, LocalDate.now()),
                new ScheduleItem("Take medication", 8 * 60, ScheduleItem.Repeat.EVERY_DAY, null),
                new ScheduleItem("Team meeting", 23 * 60 + 59, ScheduleItem.Repeat.WEEKDAYS, null),
                new ScheduleItem("Quiet time", 15 * 60, ScheduleItem.Repeat.WEEKENDS, null)));
        List<EnergyLog.Entry> log = new ArrayList<>();
        int[] levels = {3, 2, 4, 1, 3, 4, 2};
        for (int i = 0; i < 7; i++) {
            if (i == 2) continue; // one empty day
            log.add(new EnergyLog.Entry(LocalDate.now().minusDays(6 - i).atTime(10, 0), levels[i]));
        }
        store.saveEnergy(log);
    }

    private static File shoot(Activity a, String name) throws Exception {
        ShadowLooper.idleMainLooper();
        View root = a.getWindow().getDecorView();
        Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        File dir = new File("build/screens");
        dir.mkdirs();
        File f = new File(dir, name + ".png");
        try (FileOutputStream out = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return f;
    }

    @Test public void home() throws Exception {
        assertTrue(shoot(Robolectric.setupActivity(MainActivity.class), "1-home").length() > 0);
    }

    @Test public void calm() throws Exception {
        assertTrue(shoot(Robolectric.setupActivity(CalmActivity.class), "2-calm").length() > 0);
    }

    @Test public void plan() throws Exception {
        assertTrue(shoot(Robolectric.setupActivity(PlanActivity.class), "3-plan").length() > 0);
    }

    @Test public void scripts() throws Exception {
        assertTrue(shoot(Robolectric.setupActivity(ScriptsActivity.class), "4-scripts").length() > 0);
    }

    @Test public void energy() throws Exception {
        assertTrue(shoot(Robolectric.setupActivity(EnergyActivity.class), "5-energy").length() > 0);
    }

    @Test public void planWithNotificationsOff() throws Exception {
        android.app.NotificationManager nm = RuntimeEnvironment.getApplication()
                .getSystemService(android.app.NotificationManager.class);
        org.robolectric.Shadows.shadowOf(nm).setNotificationsEnabled(false);
        assertTrue(shoot(Robolectric.setupActivity(PlanActivity.class), "6-plan-notifications-off").length() > 0);
    }
}
