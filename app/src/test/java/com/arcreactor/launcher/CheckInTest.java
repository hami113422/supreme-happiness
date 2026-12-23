package com.arcreactor.launcher;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class CheckInTest {
    private static final long DAY = 24L * 60 * 60 * 1000;

    @Test public void roundTrip() {
        List<CheckIn> l = new ArrayList<>();
        l.add(new CheckIn(1000L, 3, 4, "loud shop"));
        List<CheckIn> back = CheckIn.listFromJson(CheckIn.listToJson(l));
        assertEquals(1, back.size());
        assertEquals(1000L, back.get(0).time);
        assertEquals(3, back.get(0).energy);
        assertEquals(4, back.get(0).overload);
        assertEquals("loud shop", back.get(0).note);
    }

    @Test public void addKeepsNewestFirstAndCaps() {
        List<CheckIn> l = new ArrayList<>();
        for (int i = 0; i < 205; i++) CheckIn.add(l, new CheckIn(i, 1, 1, ""));
        assertEquals(CheckIn.MAX, l.size());
        assertEquals(204L, l.get(0).time);
    }

    @Test public void averageOverDays() {
        long now = 100 * DAY;
        List<CheckIn> l = Arrays.asList(
                new CheckIn(now - DAY, 2, 4, ""),
                new CheckIn(now - 2 * DAY, 4, 2, ""),
                new CheckIn(now - 10 * DAY, 5, 5, ""));
        double[] avg = CheckIn.average(l, now, 7);
        assertEquals(3.0, avg[0], 0.001);
        assertEquals(3.0, avg[1], 0.001);
    }

    @Test public void averageEmptyIsNaN() {
        double[] avg = CheckIn.average(new ArrayList<>(), 0, 7);
        assertTrue(Double.isNaN(avg[0]));
    }

    @Test public void fromJsonGarbage() {
        assertTrue(CheckIn.listFromJson(null).isEmpty());
        assertTrue(CheckIn.listFromJson("[[[").isEmpty());
    }
}
