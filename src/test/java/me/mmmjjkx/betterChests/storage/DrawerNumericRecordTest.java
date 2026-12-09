package me.mmmjjkx.betterChests.storage;

import org.junit.jupiter.api.Test;
import java.util.Base64;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class DrawerNumericRecordTest {
    private static DrawerNumericRecord.Raw raw(String item, String count, String version) {
        return new DrawerNumericRecord.Raw(item, count, version);
    }

    @Test
    void exactRawLedgerAndLargeCountSurviveDetachedPreparation() {
        var before = raw("AQID", " 2140000000 ", "2");
        var snapshot = DrawerNumericRecord.inspect(before, 2_140_000_000L);
        assertEquals(DrawerNumericRecord.Status.READY, snapshot.status());
        assertEquals(2_140_000_000L, snapshot.count());
        assertTrue(snapshot.stillMatches(before));
        assertFalse(snapshot.stillMatches(raw("AQID", "2140000000", "2")));
        assertFalse(snapshot.stillMatches(raw("AQIE", before.count(), "2")));
        byte[] exposed = snapshot.itemBytes();
        exposed[0] = 42;
        assertArrayEquals(new byte[]{1, 2, 3}, snapshot.itemBytes());
        var after = snapshot.prepareItemBytes(new byte[]{4, 5, 6});
        assertEquals(raw("BAUG", before.count(), before.version()), after);
        assertEquals(before, snapshot.raw());
    }

    @Test
    void malformedMissingLegacyAndOversizedLedgersNeverBecomeEmpty() {
        for (var bad : List.of(
                raw(null, null, null), raw("AQID", "1", null), raw("AQID", "1", "3"),
                raw(null, "1", "2"), raw("AQID", null, "2"), raw("", "1", "2"),
                raw("AQID", "0", "2"), raw("AQID", "-1", "2"),
                raw("AQID", "9223372036854775808", "2"), raw("AQID", "2140000001", "2"),
                raw("not base64", "1", "2"), raw("AQ", "1", "2"),
                raw(Base64.getEncoder().encodeToString(new byte[1_048_577]), "1", "2"),
                raw("AQID", "0".repeat(33), "2"))) {
            var snapshot = DrawerNumericRecord.inspect(bad, 2_140_000_000L);
            assertEquals(DrawerNumericRecord.Status.DEFERRED, snapshot.status());
            assertEquals(bad, snapshot.raw());
            assertNull(snapshot.itemBytes());
            assertThrows(IllegalStateException.class, snapshot::count);
            assertThrows(IllegalArgumentException.class, () -> snapshot.prepareItemBytes(new byte[]{1}));
        }
    }

    @Test
    void validEmptyAndInvalidReplacementHaveDistinctOutcomes() {
        var empty = DrawerNumericRecord.inspect(raw("", "0", "2"), 1);
        assertEquals(DrawerNumericRecord.Status.EMPTY, empty.status());
        assertEquals(0L, empty.count());
        assertThrows(IllegalArgumentException.class, () -> empty.prepareItemBytes(new byte[]{1}));
        var before = raw("AQID", "1", "2");
        var snapshot = DrawerNumericRecord.inspect(before, 1);
        assertThrows(IllegalArgumentException.class, () -> snapshot.prepareItemBytes(null));
        assertThrows(IllegalArgumentException.class, () -> snapshot.prepareItemBytes(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> snapshot.prepareItemBytes(new byte[1_048_577]));
        assertEquals(DrawerNumericRecord.Status.DEFERRED, DrawerNumericRecord.inspect(before, 0).status());
    }

    @Test
    void staleOrMalformedCoreApprovalIsRejectedBeforeNativeDecode() {
        var before = raw("AQID", "1", "2"); // intentionally not native bytes
        assertThrows(IllegalArgumentException.class, () -> DrawerNumericPreparation.prepare(
                before, 1, new byte[]{1, 2, 4}, "STEEL_INGOT", null, 12345));
        assertThrows(IllegalArgumentException.class, () -> DrawerNumericPreparation.prepare(
                before, 1, new byte[]{1, 2, 3}, "STEEL_INGOT", Float.NaN, 12345));
        assertThrows(IllegalArgumentException.class, () -> DrawerNumericPreparation.prepare(
                before, 1, new byte[]{1, 2, 3}, "STEEL_INGOT", null, 16_777_217));
        assertThrows(IllegalArgumentException.class, () -> DrawerNumericPreparation.prepare(
                before, 1, new byte[]{1, 2, 3}, "", null, 12345));
    }
}
