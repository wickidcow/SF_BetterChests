package me.mmmjjkx.betterChests.storage;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Detached native codec for a core-approved first-model-lane change. This is not
 * an authorization or publication API: no block, cache, cargo slot or file is written.
 */
public final class DrawerNumericPreparation {
    private DrawerNumericPreparation() {}

    public record Prepared(DrawerNumericRecord.Raw before, DrawerNumericRecord.Raw after, long count) {}

    /**
     * The caller must supply the exact approved source payload, registered item ID,
     * observed first lane (null means absent), and canonical target from the core plan.
     * Refuse older serialization which cannot round-trip exactly on this runtime.
     */
    public static Prepared prepare(DrawerNumericRecord.Raw raw, long capacity, byte[] approvedSource,
                                   String approvedId, Float expectedFirst, int model) {
        var snapshot = DrawerNumericRecord.inspect(raw, capacity);
        byte[] bytes = snapshot.itemBytes();
        if (snapshot.status() != DrawerNumericRecord.Status.READY || approvedSource == null
                || !Arrays.equals(bytes, approvedSource) || approvedId == null || approvedId.isBlank()
                || model <= 0 || model > 16_777_216 || (expectedFirst != null && !Float.isFinite(expectedFirst))) {
            throw new IllegalArgumentException("Unqualified drawer numeric plan");
        }
        ItemStack before = ItemStack.deserializeBytes(bytes);
        if (before.getType().isAir() || before.getAmount() != 1 || !before.hasItemMeta()
                || !Arrays.equals(bytes, before.serializeAsBytes()) || !matchesRegistered(before, approvedId)) {
            throw new IllegalStateException("Stored drawer item is not an exact registered native item");
        }
        ItemMeta original = before.getItemMeta();
        List<Float> oldFloats = List.copyOf(original.getCustomModelDataComponent().getFloats());
        Float first = oldFloats.isEmpty() ? null : oldFloats.get(0);
        if (!Objects.equals(first, expectedFirst)) throw new IllegalStateException("Drawer model plan is stale");
        if (Objects.equals(first, (float) model)) return new Prepared(raw, raw, snapshot.count());

        ItemStack candidate = before.clone();
        ItemMeta meta = candidate.getItemMeta();
        CustomModelDataComponent component = meta.getCustomModelDataComponent();
        List<Float> newFloats = new ArrayList<>(oldFloats);
        if (newFloats.isEmpty()) newFloats.add((float) model);
        else newFloats.set(0, (float) model);
        component.setFloats(newFloats);
        meta.setCustomModelDataComponent(component);
        if (!candidate.setItemMeta(meta)) throw new IllegalStateException("Native item rejected numeric metadata");
        byte[] afterBytes = candidate.serializeAsBytes();
        ItemStack readback = ItemStack.deserializeBytes(afterBytes);
        if (readback.getType() != before.getType() || readback.getAmount() != 1
                || !matchesRegistered(readback, approvedId) || !Arrays.equals(afterBytes, readback.serializeAsBytes())) {
            throw new IllegalStateException("Drawer after-image failed native readback");
        }
        // Undo ONLY the permitted float change on a detached native round-trip.
        // Comparing the entire restored byte stream catches any other component/PDC change.
        ItemMeta inverse = readback.getItemMeta();
        CustomModelDataComponent inverseComponent = inverse.getCustomModelDataComponent();
        CustomModelDataComponent originalComponent = original.getCustomModelDataComponent();
        if (!newFloats.equals(inverseComponent.getFloats())
                || !originalComponent.getFlags().equals(inverseComponent.getFlags())
                || !originalComponent.getColors().equals(inverseComponent.getColors())
                || !originalComponent.getStrings().equals(inverseComponent.getStrings())) {
            throw new IllegalStateException("Unexpected drawer model component change");
        }
        inverseComponent.setFloats(oldFloats);
        inverse.setCustomModelDataComponent(original.hasCustomModelDataComponent() ? inverseComponent : null);
        if (!readback.setItemMeta(inverse) || !Arrays.equals(bytes, readback.serializeAsBytes())
                || !Arrays.equals(bytes, before.serializeAsBytes())) {
            throw new IllegalStateException("Drawer plan altered more than the first model lane");
        }
        return new Prepared(raw, snapshot.prepareItemBytes(afterBytes), snapshot.count());
    }

    private static boolean matchesRegistered(ItemStack item, String id) {
        SlimefunItem registered = SlimefunItem.getById(id);
        return registered != null && id.equals(registered.getId()) && SlimefunItem.getByItem(item) == registered;
    }
}
