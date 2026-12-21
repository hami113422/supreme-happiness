package com.arcreactor.launcher;

import static org.junit.Assert.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class EnergyLogTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    private static EnergyLog.Entry e(int daysAgo, int hour, int level) {
        return new EnergyLog.Entry(TODAY.minusDays(daysAgo).atTime(hour, 0), level);
    }

    @Test public void averagesEachDayWithTodayLast() {
        List<EnergyLog.Entry> log = Arrays.asList(e(0, 10, 2), e(0, 14, 4), e(6, 10, 5));
        double[] avg = EnergyLog.weekAverages(log, TODAY);
        assertEquals(7, avg.length);
        assertEquals(3.0, avg[6], 1e-9);
        assertEquals(5.0, avg[0], 1e-9);
    }

    @Test public void daysWithoutEntriesAreNaN() {
        double[] avg = EnergyLog.weekAverages(Arrays.asList(e(0, 10, 3)), TODAY);
        assertTrue(Double.isNaN(avg[3]));
    }

    @Test public void entriesOlderThanSixDaysAreIgnored() {
        double[] avg = EnergyLog.weekAverages(Arrays.asList(e(7, 10, 1)), TODAY);
        for (double d : avg) assertTrue(Double.isNaN(d));
    }

    @Test public void jsonRoundTrip() {
        List<EnergyLog.Entry> in = Arrays.asList(e(1, 10, 2), e(0, 19, 5));
        List<EnergyLog.Entry> out = EnergyLog.fromJson(EnergyLog.toJson(in));
        assertEquals(2, out.size());
        assertEquals(LocalDateTime.of(2026, 12, 20, 10, 0), out.get(0).at);
        assertEquals(5, out.get(1).level);
    }

    @Test public void corruptJsonLoadsEmpty() {
        assertTrue(EnergyLog.fromJson("{oops").isEmpty());
        assertTrue(EnergyLog.fromJson(null).isEmpty());
    }

    @Test public void trimKeepsLastThirtyDays() {
        List<EnergyLog.Entry> out = EnergyLog.trim(Arrays.asList(e(31, 10, 1), e(29, 10, 2)), TODAY);
        assertEquals(1, out.size());
        assertEquals(2, out.get(0).level);
    }
}
