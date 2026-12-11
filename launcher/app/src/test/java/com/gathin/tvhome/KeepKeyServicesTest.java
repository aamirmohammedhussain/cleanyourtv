package com.gathin.tvhome;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class KeepKeyServicesTest {
    private static final String PKG = "com.gathin.tvhome";
    private static final String HOME = "com.gathin.tvhome.HomeKeyService";
    private static final String INPUT = "com.gathin.tvhome.InputKeyService";
    private static final List<String> BOTH = Arrays.asList(HOME, INPUT);
    private static final String BOTH_SHORT = "com.gathin.tvhome/.HomeKeyService:com.gathin.tvhome/.InputKeyService";
    private static final long MINUTE = 60_000L;

    @Test public void onlyTheTwoHelpersCount() {
        assertEquals(Arrays.asList("HomeKeyService", "InputKeyService"), KeepKeyServices.helpers(
                Arrays.asList("HomeKeyService", "GuardRevival", "InputKeyService", "com.gathin.tvhome/.HomeKeyService")));
        assertEquals(Collections.singletonList("InputKeyService"),
                KeepKeyServices.helpers(Arrays.asList(" InputKeyService ", "InputKeyService", "homekeyservice")));
        assertTrue(KeepKeyServices.helpers(Collections.emptyList()).isEmpty());
    }

    @Test public void theListsOrderIsKept() {
        assertEquals(Arrays.asList("InputKeyService", "HomeKeyService"),
                KeepKeyServices.helpers(Arrays.asList("InputKeyService", "HomeKeyService")));
    }

    @Test public void anEmptiedListGetsBothHelpersBack() {
        // What the Skyworth HP4609 stick (C3.2.5) leaves a few seconds after boot.
        assertEquals(BOTH, KeepKeyServices.missing("", PKG, BOTH));
        assertEquals(BOTH_SHORT, KeepKeyServices.withHelpers("", PKG, BOTH));
        assertEquals(BOTH, KeepKeyServices.missing(null, PKG, BOTH));
        assertEquals(BOTH_SHORT, KeepKeyServices.withHelpers(null, PKG, BOTH));
        assertEquals(BOTH, KeepKeyServices.missing("null", PKG, BOTH));
        assertEquals(BOTH_SHORT, KeepKeyServices.withHelpers("null", PKG, BOTH));
    }

    @Test public void otherServicesStayFirstInTheirOrder() {
        String others = "com.sdt.hdmi/.MyAccessibilityService:com.example.reader/com.example.reader.Reader";
        String list = others + ":com.gathin.tvhome/.HomeKeyService";
        List<String> lost = KeepKeyServices.missing(list, PKG, BOTH);
        assertEquals(Collections.singletonList(INPUT), lost);
        assertEquals(list + ":com.gathin.tvhome/.InputKeyService", KeepKeyServices.withHelpers(list, PKG, lost));
    }

    @Test public void theFullFormCountsAsOnTheList() {
        String list = "com.gathin.tvhome/com.gathin.tvhome.HomeKeyService:com.gathin.tvhome/.InputKeyService";
        assertTrue(KeepKeyServices.missing(list, PKG, BOTH).isEmpty());
    }

    @Test public void ourOwnWriteLeavesNothingMissing() {
        // The observer sees its own write too; that change must end without another one.
        assertTrue(KeepKeyServices.missing(KeepKeyServices.withHelpers("", PKG, BOTH), PKG, BOTH).isEmpty());
    }

    @Test public void onlyTheNamedHelpersAreChecked() {
        List<String> home = Collections.singletonList(HOME);
        assertTrue(KeepKeyServices.missing("com.gathin.tvhome/.HomeKeyService", PKG, home).isEmpty());
        assertTrue(KeepKeyServices.missing("", PKG, Collections.emptyList()).isEmpty());
    }

    @Test public void emptyEntriesAreDropped() {
        assertEquals("a.b/.C:" + BOTH_SHORT, KeepKeyServices.withHelpers(":a.b/.C::", PKG, BOTH));
    }

    @Test public void anotherApplicationIdIsItsOwnComponent() {
        // launcherApplicationId: the package changes, the classes stay in com.gathin.tvhome.
        String pkg = "com.example.home";
        assertEquals("com.example.home/com.gathin.tvhome.HomeKeyService", KeepKeyServices.shortName(pkg, HOME));
        assertEquals(Collections.singletonList(HOME),
                KeepKeyServices.missing("com.gathin.tvhome/.HomeKeyService", pkg, Collections.singletonList(HOME)));
        assertTrue(KeepKeyServices.missing("com.example.home/com.gathin.tvhome.HomeKeyService", pkg,
                Collections.singletonList(HOME)).isEmpty());
    }

    @Test public void theRepairCycleTakesOnlyTheHelpersOff() {
        // Repair remote keys: add, remove, add, so a helper on the list but marked crashed is bound again (#3404).
        String others = "com.sdt.hdmi/.MyAccessibilityService:com.example.reader/com.example.reader.Reader";
        String list = "com.gathin.tvhome/com.gathin.tvhome.HomeKeyService:" + others
                + ":com.gathin.tvhome/.InputKeyService";
        assertEquals(others, KeepKeyServices.withoutHelpers(list, PKG, BOTH));
        assertEquals(others + ":" + BOTH_SHORT,
                KeepKeyServices.withHelpers(KeepKeyServices.withoutHelpers(list, PKG, BOTH), PKG, BOTH));
        assertEquals("com.gathin.tvhome/.InputKeyService",
                KeepKeyServices.withoutHelpers(BOTH_SHORT, PKG, Collections.singletonList(HOME)));
    }

    @Test public void theRepairCycleOnAnEmptyListAddsBoth() {
        assertEquals("", KeepKeyServices.withoutHelpers("", PKG, BOTH));
        assertEquals("", KeepKeyServices.withoutHelpers(null, PKG, BOTH));
        assertEquals("", KeepKeyServices.withoutHelpers("null", PKG, BOTH));
        assertEquals(BOTH_SHORT, KeepKeyServices.withHelpers(KeepKeyServices.withoutHelpers(BOTH_SHORT, PKG, BOTH), PKG,
                BOTH));
    }

    @Test public void repairPutsBackTheConfiguredHelpers() {
        // Launcher settings' Repair remote keys: keep_key_services wins over any record.
        assertEquals(Collections.singletonList("InputKeyService"), KeepKeyServices.repairHelpers(
                Collections.singletonList("InputKeyService"), Collections.singletonList(HOME)));
        assertEquals(Arrays.asList("HomeKeyService", "InputKeyService"), KeepKeyServices.repairHelpers(
                Arrays.asList("HomeKeyService", "InputKeyService"), Collections.emptyList()));
    }

    @Test public void repairWithoutConfigUsesTheHelpersLastSeenRunning() {
        // restore_key_services' record (ServiceRepair): full class names, in HELPERS order whatever the record's.
        assertEquals(Collections.singletonList("HomeKeyService"),
                KeepKeyServices.repairHelpers(Collections.emptyList(), Collections.singletonList(HOME)));
        assertEquals(Arrays.asList("HomeKeyService", "InputKeyService"),
                KeepKeyServices.repairHelpers(Collections.singletonList("GuardRevival"), Arrays.asList(INPUT, HOME)));
        assertEquals(Collections.singletonList("InputKeyService"), KeepKeyServices.repairHelpers(
                Collections.emptyList(), Arrays.asList("com.example.Other", null, INPUT)));
    }

    @Test public void repairWithNeitherPutsBackBoth() {
        assertEquals(KeepKeyServices.HELPERS,
                KeepKeyServices.repairHelpers(Collections.emptyList(), Collections.emptyList()));
        assertEquals(KeepKeyServices.HELPERS, KeepKeyServices.repairHelpers(
                Collections.singletonList("homekeyservice"), Collections.singletonList("com.example.Other")));
    }

    private static final int MAX = KeepKeyServices.MAX_READDS;

    private static KeepKeyServices.Budget budget() {
        return new KeepKeyServices.Budget(MAX, KeepKeyServices.WINDOW_MS, KeepKeyServices.PAUSE_MS);
    }

    @Test public void twelveReaddsInTenMinutesThenAPause() {
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < MAX; i++) assertTrue(budget.take(i * 30_000L));
        assertFalse(budget.pausedAt(MAX * 30_000L));
        assertFalse(budget.take(MAX * 30_000L));
        assertTrue(budget.pausedAt(MAX * 30_000L));
    }

    @Test public void aBootSleepAndWakeLeaveRoomForLaterWipes() {
        // Skyworth HP4609 stick (C3.2.5) with a ruwido BLE remote: the observer empties the list at boot, the remote's
        // KEY_POWER on reconnect sleeps the set and Home wakes it, and each of those empties it again; at 5 per 10
        // minutes a wipe 10 minutes later fell into the 30-minute pause. Three wipes a minute apart, then more.
        KeepKeyServices.Budget budget = budget();
        assertTrue(budget.take(0));
        assertTrue(budget.take(20_000));
        assertTrue(budget.take(60_000));
        for (int i = 0; i < 6; i++) assertTrue(budget.take(2 * MINUTE + i * MINUTE));
        assertFalse(budget.pausedAt(10 * MINUTE));
        assertTrue(budget.take(10 * MINUTE));
    }

    @Test public void askingCountsNothing() {
        // keep() asks before its compare-and-set and counts only a write that landed: a race the firmware won is free.
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < 100; i++) assertTrue(budget.allows(i));
        for (int i = 0; i < MAX; i++) {
            assertTrue(budget.allows(1000 + i));
            budget.record(1000 + i);
        }
        assertFalse(budget.allows(2000));               // the window is full: this starts the pause
        assertTrue(budget.pausedAt(2000));
    }

    @Test public void resetEndsThePauseAndTheCount() {
        // Launcher settings' Repair remote keys.
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < MAX; i++) budget.take(0);
        assertFalse(budget.take(0));
        assertTrue(budget.pausedAt(MINUTE));
        budget.reset();
        assertFalse(budget.pausedAt(MINUTE));
        for (int i = 0; i < MAX; i++) assertTrue(budget.take(MINUTE));
        assertFalse(budget.take(MINUTE));
    }

    @Test public void nothingIsAllowedDuringThePause() {
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < MAX; i++) budget.take(0);
        assertFalse(budget.take(0));                    // starts the pause
        assertFalse(budget.take(MINUTE));
        assertFalse(budget.allows(MINUTE));
        assertFalse(budget.take(30 * MINUTE - 1));
        assertTrue(budget.pausedAt(30 * MINUTE - 1));
    }

    @Test public void afterThePauseItStartsAgainWithAFreshWindow() {
        // A Home process that lives for days must still repair a later change.
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < MAX; i++) budget.take(0);
        assertFalse(budget.take(0));
        assertFalse(budget.pausedAt(30 * MINUTE));
        for (int i = 0; i < MAX; i++) assertTrue(budget.take(30 * MINUTE + i));
        assertFalse(budget.take(30 * MINUTE + MAX));    // and the limit holds again
        assertTrue(budget.pausedAt(31 * MINUTE));
        assertTrue(budget.take(24 * 60 * MINUTE));      // a day later
    }

    @Test public void aFightStaysBounded() {
        // Firmware that clears the list every second for a day: never more than 12 per 10 minutes, nor per pause.
        KeepKeyServices.Budget budget = budget();
        int allowed = 0;
        for (long t = 0; t < 24 * 60 * MINUTE; t += 1000) if (budget.take(t)) allowed++;
        assertEquals(MAX * 24 * 60 / 30, allowed);      // one burst of 12 per 30-minute pause
    }

    @Test public void aReaddOlderThanTheWindowNoLongerCounts() {
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < MAX; i++) assertTrue(budget.take(i * 30_000L));
        assertTrue(budget.take(10 * MINUTE));          // the one at 0 has left the window
        assertFalse(budget.take(10 * MINUTE + 15_000));   // 0:30 to 5:30 and 10:00 are still in it
    }

    @Test public void readdsSpreadOutKeepGoing() {
        KeepKeyServices.Budget budget = budget();
        for (int i = 0; i < 50; i++) assertTrue(budget.take(i * MINUTE));
        assertFalse(budget.pausedAt(50 * MINUTE));
    }

    // config.xml, themes/README.md and docs/TROUBLESHOOTING.md promise these to the owner.
    @Test public void theSwitchUsesTwelveInTenMinutes() {
        assertEquals(12, KeepKeyServices.MAX_READDS);
        assertEquals(10 * MINUTE, KeepKeyServices.WINDOW_MS);
        assertEquals(30 * MINUTE, KeepKeyServices.PAUSE_MS);
        assertEquals(Arrays.asList("HomeKeyService", "InputKeyService"), KeepKeyServices.HELPERS);
    }
}
