package com.arcreactor.launcher;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class RoutineTest {
    private static Routine r(String name, int h, int m, String... steps) {
        Routine r = new Routine();
        r.name = name; r.hour = h; r.minute = m;
        r.steps.addAll(Arrays.asList(steps));
        return r;
    }

    @Test public void roundTrip() {
        Routine a = r("Morning", 7, 30, "Teeth", "Dress");
        a.markDone(0, "2026-12-23");
        List<Routine> back = Routine.listFromJson(Routine.listToJson(Collections.singletonList(a)));
        assertEquals(1, back.size());
        Routine b = back.get(0);
        assertEquals("Morning", b.name);
        assertEquals(7, b.hour); assertEquals(30, b.minute);
        assertEquals(Arrays.asList("Teeth", "Dress"), b.steps);
        assertEquals(1, b.currentStep("2026-12-23"));
    }

    @Test public void fromJsonGarbage() {
        assertTrue(Routine.listFromJson(null).isEmpty());
        assertTrue(Routine.listFromJson("").isEmpty());
        assertTrue(Routine.listFromJson("{not json").isEmpty());
    }

    @Test public void progressesAndResetsNextDay() {
        Routine a = r("M", -1, 0, "A", "B");
        assertEquals(0, a.currentStep("d1"));
        a.markDone(0, "d1");
        assertEquals(1, a.currentStep("d1"));
        assertEquals(0, a.currentStep("d2"));
    }

    @Test public void allDone() {
        Routine a = r("M", -1, 0, "A");
        a.markDone(0, "d1");
        assertEquals(-1, a.currentStep("d1"));
    }

    @Test public void emptyRoutine() {
        assertEquals(-1, r("M", -1, 0).currentStep("d1"));
    }

    @Test public void activePicksLatestStartedUnfinished() {
        Routine six = r("Six", 6, 0, "x");
        Routine seven = r("Seven", 7, 0, "y");
        Routine eight = r("Eight", 20, 0, "z");
        List<Routine> all = Arrays.asList(six, seven, eight);
        assertSame(seven, Routine.active(all, "d", 7 * 60 + 30));
        seven.markDone(0, "d");
        assertSame(six, Routine.active(all, "d", 7 * 60 + 30));
    }

    @Test public void activeFallsBackToUntimed() {
        Routine later = r("Eve", 20, 0, "z");
        Routine any = r("Any", -1, 0, "q");
        assertSame(any, Routine.active(Arrays.asList(later, any), "d", 60));
        assertNull(Routine.active(Collections.singletonList(later), "d", 60));
    }
}
