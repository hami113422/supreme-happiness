package com.arcreactor.launcher;

import static org.junit.Assert.*;

import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.Locale;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** What TalkBack (Android's screen reader) and other languages get. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AccessibilityTest {

    private final Locale before = Locale.getDefault();

    @After public void restoreLocale() { Locale.setDefault(before); }

    @Test public void hudButtonsAreAnnouncedAsButtons() {
        TextView b = Ui.button(RuntimeEnvironment.getApplication(), "CALM");
        AccessibilityNodeInfo info = b.createAccessibilityNodeInfo();
        assertEquals("android.widget.Button", info.getClassName().toString());
    }

    @Test public void reactorHasASpokenLabel() {
        MainActivity a = Robolectric.setupActivity(MainActivity.class);
        ReactorView r = ClickThroughTest.first(a.getWindow().getDecorView(), ReactorView.class);
        assertNotNull(r.getContentDescription());
        assertTrue(r.getContentDescription().toString().contains("apps"));
    }

    @Test public void breathingWordIsReadOutWhenItChanges() {
        CalmActivity a = Robolectric.setupActivity(CalmActivity.class);
        View phase = ClickThroughTest.one(a.getWindow().getDecorView(), "Breathe in");
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, phase.getAccessibilityLiveRegion());
    }

    @Test public void energyChartDescribesEachDay() {
        EnergyActivity.WeekView w = new EnergyActivity.WeekView(RuntimeEnvironment.getApplication());
        double[] avg = {3, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, 4.5};
        w.setData(avg, LocalDate.of(2026, 12, 21)); // a Monday
        String said = w.getContentDescription().toString();
        assertTrue(said, said.contains("Tuesday 3.0"));
        assertTrue(said, said.contains("Wednesday no check-in"));
        assertTrue(said, said.contains("Monday 4.5"));
    }

    @Test public void hudTextUppercasesTheSameInEveryLanguage() {
        Locale.setDefault(new Locale("tr", "TR"));
        assertEquals("FRIDAY", ReactorView.hudCase("friday"));
    }
}
