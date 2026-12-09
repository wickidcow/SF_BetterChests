package me.mmmjjkx.betterChests.compat;

import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import me.mmmjjkx.betterChests.storage.DrawerNumericRecord;
import me.mmmjjkx.betterChests.storage.DrawerStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;

import java.lang.reflect.Method;

/** Cache-only read admission for the reviewed Legacy API. No older-fork load fallback. */
public final class CachedDrawerNumericOwner {
    private CachedDrawerNumericOwner() {}

    public record View(Object controller, Object data, BlockMenu menu, DrawerNumericRecord.Raw raw) {
        public boolean sameOwner(View other) {
            return other != null && controller == other.controller && data == other.data
                    && menu == other.menu && raw.equals(other.raw);
        }
    }

    public static View read(Location location, String ownerId) {
        if (!Bukkit.isPrimaryThread() || location == null || location.getWorld() == null
                || ownerId == null || ownerId.isBlank()) return null;
        try {
            Method schedulerMethod = Slimefun.class.getMethod("getSchedulerService");
            Object scheduler = schedulerMethod.invoke(null);
            if (scheduler == null || !Boolean.FALSE.equals(
                    schedulerMethod.getReturnType().getMethod("isFolia").invoke(scheduler))) return null;
            if (!location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) return null;
            Method databaseMethod = Slimefun.class.getMethod("getDatabaseManager");
            Object database = databaseMethod.invoke(null);
            if (database == null) return null;
            Method controllerMethod = databaseMethod.getReturnType().getMethod("getBlockDataController");
            Object controller = controllerMethod.invoke(database);
            if (controller == null) return null;
            Class<?> type = controllerMethod.getReturnType();
            Method blocked = type.getMethod("isInventoryMutationBlocked", Location.class);
            Method lookup = type.getMethod("getBlockDataFromCache", Location.class);
            if (!Boolean.FALSE.equals(blocked.invoke(controller, location))) return null;
            Object data = lookup.invoke(controller, location);
            if (data == null) return null;
            Class<?> container = lookup.getReturnType();
            Method loaded = container.getMethod("isDataLoaded");
            Method pending = container.getMethod("isPendingRemove");
            Method menuMethod = container.getMethod("getBlockMenu");
            Method id = container.getMethod("getSfId");
            if (!Boolean.TRUE.equals(loaded.invoke(data)) || !Boolean.FALSE.equals(pending.invoke(data))
                    || !ownerId.equals(id.invoke(data)) || !location.equals(container.getMethod("getLocation").invoke(data))
                    || !(menuMethod.invoke(data) instanceof BlockMenu menu)
                    || !location.equals(menu.getLocation())) return null;
            Method get = container.getMethod("getData", String.class);
            DrawerNumericRecord.Raw raw = new DrawerNumericRecord.Raw(
                    (String) get.invoke(data, DrawerStorage.ITEM_KEY),
                    (String) get.invoke(data, DrawerStorage.COUNT_KEY),
                    (String) get.invoke(data, DrawerStorage.DATA_VERSION_KEY));
            if (lookup.invoke(controller, location) != data || menuMethod.invoke(data) != menu
                    || !Boolean.TRUE.equals(loaded.invoke(data)) || !Boolean.FALSE.equals(pending.invoke(data))
                    || !Boolean.FALSE.equals(blocked.invoke(controller, location))) return null;
            return new View(controller, data, menu, raw);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return null;
        }
    }
}
