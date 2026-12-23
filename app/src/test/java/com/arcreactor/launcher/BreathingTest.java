package com.arcreactor.launcher;

import static org.junit.Assert.*;
import org.junit.Test;

public class BreathingTest {
    @Test public void phases() {
        assertEquals(Breathing.IN, Breathing.phase(0f));
        assertEquals(Breathing.HOLD, Breathing.phase(4.5f));
        assertEquals(Breathing.OUT, Breathing.phase(9f));
        assertEquals(Breathing.IN, Breathing.phase(14.1f));
    }
    @Test public void scale() {
        assertEquals(0f, Breathing.scale(0f), 0.01f);
        assertEquals(1f, Breathing.scale(4f), 0.01f);
        assertEquals(1f, Breathing.scale(6f), 0.01f);
        assertEquals(0f, Breathing.scale(13.99f), 0.01f);
    }
    @Test public void secondsLeft() {
        assertEquals(3, Breathing.secondsLeft(1.2f));
        assertEquals(6, Breathing.secondsLeft(8f));
    }
    @Test public void labels() {
        assertEquals("Breathe in", Breathing.label(Breathing.IN));
        assertEquals("Hold", Breathing.label(Breathing.HOLD));
        assertEquals("Breathe out", Breathing.label(Breathing.OUT));
    }
}
