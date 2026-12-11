package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WakeAfterBootPowerTest {
    private static final int BOOT = 42;

    @Test public void theWindowIsClampedToTenTo300Seconds() {
        assertEquals(60, WakeAfterBootPower.clampSeconds(60));
        assertEquals(10, WakeAfterBootPower.clampSeconds(0));
        assertEquals(10, WakeAfterBootPower.clampSeconds(-5));
        assertEquals(300, WakeAfterBootPower.clampSeconds(301));
        assertEquals(300, WakeAfterBootPower.clampSeconds(Integer.MAX_VALUE));
    }

    @Test public void theRuwidoSleepJustAfterBootIsUndone() {
        // Skyworth HP4609 stick (C3.2.5): the remote reconnects and sends KEY_POWER seconds after Home appears.
        assertTrue(WakeAfterBootPower.shouldWake(25_000, 60, BOOT, -1));
        assertTrue(WakeAfterBootPower.shouldWake(25_000, 60, BOOT, BOOT - 1));
    }

    @Test public void onlyOncePerBoot() {
        assertFalse(WakeAfterBootPower.shouldWake(25_000, 60, BOOT, BOOT));
    }

    @Test public void aSleepAfterTheWindowIsLeftAlone() {
        // A TV the owner puts to sleep later stays asleep.
        assertTrue(WakeAfterBootPower.shouldWake(59_999, 60, BOOT, -1));
        assertFalse(WakeAfterBootPower.shouldWake(60_000, 60, BOOT, -1));
        assertFalse(WakeAfterBootPower.shouldWake(3_600_000, 60, BOOT, -1));
    }

    @Test public void theWindowUsesTheClampedSeconds() {
        assertTrue(WakeAfterBootPower.shouldWake(9_000, 1, BOOT, -1));       // 1 s reads as 10
        assertFalse(WakeAfterBootPower.shouldWake(10_000, 1, BOOT, -1));
        assertTrue(WakeAfterBootPower.shouldWake(299_000, 1000, BOOT, -1));  // 1000 s reads as 300
        assertFalse(WakeAfterBootPower.shouldWake(300_000, 1000, BOOT, -1));
    }

    @Test public void anUnknownBootIsLeftAlone() {
        // No BOOT_COUNT: once per boot cannot be kept, so nothing is woken (as AdbWifiOnBoot.due).
        assertFalse(WakeAfterBootPower.shouldWake(25_000, 60, -1, -1));
        assertFalse(WakeAfterBootPower.shouldWake(25_000, 60, -1, 7));
    }

    @Test public void homeStartingAfterTheWindowArmsNothing() {
        assertTrue(WakeAfterBootPower.inWindow(0, 60));
        assertFalse(WakeAfterBootPower.inWindow(60_000, 60));
        assertFalse(WakeAfterBootPower.inWindow(-1, 60));
    }

    // config.xml, themes/README.md and docs/TROUBLESHOOTING.md promise these to the owner.
    @Test public void theDocumentedNumbers() {
        assertEquals(10, WakeAfterBootPower.MIN_SECONDS);
        assertEquals(300, WakeAfterBootPower.MAX_SECONDS);
    }
}
