package me.mmmjjkx.betterChests.storage;

import java.util.Arrays;

/** Exact cargo mirror admission for a detached drawer plan; never transfers stock. */
public final class DrawerCargoAdmission {
    private DrawerCargoAdmission() {}

    public static boolean matches(long count, int maxStackSize, boolean inputOccupied,
                                  boolean sync, boolean refreshPending, Integer offered,
                                  int outputAmount, byte[] storedUnit, byte[] outputUnit) {
        if (count <= 0 || maxStackSize <= 0 || inputOccupied || sync || refreshPending
                || offered == null || storedUnit == null || storedUnit.length == 0
                || outputUnit == null || outputUnit.length == 0) return false;
        int expected = (int) Math.min(count, maxStackSize);
        return offered == expected && outputAmount == expected
                && Arrays.equals(storedUnit, outputUnit);
    }
}
