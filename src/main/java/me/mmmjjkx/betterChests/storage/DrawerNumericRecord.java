package me.mmmjjkx.betterChests.storage;

import java.util.Base64;
import java.util.Objects;

/** Detached exact before-image of the modern drawer ledger. Never reads or writes a world. */
public final class DrawerNumericRecord {
    private static final int MAX_ITEM_BYTES = 1024 * 1024;
    private static final int MAX_BASE64 = ((MAX_ITEM_BYTES + 2) / 3) * 4;

    public enum Status { READY, EMPTY, DEFERRED }

    public record Raw(String item, String count, String version) {}

    public static final class Snapshot {
        private final Raw raw;
        private final Status status;
        private final long count;
        private final byte[] bytes;

        private Snapshot(Raw raw, Status status, long count, byte[] bytes) {
            this.raw = raw;
            this.status = status;
            this.count = count;
            this.bytes = bytes == null ? null : bytes.clone();
        }

        public Raw raw() { return raw; }
        public Status status() { return status; }
        public long count() {
            if (status == Status.DEFERRED) throw new IllegalStateException("Unqualified drawer count");
            return count;
        }
        public byte[] itemBytes() { return bytes == null ? null : bytes.clone(); }

        /** Exact raw comparison, not normalized count or ItemStack similarity. */
        public boolean stillMatches(Raw current) { return raw.equals(current); }

        /** Only a detached after-image. Authorization, journal and publication belong to the owner. */
        public Raw prepareItemBytes(byte[] replacement) {
            if (status != Status.READY || replacement == null || replacement.length == 0
                    || replacement.length > MAX_ITEM_BYTES) {
                throw new IllegalArgumentException("Unqualified replacement drawer payload");
            }
            return new Raw(Base64.getEncoder().encodeToString(replacement), raw.count(), raw.version());
        }
    }

    private DrawerNumericRecord() {}

    public static Snapshot inspect(Raw raw, long capacity) {
        Objects.requireNonNull(raw, "raw");
        if (capacity <= 0 || !"2".equals(raw.version()) || raw.item() == null || raw.count() == null
                || raw.item().length() > MAX_BASE64 || raw.count().length() > 32) {
            return deferred(raw);
        }
        final long count;
        try {
            count = Long.parseLong(raw.count().trim());
        } catch (NumberFormatException failure) {
            return deferred(raw);
        }
        if (count < 0 || count > capacity) return deferred(raw);
        if (raw.item().isEmpty() && count == 0) return new Snapshot(raw, Status.EMPTY, 0, null);
        if (raw.item().isEmpty() || count == 0) return deferred(raw);
        try {
            byte[] bytes = Base64.getDecoder().decode(raw.item());
            if (bytes.length == 0 || bytes.length > MAX_ITEM_BYTES
                    || !Base64.getEncoder().encodeToString(bytes).equals(raw.item())) return deferred(raw);
            return new Snapshot(raw, Status.READY, count, bytes);
        } catch (IllegalArgumentException failure) {
            return deferred(raw);
        }
    }

    private static Snapshot deferred(Raw raw) {
        return new Snapshot(raw, Status.DEFERRED, 0, null);
    }
}
