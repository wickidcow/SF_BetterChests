package me.mmmjjkx.betterChests.storage;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortablePdcOrderProofTest {
    @FunctionalInterface
    private interface Writer { void write(DataOutputStream out) throws IOException; }
    private static byte[] tag(int type, String name, Writer body) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) { out.writeByte(type); out.writeUTF(name); body.write(out); }
        return bytes.toByteArray();
    }
    private static byte[] compound(String name, byte[]... fields) throws IOException {
        return tag(10, name, out -> { for (byte[] field : fields) out.write(field); out.writeByte(0); });
    }
    private static byte[] nativeItem(int count, boolean reorderComponents, byte[]... values) throws IOException {
        var output = new ByteArrayOutputStream();
        byte[] lore = tag(8, "minecraft:custom_name", out -> out.writeUTF("Portable"));
        byte[] data = compound("minecraft:custom_data", compound("PublicBukkitValues", values));
        byte[] raw = compound("", tag(3, "count", out -> out.writeInt(count)),
            compound("components", reorderComponents ? new byte[][]{data, lore} : new byte[][]{lore, data}));
        try (var zip = new GZIPOutputStream(output)) { zip.write(raw); }
        return output.toByteArray();
    }
    private static byte[] child(int value) throws IOException {
        return tag(7, "betterchests:item", out -> { out.writeInt(1); out.writeByte(value); });
    }
    private static byte[] reserve(int value) throws IOException {
        return tag(3, "betterchests:stored", out -> out.writeInt(value));
    }
    private static byte[] owner(String id) throws IOException {
        return tag(8, "slimefun:slimefun_item", out -> out.writeUTF(id));
    }
    private static byte[] opaque(long value) throws IOException {
        return tag(4, "probe:opaque", out -> out.writeLong(value));
    }
    @Test
    void onlyQualifiedPrivatePdcOrderMayDiffer() throws IOException {
        byte[] a = child(13), b = reserve(2_000_000_000), c = owner("BC_IE_STORAGE_UNIT_8"), d = opaque(Long.MAX_VALUE);
        byte[] original = nativeItem(1, false, a, b, c, d);
        assertTrue(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, d, c, b, a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, original));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, true, d, c, b, a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(2, false, d, c, b, a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, d, c, reserve(1), a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, d, c, b, child(14))));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, d, owner("OTHER"), b, a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, opaque(3), c, b, a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, d, c,
            tag(4, "betterchests:stored", out -> out.writeLong(2_000_000_000L)), a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, d, c, b, a, a)));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, c, b, a)));
        byte[] reordered = nativeItem(1, false, d, c, b, a);
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, Arrays.copyOf(reordered, reordered.length - 3)));
    }
    @Test
    void refusesNestedOrderingAndInvalidOrOversizedValues() throws IOException {
        byte[] a = child(13), b = reserve(3), c = owner("BC_IE_STORAGE_UNIT_8");
        byte[] x = tag(3, "x", out -> out.writeInt(1)), y = tag(3, "y", out -> out.writeInt(2));
        byte[] original = nativeItem(1, false, a, b, c, compound("outside:nested", x, y));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, c, b, a,
            compound("outside:nested", y, x))));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, c, b, a,
            tag(7, "outside:nested", out -> out.writeInt(-1)))));
        assertFalse(PortablePdcOrderProof.onlyPortablePdcOrderDiffers(original, nativeItem(1, false, c, b, a,
            tag(7, "outside:nested", out -> { out.writeInt(8 * 1024 * 1024); out.write(new byte[8 * 1024 * 1024]); }))));
    }
}
