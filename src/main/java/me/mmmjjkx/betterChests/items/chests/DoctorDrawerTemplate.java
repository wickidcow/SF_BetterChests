package me.mmmjjkx.betterChests.items.chests;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.Arrays;
import java.util.Base64;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** A paired Doctor request can change only the presentation of a single v2 template. */
final class DoctorDrawerTemplate {
    private DoctorDrawerTemplate() {}

    static boolean validCount(String count, long capacity) {
        if (count == null || !count.matches("[1-9][0-9]{0,18}")) return false;
        try {
            return Long.parseLong(count) <= capacity;
        } catch (NumberFormatException overflow) {
            return false;
        }
    }

    static ItemStack decode(String value) {
        if (value == null || value.isEmpty() || value.length() > 1_048_576) {
            throw new IllegalArgumentException("Invalid drawer template length");
        }
        byte[] bytes = Base64.getDecoder().decode(value);
        ItemStack stack = ItemStack.deserializeBytes(bytes);
        if (stack.getAmount() != 1 || stack.getType().isAir()
                || !Arrays.equals(stack.serializeAsBytes(), bytes)
                || !Base64.getEncoder().encodeToString(bytes).equals(value)) {
            throw new IllegalArgumentException("Drawer template did not round trip exactly");
        }
        return stack;
    }

    static boolean same(ItemStack a, ItemStack b) {
        return a != null && b != null && a.getAmount() == b.getAmount()
                && a.isSimilar(b) && b.isSimilar(a)
                && Arrays.equals(a.serializeAsBytes(), b.serializeAsBytes());
    }

    static boolean presentationOnly(ItemStack before, ItemStack after) {
        if (before.getType() != after.getType() || same(before, after)) return false;
        String id = before.getItemMeta().getPersistentDataContainer()
                .get(NamespacedKey.fromString("slimefun:slimefun_item"), PersistentDataType.STRING);
        if (id == null || !id.matches("[A-Z0-9_]{1,120}")) return false;
        // Copy only the approved changes onto the original. Copying in reverse cannot
        // reliably remove a newly added component on all supported Paper builds.
        ItemStack projected = ItemStack.deserializeBytes(before.serializeAsBytes());
        projected.copyDataFrom(after, key -> key.equals(DataComponentTypes.CUSTOM_NAME)
                || key.equals(DataComponentTypes.ITEM_NAME) || key.equals(DataComponentTypes.LORE)
                || key.equals(DataComponentTypes.CUSTOM_MODEL_DATA));
        return same(projected, after);
    }
}
