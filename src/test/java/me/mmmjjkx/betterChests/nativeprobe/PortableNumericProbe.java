package me.mmmjjkx.betterChests.nativeprobe;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mmmjjkx.betterChests.storage.DrawerNumericPreparation;
import me.mmmjjkx.betterChests.storage.DrawerNumericRecord;
import me.mmmjjkx.betterChests.storage.PortableNumericPreparation;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

/** Test-only plugin, never packaged with BetterChests. */
public final class PortableNumericProbe extends JavaPlugin {
    private static final int MODEL = 123456;
    private static final long DRAWER_RESERVE = 2_000_000_000L;
    private static final int IE_RESERVE = 2_000_000_000;
    private static final NamespacedKey CONTROL = new NamespacedKey("probe", "opaque");
    private int checks;

    @Override public void onEnable() {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            String phase = System.getProperty("betterchests.probe.phase");
            try {
                require("first".equals(phase) || "second".equals(phase), "explicit test phase");
                World world = Bukkit.getWorlds().get(0);
                int y = world.getHighestBlockYAt(8, 8) + 2;
                if ("first".equals(phase)) {
                    Files.writeString(Path.of("probe-y.txt"), Integer.toString(y));
                    world.getBlockAt(8, y, 8).setType(Material.CHEST);
                } else {
                    y = Integer.parseInt(Files.readString(Path.of("probe-y.txt")));
                }
                require(world.getBlockAt(8, y, 8).getState() instanceof Chest, "native fixture chest exists");
                Inventory inventory = ((Chest) world.getBlockAt(8, y, 8).getState()).getBlockInventory();
                if ("first".equals(phase)) {
                    first(inventory);
                    world.save();
                } else {
                    for (int slot = 0; slot < 4; slot++) {
                        ItemStack item = Objects.requireNonNull(inventory.getItem(slot));
                        byte[] expectedBytes = Files.readAllBytes(Path.of("probe-" + slot + ".bin"));
                        if (slot == 1 || slot == 3) {
                            ItemStack expected = ItemStack.deserializeBytes(expectedBytes);
                            var proof = PortableNumericPreparation.class.getDeclaredMethod("sameOuter",
                                ItemStack.class, byte[].class, ItemStack.class, boolean.class, SlimefunItem.class);
                            proof.setAccessible(true);
                            require((boolean) proof.invoke(null, expected, expectedBytes, item, false,
                                SlimefunItem.getById("BC_IE_STORAGE_UNIT_8")),
                                "exact typed IE chest item " + slot + " after restart (only proven PDC order permitted)");
                            var pdc = item.getItemMeta().getPersistentDataContainer();
                            require(Objects.equals(pdc.get(new NamespacedKey("betterchests", "stored"), PersistentDataType.INTEGER),
                                IE_RESERVE), "IE reserve conserved at restart");
                            ItemStack child = ItemStack.deserializeBytes(Objects.requireNonNull(
                                pdc.get(new NamespacedKey("betterchests", "item"), PersistentDataType.BYTE_ARRAY)));
                            verifyChild(child);
                            if (slot == 3) require(Byte.valueOf((byte) 1).equals(child.getItemMeta().getPersistentDataContainer()
                                .get(new NamespacedKey("betterchests", "display"), PersistentDataType.BYTE)),
                                "actual IE display marker survives restart");
                        } else require(Arrays.equals(expectedBytes, item.serializeAsBytes()),
                            "exact native chest item " + slot + " after restart");
                    }
                }
                Files.writeString(Path.of("probe-" + phase + ".txt"), "PASS " + phase + " checks=" + checks + "\n");
            } catch (Throwable failure) {
                getLogger().severe("Portable numeric fixture failed: " + failure);
                failure.printStackTrace();
                try { Files.writeString(Path.of("probe-" + phase + ".txt"), "FAIL " + failure); }
                catch (Exception writeFailure) { getLogger().severe(writeFailure.toString()); }
            } finally {
                Bukkit.shutdown();
            }
        }, 60L);
    }

    private void first(Inventory inventory) throws Exception {
        ItemStack child = template("STEEL_INGOT");
        ItemMeta childMeta = child.getItemMeta();
        childMeta.getPersistentDataContainer().set(CONTROL, PersistentDataType.LONG, Long.MAX_VALUE);
        var models = childMeta.getCustomModelDataComponent();
        models.setFloats(List.of(0f, 42f));
        models.setFlags(List.of(true, false));
        models.setStrings(List.of("preserve"));
        childMeta.setCustomModelDataComponent(models);
        require(child.setItemMeta(childMeta), "native child fixture");
        child = ItemStack.deserializeBytes(child.serializeAsBytes());
        byte[] source = child.serializeAsBytes();
        var raw = new DrawerNumericRecord.Raw(Base64.getEncoder().encodeToString(source), " 02000000000 ", "2");
        var ledger = DrawerNumericPreparation.prepare(raw, DRAWER_RESERVE, source, "STEEL_INGOT", 0f, MODEL);
        require(ledger.count() == DRAWER_RESERVE && ledger.after().count().equals(raw.count()), "exact raw count string");
        ItemStack changed = ItemStack.deserializeBytes(Base64.getDecoder().decode(ledger.after().item()));
        verifyChild(changed);
        inventory.setItem(2, changed);
        Files.write(Path.of("probe-2.bin"), changed.serializeAsBytes());
        refuse(() -> DrawerNumericPreparation.prepare(raw, DRAWER_RESERVE, source, "STEEL_INGOT", 7f, MODEL));

        List<Exception> failures = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            boolean drawer = i == 0;
            boolean realCodec = i == 2;
            int chestSlot = realCodec ? 3 : i;
            try {
                String owner = drawer ? "BC_DRAWER_MAX" : "BC_IE_STORAGE_UNIT_8";
                NamespacedKey itemKey = new NamespacedKey("betterchests", drawer ? "drawer_portable_item_v2" : "item");
                NamespacedKey countKey = new NamespacedKey("betterchests", drawer ? "drawer_portable_count_v2" : "stored");
                ItemStack portable = template(owner);
                ItemMeta meta = portable.getItemMeta();
                // Keep the prior raw fixture as an independent gate. Also exercise
                // the actual IE portable save path with its private display marker.
                if (realCodec) {
                    ItemStack display = child.clone();
                    ItemMeta dm = display.getItemMeta();
                    dm.getPersistentDataContainer().set(new NamespacedKey("betterchests", "display"), PersistentDataType.BYTE, (byte) 1);
                    require(display.setItemMeta(dm), "actual IE display marker fixture");
                    var save = me.mmmjjkx.betterChests.items.chests.ie.IEStorageUnit.class.getDeclaredMethod(
                        "saveToStack", ItemMeta.class, ItemStack.class, String.class, int.class);
                    save.setAccessible(true);
                    meta = (ItemMeta) save.invoke(null, meta, display, "Steel Ingot", IE_RESERVE);
                } else {
                    var rawPdc = meta.getPersistentDataContainer();
                    rawPdc.set(itemKey, PersistentDataType.BYTE_ARRAY, source);
                    if (drawer) rawPdc.set(countKey, PersistentDataType.LONG, DRAWER_RESERVE);
                    else rawPdc.set(countKey, PersistentDataType.INTEGER, IE_RESERVE);
                }
                var pdc = meta.getPersistentDataContainer();
                byte[] approvedChild = Objects.requireNonNull(pdc.get(itemKey, PersistentDataType.BYTE_ARRAY));
                require(realCodec || Arrays.equals(source, approvedChild), "raw fixture exact child bytes");
                pdc.set(CONTROL, PersistentDataType.LONG, Long.MAX_VALUE);
                require(portable.setItemMeta(meta), "native portable fixture " + owner + " actualCodec=" + realCodec);
                captureOuterDecode(portable, owner, chestSlot, itemKey, countKey, drawer);
                ItemStack nativePortable = ItemStack.deserializeBytes(portable.serializeAsBytes());
                byte[] before = nativePortable.serializeAsBytes();
                var result = PortableNumericPreparation.prepare(nativePortable, before, owner, approvedChild, "STEEL_INGOT", 0f, MODEL);
                require(result.count() == DRAWER_RESERVE && Arrays.equals(before, result.before())
                        && Arrays.equals(before, nativePortable.serializeAsBytes()), "exact portable reserve and source");
                ItemStack after = ItemStack.deserializeBytes(result.after());
                var actual = after.getItemMeta().getPersistentDataContainer();
                byte[] selected = Objects.requireNonNull(actual.get(itemKey, PersistentDataType.BYTE_ARRAY));
                ItemStack selectedChild = ItemStack.deserializeBytes(selected);
                verifyChild(selectedChild);
                if (realCodec) require(Byte.valueOf((byte) 1).equals(selectedChild.getItemMeta().getPersistentDataContainer()
                    .get(new NamespacedKey("betterchests", "display"), PersistentDataType.BYTE)), "actual IE display marker retained");
                require(Objects.equals(actual.get(CONTROL, PersistentDataType.LONG), Long.MAX_VALUE), "opaque outer PDC");
                require(drawer ? Objects.equals(actual.get(countKey, PersistentDataType.LONG), DRAWER_RESERVE)
                        : Objects.equals(actual.get(countKey, PersistentDataType.INTEGER), IE_RESERVE), "typed reserve");
                refuse(() -> PortableNumericPreparation.prepare(after, before, owner, approvedChild, "STEEL_INGOT", 0f, MODEL));
                refuse(() -> PortableNumericPreparation.prepare(nativePortable, before, owner, approvedChild, "STEEL_INGOT", 42f, MODEL));
                refuse(() -> PortableNumericPreparation.prepare(nativePortable, before, "STEEL_INGOT", approvedChild, "STEEL_INGOT", 0f, MODEL));
                ItemStack malformed = nativePortable.clone();
                ItemMeta malformedMeta = malformed.getItemMeta();
                malformedMeta.getPersistentDataContainer().set(countKey, PersistentDataType.STRING, "2000000000");
                require(malformed.setItemMeta(malformedMeta), "malformed typed count fixture");
                refuse(() -> PortableNumericPreparation.prepare(malformed, malformed.serializeAsBytes(), owner, approvedChild,
                        "STEEL_INGOT", 0f, MODEL));
                require(Arrays.equals(before, nativePortable.serializeAsBytes()), "refusal leaves original untouched");
                // The plan binds to the exact current native bytes, never to
                // a prior serialization with potentially different map order.
                byte[] repeatBefore = after.serializeAsBytes();
                var repeated = PortableNumericPreparation.prepare(after, repeatBefore, owner, selected, "STEEL_INGOT", (float) MODEL, MODEL);
                require(Arrays.equals(repeatBefore, repeated.after()), "idempotent portable preparation");
                inventory.setItem(chestSlot, after);
                Files.write(Path.of("probe-" + chestSlot + ".bin"), result.after());
            } catch (Exception failure) {
                failures.add(failure);
                getLogger().warning("PORTABLE_CODEC_REFUSAL slot=" + chestSlot + " actualCodec=" + realCodec + ": " + failure);
            }
        }
        if (!failures.isEmpty()) {
            IllegalStateException combined = new IllegalStateException("Portable codec qualification failed; inspect each retained decode record");
            failures.forEach(combined::addSuppressed);
            throw combined;
        }
    }

    /** Native NBT evidence for the exact guard; semantic comparisons never authorize a write. */
    private void captureOuterDecode(ItemStack source, String owner, int fixture, NamespacedKey itemKey,
                                    NamespacedKey countKey, boolean drawer) throws Exception {
        List<String> lines = new ArrayList<>();
        try {
            ItemStack previous = source;
            for (int step = 0; step < 3; step++) {
                byte[] bytes = previous.serializeAsBytes();
                ItemStack next = ItemStack.deserializeBytes(bytes);
                byte[] decoded = next.serializeAsBytes();
                var beforePdc = previous.getItemMeta().getPersistentDataContainer();
                var afterPdc = next.getItemMeta().getPersistentDataContainer();
                var resolved = SlimefunItem.getByItem(next);
                var initial = SlimefunItem.getByItem(previous);
                lines.add("STEP " + step + " OWNER_BEFORE=" + (initial == null ? "NULL" : initial.getId())
                    + " OWNER_AFTER=" + (resolved == null ? "NULL" : resolved.getId())
                    + " REGISTERED_OWNER_MATCH=" + (resolved == SlimefunItem.getById(owner))
                    + " BYTES_MATCH=" + Arrays.equals(bytes, decoded)
                    + " TYPE_MATCH=" + (previous.getType() == next.getType())
                    + " AMOUNT_MATCH=" + (previous.getAmount() == next.getAmount())
                    + " META_MATCH=" + Objects.equals(previous.getItemMeta(), next.getItemMeta())
                    + " PDC_MATCH=" + beforePdc.equals(afterPdc)
                    + " CHILD_MATCH=" + Arrays.equals(beforePdc.get(itemKey, PersistentDataType.BYTE_ARRAY),
                        afterPdc.get(itemKey, PersistentDataType.BYTE_ARRAY))
                    + " COUNT_MATCH=" + (drawer
                        ? Objects.equals(beforePdc.get(countKey, PersistentDataType.LONG), afterPdc.get(countKey, PersistentDataType.LONG))
                        : Objects.equals(beforePdc.get(countKey, PersistentDataType.INTEGER), afterPdc.get(countKey, PersistentDataType.INTEGER))));
                lines.add("STEP " + step + " BEFORE " + Base64.getEncoder().encodeToString(bytes));
                lines.add("STEP " + step + " AFTER " + Base64.getEncoder().encodeToString(decoded));
                if (!Arrays.equals(bytes, decoded)) {
                    lines.add("STEP " + step + " BEFORE_MAP " + previous.serialize());
                    lines.add("STEP " + step + " AFTER_MAP " + next.serialize());
                }
                previous = next;
            }
        } finally {
            Files.writeString(Path.of("probe-codec-" + fixture + ".txt"), String.join("\n", lines) + "\n");
        }
    }

    private ItemStack template(String id) {
        ItemStack stack = Objects.requireNonNull(SlimefunItem.getById(id), id).getItem().clone();
        stack.setAmount(1);
        return stack;
    }

    private void verifyChild(ItemStack item) {
        var meta = item.getItemMeta();
        var models = meta.getCustomModelDataComponent();
        require(item.getAmount() == 1 && SlimefunItem.getByItem(item) == SlimefunItem.getById("STEEL_INGOT")
                && Objects.equals(meta.getPersistentDataContainer().get(CONTROL, PersistentDataType.LONG), Long.MAX_VALUE)
                && models.getFloats().equals(List.of((float) MODEL, 42f))
                && models.getFlags().equals(List.of(true, false)) && models.getStrings().equals(List.of("preserve")),
                "native recognized inner item, exact other lanes and PDC");
    }

    private void refuse(Runnable action) {
        boolean refused = false;
        try { action.run(); } catch (RuntimeException expected) { refused = true; }
        require(refused, "unqualified plan refused");
    }

    private void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
        checks++;
        getLogger().info("OK " + message);
    }
}
