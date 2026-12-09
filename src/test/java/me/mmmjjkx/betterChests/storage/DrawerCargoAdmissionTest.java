package me.mmmjjkx.betterChests.storage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DrawerCargoAdmissionTest {
    private static final byte[] UNIT = {1, 2, 3};

    private static boolean matches(long count, int max, boolean input, boolean sync,
                                   boolean pending, Integer offer, int amount, byte[] unit) {
        return DrawerCargoAdmission.matches(count, max, input, sync, pending, offer, amount, UNIT, unit);
    }

    @Test
    void acceptsOnlySettledExactMirrorWithoutCountingItAsStock() {
        assertTrue(matches(2_000_000_000L, 64, false, false, false, 64, 64, UNIT.clone()));
        assertTrue(matches(3, 64, false, false, false, 3, 3, UNIT.clone()));
        assertTrue(matches(800, 1, false, false, false, 1, 1, UNIT.clone()));
        assertFalse(matches(0, 64, false, false, false, 0, 0, UNIT));
        assertFalse(matches(64, 0, false, false, false, 0, 0, UNIT));
    }

    @Test
    void refusesInFlightCargoAndForeignOrStaleIdentity() {
        assertFalse(matches(64, 64, true, false, false, 64, 64, UNIT));
        assertFalse(matches(64, 64, false, true, false, 64, 64, UNIT));
        assertFalse(matches(64, 64, false, false, true, 64, 64, UNIT));
        assertFalse(matches(64, 64, false, false, false, null, 64, UNIT));
        assertFalse(matches(64, 64, false, false, false, 63, 64, UNIT));
        assertFalse(matches(64, 64, false, false, false, 64, 63, UNIT));
        assertFalse(matches(64, 64, false, false, false, 64, 64, new byte[]{1, 2, 4}));
        assertFalse(matches(64, 64, false, false, false, 64, 64, null));
        assertFalse(matches(64, 64, false, false, false, 64, 64, new byte[0]));
    }
}
