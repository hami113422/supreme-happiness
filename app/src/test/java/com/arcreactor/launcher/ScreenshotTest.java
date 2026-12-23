package com.arcreactor.launcher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;

/** Only runs when -Dshots.dir is set: renders each screen to a PNG for a visual check. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenshotTest {
    private static void shot(Activity a, String name) throws Exception {
        String dir = System.getProperty("shots.dir");
        View v = a.getWindow().getDecorView();
        int w = 1080, h = 2340;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream out = new FileOutputStream(dir + "/" + name + ".png")) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test public void renderAll() throws Exception {
        Assume.assumeTrue(System.getProperty("shots.dir") != null);
        Activity home0 = Robolectric.buildActivity(MainActivity.class).setup().get();
        Routine r = new Routine();
        r.name = "Morning";
        r.hour = 0;
        r.steps.addAll(Arrays.asList("Drink a glass of water", "Brush teeth", "Shower", "Get dressed"));
        r.markDone(0, Ui.today());
        Ui.saveRoutines(home0, new ArrayList<>(Arrays.asList(r)));
        shot(Robolectric.buildActivity(MainActivity.class).setup().get(), "1-home");
        shot(Robolectric.buildActivity(CalmActivity.class).setup().get(), "2-calm");
        shot(Robolectric.buildActivity(RoutinesActivity.class).setup().get(), "3-routines");
        shot(Robolectric.buildActivity(AskJarvisActivity.class).setup().get(), "4-jarvis");
        Ui.saveCheckIns(home0, new ArrayList<>(Arrays.asList(
                new CheckIn(System.currentTimeMillis() - 3600_000, 2, 4, "Loud supermarket"),
                new CheckIn(System.currentTimeMillis() - 86_400_000, 4, 2, ""))));
        shot(Robolectric.buildActivity(CheckInActivity.class).setup().get(), "5-checkin");
    }
}
