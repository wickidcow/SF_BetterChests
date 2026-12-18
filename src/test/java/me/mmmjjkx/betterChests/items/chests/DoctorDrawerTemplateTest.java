package me.mmmjjkx.betterChests.items.chests;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DoctorDrawerTemplateTest {
    @Test
    void onlyAcceptsExactPositiveCountsWithinCapacity() {
        for (String value : new String[] {null, "", "0", "01", "+1", "-1", "20 ", " 20", "21", "9223372036854775808"}) {
            assertFalse(DoctorDrawerTemplate.validCount(value, 20), value);
        }
        assertTrue(DoctorDrawerTemplate.validCount("20", 20));
        assertTrue(DoctorDrawerTemplate.validCount("9223372036854775807", Long.MAX_VALUE));
    }

    @Test
    void rejectsMissingMalformedAndOversizedPayloadsBeforeItemDecoding() {
        for (String value : new String[] {null, "", "not base64!", "A".repeat(1_048_577)}) {
            assertThrows(IllegalArgumentException.class, () -> DoctorDrawerTemplate.decode(value));
        }
    }
}
