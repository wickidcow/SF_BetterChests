package me.mmmjjkx.betterChests.storage;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mmmjjkx.betterChests.items.chests.SimpleDrawer;
import me.mmmjjkx.betterChests.items.chests.ie.IEStorageUnit;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * Detached numeric preparation for the two existing BetterChests portable storage
 * codecs. No placement, inventory, registry, block data or receipt is written.
 * A caller must provide a core-approved inner plan and exact outer before-image.
 */
public final class PortableNumericPreparation {
    private static final int MAX_OUTER_BYTES = 2 * 1024 * 1024;
    private static final NamespacedKey DRAWER_ITEM = new NamespacedKey("betterchests", "drawer_portable_item_v2");
    private static final NamespacedKey DRAWER_COUNT = new NamespacedKey("betterchests", "drawer_portable_count_v2");
    private static final NamespacedKey IE_ITEM = new NamespacedKey("betterchests", "item");
    private static final NamespacedKey IE_COUNT = new NamespacedKey("betterchests", "stored");

    private PortableNumericPreparation() {}

    public record Prepared(byte[] before, byte[] after, long count) {
        public Prepared {
            before = before.clone();
            after = after.clone();
        }
        @Override public byte[] before() { return before.clone(); }
        @Override public byte[] after() { return after.clone(); }
    }

    public static Prepared prepare(ItemStack portable, byte[] approvedOuter, String ownerId,
                                   byte[] approvedChild, String childId, Float expectedFirst, int model) {
        if (portable == null || portable.getAmount() != 1 || !portable.hasItemMeta()
                || approvedOuter == null || approvedOuter.length == 0 || approvedOuter.length > MAX_OUTER_BYTES
                || ownerId == null || ownerId.isBlank()) {
            throw new IllegalArgumentException("Unqualified portable storage owner");
        }
        byte[] outer = portable.serializeAsBytes();
        if (!Arrays.equals(outer, approvedOuter)) throw new IllegalStateException("Stale portable storage plan");
        SlimefunItem registered = SlimefunItem.getById(ownerId);
        if (registered == null || !ownerId.equals(registered.getId())
                || SlimefunItem.getByItem(portable) != registered) {
            throw new IllegalStateException("Portable storage owner does not match plan");
        }
        boolean drawer = registered.getClass() == SimpleDrawer.class;
        if (!drawer && registered.getClass() != IEStorageUnit.class) {
            throw new IllegalArgumentException("Unsupported portable storage owner");
        }
        long capacity = drawer ? ((SimpleDrawer) registered).getCapacity() : ((IEStorageUnit) registered).getCapacity();
        NamespacedKey itemKey = drawer ? DRAWER_ITEM : IE_ITEM;
        NamespacedKey countKey = drawer ? DRAWER_COUNT : IE_COUNT;

        ItemStack candidate = ItemStack.deserializeBytes(outer);
        if (!sameOuter(portable, outer, candidate, drawer, registered)) {
            throw new IllegalStateException("Portable storage failed exact native decode");
        }
        ItemMeta meta = candidate.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (pdc.has(drawer ? IE_ITEM : DRAWER_ITEM) || pdc.has(drawer ? IE_COUNT : DRAWER_COUNT)
                || !pdc.has(itemKey, PersistentDataType.BYTE_ARRAY)) {
            throw new IllegalStateException("Ambiguous or missing portable storage payload");
        }
        long count = readCount(pdc, countKey, drawer);
        byte[] child = pdc.get(itemKey, PersistentDataType.BYTE_ARRAY);
        if (child == null || child.length == 0 || child.length > 1024 * 1024 || count <= 0 || count > capacity) {
            throw new IllegalStateException("Unqualified portable storage reserve");
        }
        // Both modern codecs store native bytes of a single item plus a separate reserve.
        // Never use the legacy IE deserializer fallback or a normalizing live storage getter.
        var raw = new DrawerNumericRecord.Raw(Base64.getEncoder().encodeToString(child), Long.toString(count), "2");
        var prepared = DrawerNumericPreparation.prepare(raw, capacity, approvedChild, childId, expectedFirst, model);
        if (prepared.count() != count) throw new IllegalStateException("Portable reserve changed during preparation");
        if (prepared.before().equals(prepared.after())) return new Prepared(outer, outer, count);
        byte[] changedChild = Base64.getDecoder().decode(prepared.after().item());
        pdc.set(itemKey, PersistentDataType.BYTE_ARRAY, changedChild);
        if (!candidate.setItemMeta(meta)) throw new IllegalStateException("Portable storage rejected proposed payload");
        byte[] after = candidate.serializeAsBytes();
        if (after.length > MAX_OUTER_BYTES) throw new IllegalStateException("Oversized portable storage after-image");

        ItemStack readback = ItemStack.deserializeBytes(after);
        if (!sameOuter(candidate, after, readback, drawer, registered)) {
            throw new IllegalStateException("Portable storage after-image failed native readback");
        }
        ItemMeta inverse = readback.getItemMeta();
        PersistentDataContainer inversePdc = inverse.getPersistentDataContainer();
        if (readCount(inversePdc, countKey, drawer) != count
                || !Arrays.equals(changedChild, inversePdc.get(itemKey, PersistentDataType.BYTE_ARRAY))) {
            throw new IllegalStateException("Portable reserve or child readback differs");
        }
        // Restore the single authorized private payload on a detached item and
        // verify every other field, including unrelated typed PDC and outer model lanes.
        inversePdc.set(itemKey, PersistentDataType.BYTE_ARRAY, child);
        if (!readback.setItemMeta(inverse) || !sameOuter(portable, outer, readback, drawer, registered)
                || !Arrays.equals(outer, portable.serializeAsBytes())) {
            throw new IllegalStateException("Portable numeric preparation changed more than its payload");
        }
        return new Prepared(outer, after, count);
    }

    /**
     * Exact native bytes remain the fast path. The only fallback is the
     * observed IE portable PDC compound ordering, independently proven from
     * actual native streams. Do not use for stale-plan or source admission.
     */
    static boolean sameOuter(ItemStack expected, byte[] bytes, ItemStack actual, boolean drawer, SlimefunItem registered) {
        if (registered == null || SlimefunItem.getByItem(expected) != registered
                || SlimefunItem.getByItem(actual) != registered || expected.getAmount() != 1
                || actual.getAmount() != 1 || expected.getType() != actual.getType()) return false;
        byte[] actualBytes = actual.serializeAsBytes();
        if (Arrays.equals(bytes, actualBytes)) return true;
        if (drawer || registered.getClass() != IEStorageUnit.class) return false;
        return expected.equals(actual) && Objects.equals(expected.getItemMeta(), actual.getItemMeta())
                && expected.getItemMeta().getPersistentDataContainer().equals(actual.getItemMeta().getPersistentDataContainer())
                && PortablePdcOrderProof.onlyPortablePdcOrderDiffers(bytes, actualBytes);
    }

    private static long readCount(PersistentDataContainer pdc, NamespacedKey key, boolean drawer) {
        if (drawer) {
            Long value = pdc.get(key, PersistentDataType.LONG);
            if (value == null) throw new IllegalStateException("Missing drawer reserve");
            return value;
        }
        Integer value = pdc.get(key, PersistentDataType.INTEGER);
        if (value == null) throw new IllegalStateException("Missing IE reserve");
        return value;
    }
}
