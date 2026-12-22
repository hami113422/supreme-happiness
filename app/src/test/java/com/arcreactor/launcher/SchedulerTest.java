package com.arcreactor.launcher;

import static org.junit.Assert.*;

import com.arcreactor.launcher.ScheduleItem.Repeat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class SchedulerTest {

    // 2026-12-21 is a Monday.
    private static final LocalDate MON = LocalDate.of(2026, 12, 21);
    private static final LocalDate SAT = LocalDate.of(2026, 12, 26);

    private static ScheduleItem item(String label, int h, int m, Repeat r) {
        return new ScheduleItem(label, h * 60 + m, r, r == Repeat.TODAY_ONLY ? MON : null);
    }

    private static LocalDateTime at(LocalDate d, int h, int m) { return d.atTime(h, m); }

    @Test public void weekdaysOccurOnMondayNotSaturday() {
        ScheduleItem i = item("Work", 9, 0, Repeat.WEEKDAYS);
        assertTrue(i.occursOn(MON));
        assertFalse(i.occursOn(SAT));
    }

    @Test public void weekendsOccurOnSaturdayNotMonday() {
        ScheduleItem i = item("Rest", 9, 0, Repeat.WEEKENDS);
        assertTrue(i.occursOn(SAT));
        assertFalse(i.occursOn(MON));
    }

    @Test public void todayOnlyOccursOnlyOnItsDate() {
        ScheduleItem i = item("Dentist", 9, 0, Repeat.TODAY_ONLY);
        assertTrue(i.occursOn(MON));
        assertFalse(i.occursOn(MON.plusDays(1)));
    }

    @Test public void jsonRoundTripKeepsEveryField() {
        List<ScheduleItem> in = Arrays.asList(item("Dentist", 9, 30, Repeat.TODAY_ONLY),
                item("Lunch", 12, 0, Repeat.EVERY_DAY));
        List<ScheduleItem> out = ScheduleItem.listFromJson(ScheduleItem.listToJson(in));
        assertEquals(2, out.size());
        assertEquals("Dentist", out.get(0).label);
        assertEquals(570, out.get(0).minuteOfDay);
        assertEquals(Repeat.TODAY_ONLY, out.get(0).repeat);
        assertEquals(MON, out.get(0).onlyOn);
        assertEquals(Repeat.EVERY_DAY, out.get(1).repeat);
        assertNull(out.get(1).onlyOn);
    }

    @Test public void corruptJsonLoadsAsEmptyList() {
        assertTrue(ScheduleItem.listFromJson("garbage{").isEmpty());
        assertTrue(ScheduleItem.listFromJson("").isEmpty());
        assertTrue(ScheduleItem.listFromJson(null).isEmpty());
    }

    @Test public void firstWarningIsFifteenMinutesBefore() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 10, 0));
        assertEquals(at(MON, 10, 45), e.at);
        assertEquals(Scheduler.Kind.WARNING, e.kind);
        assertEquals(15, e.minutesBefore);
        assertEquals("Leave", e.item.label);
    }

    @Test public void afterFifteenMinuteWarningComesFiveMinuteWarning() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 10, 50));
        assertEquals(at(MON, 10, 55), e.at);
        assertEquals(5, e.minutesBefore);
    }

    @Test public void atTimeWarningHasZeroMinutesBefore() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 10, 56));
        assertEquals(at(MON, 11, 0), e.at);
        assertEquals(0, e.minutesBefore);
    }

    @Test public void eventExactlyAtNowIsNotReturnedAgain() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 10, 45));
        assertEquals(at(MON, 10, 55), e.at);
    }

    @Test public void passedTodayOnlyItemNeverFires() {
        List<ScheduleItem> items = Collections.singletonList(item("Dentist", 9, 0, Repeat.TODAY_ONLY));
        assertNull(Scheduler.next(items, false, at(MON, 10, 0)));
    }

    @Test public void itemAddedLateOnlyGetsRemainingWarnings() {
        List<ScheduleItem> items = Collections.singletonList(item("Call", 10, 8, Repeat.TODAY_ONLY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 10, 0));
        assertEquals(at(MON, 10, 3), e.at);
        assertEquals(5, e.minutesBefore);
    }

    @Test public void midnightRolloverGivesFiveMinuteWarningTomorrow() {
        List<ScheduleItem> items = Collections.singletonList(item("Meds", 0, 10, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 23, 58));
        assertEquals(at(MON.plusDays(1), 0, 5), e.at);
        assertEquals(5, e.minutesBefore);
    }

    @Test public void fifteenMinuteWarningCanFallOnPreviousDay() {
        List<ScheduleItem> items = Collections.singletonList(item("Meds", 0, 10, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, false, at(MON, 23, 0));
        assertEquals(at(MON, 23, 55), e.at);
        assertEquals(15, e.minutesBefore);
    }

    @Test public void checkinAtTenWhenEnabledAndNoItems() {
        Scheduler.Event e = Scheduler.next(new ArrayList<>(), true, at(MON, 8, 0));
        assertEquals(at(MON, 10, 0), e.at);
        assertEquals(Scheduler.Kind.CHECKIN, e.kind);
    }

    @Test public void noCheckinWhenDisabled() {
        assertNull(Scheduler.next(new ArrayList<>(), false, at(MON, 8, 0)));
    }

    @Test public void forDaySortsByTimeAndFiltersByRepeat() {
        List<ScheduleItem> items = Arrays.asList(item("B", 14, 0, Repeat.EVERY_DAY),
                item("A", 9, 0, Repeat.WEEKDAYS), item("W", 10, 0, Repeat.WEEKENDS));
        List<ScheduleItem> day = Scheduler.forDay(items, MON);
        assertEquals(2, day.size());
        assertEquals("A", day.get(0).label);
        assertEquals("B", day.get(1).label);
    }

    @Test public void nextItemTodaySkipsPastItems() {
        List<ScheduleItem> items = Arrays.asList(item("A", 9, 0, Repeat.EVERY_DAY),
                item("B", 14, 0, Repeat.EVERY_DAY));
        assertEquals("B", Scheduler.nextItemToday(items, at(MON, 10, 0)).label);
        assertEquals("A", Scheduler.nextItemToday(items, at(MON, 9, 0)).label);
        assertNull(Scheduler.nextItemToday(items, at(MON, 15, 0)));
    }

    @Test public void nextLineShowsMinutesUntilNextItem() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        assertEquals("NEXT 11:00 LEAVE \u00b7 IN 25 MIN", Scheduler.nextLine(items, at(MON, 10, 35)));
    }

    @Test public void nextLineShowsHoursAndMinutes() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        assertEquals("NEXT 11:00 LEAVE \u00b7 IN 1 H 5 MIN", Scheduler.nextLine(items, at(MON, 9, 55)));
    }

    @Test public void nextLineSaysNowAtTheItemsMinute() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        assertEquals("NEXT 11:00 LEAVE \u00b7 NOW", Scheduler.nextLine(items, at(MON, 11, 0)));
    }

    @Test public void nextLineWhenNothingLeft() {
        assertEquals("NOTHING ELSE PLANNED TODAY", Scheduler.nextLine(new ArrayList<>(), at(MON, 11, 0)));
    }

    @Test public void customWarningTimesAreUsed() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        Scheduler.Event e = Scheduler.next(items, new int[]{30, 10, 0}, new int[0], at(MON, 10, 0));
        assertEquals(at(MON, 10, 30), e.at);
        assertEquals(30, e.minutesBefore);
    }

    @Test public void customCheckinTimesAreUsed() {
        Scheduler.Event e = Scheduler.next(new ArrayList<>(), Scheduler.WARN_MINUTES, new int[]{9 * 60 + 30}, at(MON, 8, 0));
        assertEquals(at(MON, 9, 30), e.at);
        assertEquals(Scheduler.Kind.CHECKIN, e.kind);
    }

    @Test public void warningPresetsAllEndWithAtTimeWarning() {
        for (int[] p : Scheduler.WARN_PRESETS) assertEquals(0, p[p.length - 1]);
        assertEquals("15 & 5 min before", Scheduler.presetLabel(new int[]{15, 5, 0}));
        assertEquals("5 min before", Scheduler.presetLabel(new int[]{5, 0}));
    }

    @Test public void twoItemsAtTheSameTimeAreBothDue() {
        List<ScheduleItem> items = Arrays.asList(item("Meds", 11, 0, Repeat.EVERY_DAY),
                item("Leave", 11, 0, Repeat.EVERY_DAY));
        List<Scheduler.Event> due = Scheduler.due(items, Scheduler.WARN_MINUTES, new int[0],
                at(MON, 10, 45).minusNanos(1), at(MON, 10, 45));
        assertEquals(2, due.size());
        assertEquals("Meds", due.get(0).item.label);
        assertEquals("Leave", due.get(1).item.label);
    }

    @Test public void checkinAndWarningInTheSameMinuteAreBothDue() {
        List<ScheduleItem> items = Collections.singletonList(item("Call", 10, 15, Repeat.EVERY_DAY));
        List<Scheduler.Event> due = Scheduler.due(items, Scheduler.WARN_MINUTES, Scheduler.CHECKIN_MINUTES,
                at(MON, 10, 0).minusNanos(1), at(MON, 10, 0).plusSeconds(2));
        assertEquals(2, due.size());
        assertEquals(15, due.get(0).minutesBefore);
        assertEquals(Scheduler.Kind.CHECKIN, due.get(1).kind);
    }

    @Test public void lateAlarmGivesOnlyTheLatestWarningPerItem() {
        List<ScheduleItem> items = Collections.singletonList(item("Leave", 11, 0, Repeat.EVERY_DAY));
        List<Scheduler.Event> due = Scheduler.due(items, Scheduler.WARN_MINUTES, new int[0],
                at(MON, 10, 45).minusNanos(1), at(MON, 10, 56));
        assertEquals(1, due.size());
        assertEquals(5, due.get(0).minutesBefore);
    }

    @Test public void warningBeforeMidnightForTomorrowsItemIsDue() {
        List<ScheduleItem> items = Collections.singletonList(item("Meds", 0, 10, Repeat.EVERY_DAY));
        List<Scheduler.Event> due = Scheduler.due(items, Scheduler.WARN_MINUTES, new int[0],
                at(MON, 23, 55).minusNanos(1), at(MON, 23, 55));
        assertEquals(1, due.size());
        assertEquals(15, due.get(0).minutesBefore);
    }

    @Test public void sameItemReadBackFromStorageIsEqual() {
        ScheduleItem i = item("Dentist", 9, 30, Repeat.TODAY_ONLY);
        List<ScheduleItem> loaded = ScheduleItem.listFromJson(ScheduleItem.listToJson(Collections.singletonList(i)));
        assertTrue(loaded.remove(i));
    }

    @Test public void minutesListRoundTripsThroughText() {
        assertArrayEquals(new int[]{600, 840, 1140}, Scheduler.parseMinutes("600,840,1140", new int[0]));
        assertArrayEquals(new int[]{1}, Scheduler.parseMinutes("bad", new int[]{1}));
        assertArrayEquals(new int[]{1}, Scheduler.parseMinutes(null, new int[]{1}));
        assertEquals("600,840", Scheduler.joinMinutes(new int[]{600, 840}));
    }
}
