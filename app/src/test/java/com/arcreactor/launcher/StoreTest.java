package com.arcreactor.launcher;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StoreTest {

    private Store store;

    @Before public void setUp() { store = new Store(RuntimeEnvironment.getApplication()); }

    @Test public void defaultsAreFifteenAndFiveAndThreeCheckins() {
        assertArrayEquals(new int[]{15, 5, 0}, store.warnMinutes());
        assertArrayEquals(new int[]{600, 840, 1140}, store.checkinMinutes());
    }

    @Test public void savedChoicesComeBack() {
        store.setWarnMinutes(new int[]{30, 10, 0});
        store.setCheckinMinutes(new int[]{570, 1200});
        Store again = new Store(RuntimeEnvironment.getApplication());
        assertArrayEquals(new int[]{30, 10, 0}, again.warnMinutes());
        assertArrayEquals(new int[]{570, 1200}, again.checkinMinutes());
    }

    @Test public void checkinTimesAreKeptInOrder() {
        store.setCheckinMinutes(new int[]{1200, 570});
        assertArrayEquals(new int[]{570, 1200}, store.checkinMinutes());
    }
}
