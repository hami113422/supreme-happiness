package com.arcreactor.launcher;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.TimePicker;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

/** Opens each screen and presses its buttons the way a person would. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ClickThroughTest {

    /** Every view under {@code root} that shows exactly {@code text}. */
    static List<View> find(View root, String text) {
        List<View> out = new ArrayList<>();
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) out.add(root);
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(find(g.getChildAt(i), text));
        }
        return out;
    }

    static View one(View root, String text) {
        List<View> v = find(root, text);
        assertEquals("views showing \"" + text + "\"", 1, v.size());
        return v.get(0);
    }

    static <T extends View> T first(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                T t = first(g.getChildAt(i), type);
                if (t != null) return t;
            }
        }
        return null;
    }

    @Test public void homeButtonsOpenTheirScreens() {
        MainActivity a = Robolectric.setupActivity(MainActivity.class);
        View root = a.getWindow().getDecorView();
        String[] names = {"CALM", "PLAN", "SCRIPTS", "ENERGY"};
        Class<?>[] screens = {CalmActivity.class, PlanActivity.class, ScriptsActivity.class, EnergyActivity.class};
        for (int i = 0; i < names.length; i++) {
            one(root, names[i]).performClick();
            Intent started = shadowOf(a).getNextStartedActivity();
            assertEquals(names[i], screens[i].getName(), started.getComponent().getClassName());
        }
    }

    @Test public void tappingTheReactorWithTalkBackOpensTheAppDrawer() {
        MainActivity a = Robolectric.setupActivity(MainActivity.class);
        ReactorView reactor = first(a.getWindow().getDecorView(), ReactorView.class);
        assertTrue(reactor.performClick());
        ShadowLooper.idleMainLooper();
        View drawer = (View) first(a.getWindow().getDecorView(), android.widget.GridView.class).getParent();
        assertEquals(View.VISIBLE, drawer.getVisibility());
    }

    @Test public void longPressingTheReactorWithTalkBackOpensHomeAppSettings() {
        MainActivity a = Robolectric.setupActivity(MainActivity.class);
        ReactorView reactor = first(a.getWindow().getDecorView(), ReactorView.class);
        assertTrue(reactor.performLongClick());
        Intent started = shadowOf(a).getNextStartedActivity();
        assertNotNull("long-press opened nothing", started);
        assertEquals(android.provider.Settings.ACTION_HOME_SETTINGS, started.getAction());
    }

    @Test public void calmGroundingWalksAllStepsThenCloses() {
        CalmActivity a = Robolectric.setupActivity(CalmActivity.class);
        View root = a.getWindow().getDecorView();
        one(root, "GROUND ME").performClick();
        for (int i = 0; i < CalmActivity.GROUNDING.length - 1; i++) {
            one(root, CalmActivity.GROUNDING[i]);
            one(root, "NEXT").performClick();
        }
        one(root, "Well done.");
        one(root, "CLOSE").performClick();
        assertTrue(a.isFinishing());
    }

    @Test public void addingAPlanItemSavesItAndSetsAnAlarm() {
        PlanActivity a = Robolectric.setupActivity(PlanActivity.class);
        one(a.getWindow().getDecorView(), "+  ADD TO PLAN").performClick();
        AlertDialog d = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        View dv = d.getWindow().getDecorView();
        first(dv, EditText.class).setText("Leave for bus");
        TimePicker tp = first(dv, TimePicker.class);
        tp.setHour(23);
        tp.setMinute(58);
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper(); // Android runs a dialog's button a moment later

        List<ScheduleItem> saved = new Store(a).loadSchedule();
        assertEquals(1, saved.size());
        assertEquals("Leave for bus", saved.get(0).label);
        assertEquals(23 * 60 + 58, saved.get(0).minuteOfDay);
        assertFalse(find(a.getWindow().getDecorView(), "23:58   Leave for bus\nToday only").isEmpty());
        android.app.AlarmManager am = RuntimeEnvironment.getApplication().getSystemService(android.app.AlarmManager.class);
        assertNotNull(shadowOf(am).getNextScheduledAlarm());
    }

    @Test public void energyTapSavesACheckIn() {
        EnergyActivity a = Robolectric.setupActivity(EnergyActivity.class);
        one(a.getWindow().getDecorView(), "4").performClick();
        List<EnergyLog.Entry> log = new Store(a).loadEnergy();
        assertEquals(1, log.size());
        assertEquals(4, log.get(0).level);
    }

    @Test public void newScriptCardIsSavedAndShown() {
        ScriptsActivity a = Robolectric.setupActivity(ScriptsActivity.class);
        one(a.getWindow().getDecorView(), "+  NEW CARD").performClick();
        AlertDialog d = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        first(d.getWindow().getDecorView(), EditText.class).setText("Please text me instead of calling.");
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(new Store(a).loadScripts().contains("Please text me instead of calling."));
        one(a.getWindow().getDecorView(), "Please text me instead of calling.").performClick();
        one(a.getWindow().getDecorView(), "SPEAK");
    }

    // Robolectric can't stand in for the Quick Settings panel, so this checks what the tile opens.
    @Test public void calmTileOpensTheCalmScreen() {
        Intent i = CalmTileService.calmIntent(RuntimeEnvironment.getApplication());
        assertEquals(CalmActivity.class.getName(), i.getComponent().getClassName());
        assertTrue((i.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }
}
