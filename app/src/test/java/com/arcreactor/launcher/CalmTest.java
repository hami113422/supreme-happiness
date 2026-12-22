package com.arcreactor.launcher;

import static org.junit.Assert.*;

import org.junit.Test;

public class CalmTest {

    @Test public void breathingPhasesAreInFourHoldFourOutSix() {
        assertEquals("Breathe in", BreathView.phaseLabel(0));
        assertEquals("Breathe in", BreathView.phaseLabel(3999));
        assertEquals("Hold", BreathView.phaseLabel(4000));
        assertEquals("Hold", BreathView.phaseLabel(7999));
        assertEquals("Breathe out", BreathView.phaseLabel(8000));
        assertEquals("Breathe out", BreathView.phaseLabel(13999));
        assertEquals("Breathe in", BreathView.phaseLabel(14000));
    }

    @Test public void breathSizeGrowsHoldsAndShrinks() {
        assertEquals(0f, BreathView.size(0), 1e-6);
        assertEquals(1f, BreathView.size(4000), 1e-6);
        assertEquals(1f, BreathView.size(7999), 1e-3);
        assertEquals(0.5f, BreathView.size(11000), 1e-6);
        assertEquals(0f, BreathView.size(14000), 1e-6);
    }

    @Test public void warningTextSaysHowLong() {
        assertEquals("In 15 min: Leave", Notifier.warningText("Leave", 15));
        assertEquals("Now: Leave", Notifier.warningText("Leave", 0));
    }
}
