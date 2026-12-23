package com.arcreactor.launcher;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Opens every screen on the JVM and presses its buttons, to catch crashes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class ScreensSmokeTest {

    private static TextView find(View root, String text) {
        if (root instanceof TextView && ((TextView) root).getText().toString().contains(text)) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = find(g.getChildAt(i), text);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static List<EditText> edits(View root, List<EditText> out) {
        if (root instanceof EditText) out.add((EditText) root);
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) edits(g.getChildAt(i), out);
        }
        return out;
    }

    private static View content(Activity a) { return a.findViewById(android.R.id.content); }

    private static void click(Activity a, String label) {
        TextView t = find(content(a), label);
        assertNotNull("no view with text " + label, t);
        assertTrue(t.performClick());
    }

    @Test public void homeShowsHelperBarAndOpensEachScreen() {
        Activity home = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNotNull(find(content(home), "No routine yet"));
        Object[][] buttons = {{"CALM", CalmActivity.class}, {"ROUTINE", RoutinesActivity.class},
                {"JARVIS", AskJarvisActivity.class}, {"CHECK-IN", CheckInActivity.class}};
        for (Object[] b : buttons) {
            click(home, (String) b[0]);
            Intent next = Shadows.shadowOf(home).getNextStartedActivity();
            assertEquals(((Class<?>) b[1]).getName(), next.getComponent().getClassName());
        }
    }

    @Test public void homeStripTicksOffSteps() {
        Application app = RuntimeEnvironment.getApplication();
        Routine r = new Routine();
        r.name = "Morning";
        r.steps.addAll(Arrays.asList("Water", "Teeth"));
        Ui.saveRoutines(app, new ArrayList<>(Arrays.asList(r)));

        Activity home = Robolectric.buildActivity(MainActivity.class).setup().get();
        TextView strip = find(content(home), "MORNING 1/2");
        assertNotNull(strip);
        assertTrue(strip.getText().toString().contains("Water"));
        strip.performClick();
        assertTrue(strip.getText().toString().contains("MORNING 2/2"));
        strip.performClick();
        assertEquals(-1, Ui.loadRoutines(app).get(0).currentStep(Ui.today()));
    }

    @Test public void calmSwitchesToGroundingAndBack() {
        Activity a = Robolectric.buildActivity(CalmActivity.class).setup().get();
        click(a, "GROUNDING");
        assertNotNull(find(content(a), "things you can SEE"));
        for (int i = 0; i < 5; i++) click(a, "NEXT");
        click(a, "BACK TO BREATHING");
        assertNotNull(find(content(a), "GROUNDING"));
        click(a, "I'M OK");
        assertTrue(a.isFinishing());
    }

    @Test public void routinesCreateTickAndDelete() {
        Activity a = Robolectric.buildActivity(RoutinesActivity.class).setup().get();
        click(a, "+ NEW ROUTINE");
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        List<EditText> fields = edits(d.getWindow().getDecorView(), new ArrayList<>());
        fields.get(0).setText("Evening");
        fields.get(1).setText("Dishes\n\nPyjamas\n");
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        List<Routine> saved = Ui.loadRoutines(a);
        assertEquals(1, saved.size());
        assertEquals(Arrays.asList("Dishes", "Pyjamas"), saved.get(0).steps);

        click(a, "Dishes");
        assertEquals(1, Ui.loadRoutines(a).get(0).currentStep(Ui.today()));

        click(a, "DELETE");
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(Ui.loadRoutines(a).isEmpty());
    }

    @Test public void askJarvisShowsHelpWhenServerIsDown() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Ui.prefs(app).edit().putString(Ui.KEY_JARVIS_URL, "http://127.0.0.1:1").apply(); // nothing listens here
        Activity a = Robolectric.buildActivity(AskJarvisActivity.class).setup().get();
        EditText input = edits(content(a), new ArrayList<>()).get(0);
        input.setText("They said 'fine.' Are they upset?");
        click(a, "SEND");
        TextView err = null;
        for (int i = 0; i < 100 && err == null; i++) {
            Thread.sleep(50);
            ShadowLooper.idleMainLooper();
            err = find(content(a), "Can't reach Jarvis");
        }
        assertNotNull("expected the can't-reach message", err);
        assertTrue(err.getText().toString().contains("jarvis serve"));
        assertNotNull(find(content(a), "SEND"));
    }

    @Test public void askJarvisSettingsSaveNormalisedUrl() {
        Activity a = Robolectric.buildActivity(AskJarvisActivity.class).setup().get();
        click(a, "SETTINGS");
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        List<EditText> f = edits(d.getWindow().getDecorView(), new ArrayList<>());
        f.get(0).setText("192.168.1.20:8000/");
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("http://192.168.1.20:8000", Ui.prefs(a).getString(Ui.KEY_JARVIS_URL, ""));
    }

    @Test public void checkInSavesAndOffersCalmWhenOverloaded() {
        Activity a = Robolectric.buildActivity(CheckInActivity.class).setup().get();
        click(a, "SAVE"); // nothing picked: should not save
        assertTrue(Ui.loadCheckIns(a).isEmpty());
        click(a, "Low");
        click(a, "Too much");
        click(a, "SAVE");
        List<CheckIn> all = Ui.loadCheckIns(a);
        assertEquals(1, all.size());
        assertEquals(2, all.get(0).energy);
        assertEquals(5, all.get(0).overload);
        AlertDialog d = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(d);
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(CalmActivity.class.getName(),
                Shadows.shadowOf(a).getNextStartedActivity().getComponent().getClassName());
        assertNotNull(find(content(a), "Last 7 days"));
    }
}
