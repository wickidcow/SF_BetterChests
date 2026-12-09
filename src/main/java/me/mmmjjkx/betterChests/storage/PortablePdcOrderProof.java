package me.mmmjjkx.betterChests.storage;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Exact, narrow proof for the observed IE portable native codec behavior:
 * only entry ordering inside components/minecraft:custom_data/PublicBukkitValues
 * may differ. Every entry, including its type/name/value and nested bytes,
 * and every byte outside this compound must be identical. No matcher or codec.
 */
final class PortablePdcOrderProof {
    private static final int MAX_COMPRESSED = 2 * 1024 * 1024;
    private static final int MAX_RAW = 8 * 1024 * 1024;
    private static final int MAX_DEPTH = 64;
    private static final int MAX_NODES = 131_072;

    private PortablePdcOrderProof() {}

    static boolean onlyPortablePdcOrderDiffers(byte[] expected, byte[] actual) {
        try {
            Parsed a = parse(expected);
            Parsed b = parse(actual);
            if (a.values == null || b.values == null || !Arrays.equals(a.root, b.root)
                    || a.values.size() != b.values.size()
                    || new ArrayList<>(a.values.keySet()).equals(new ArrayList<>(b.values.keySet()))) return false;
            for (var entry : a.values.entrySet()) {
                if (!Arrays.equals(entry.getValue(), b.values.get(entry.getKey()))) return false;
            }
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    private record Parsed(byte[] root, Map<String, byte[]> values) {}

    private static Parsed parse(byte[] compressed) throws IOException {
        if (compressed == null || compressed.length == 0 || compressed.length > MAX_COMPRESSED) throw invalid();
        byte[] raw;
        try (var in = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            raw = in.readNBytes(MAX_RAW + 1);
        }
        if (raw.length > MAX_RAW) throw invalid();
        Cursor c = new Cursor(raw);
        if (c.u8() != 10) throw invalid();
        c.name();
        c.compound(0, 0);
        if (c.pos != raw.length || c.values == null
                || !hasTag(c.values, "betterchests:item", 7)
                || !hasTag(c.values, "betterchests:stored", 3)
                || !hasTag(c.values, "slimefun:slimefun_item", 8)) throw invalid();
        // Remove only the exact qualified compound body. All other raw bytes,
        // including its header and the whole outer component order, stay exact.
        byte[] root = new byte[raw.length - (c.bodyEnd - c.bodyStart)];
        System.arraycopy(raw, 0, root, 0, c.bodyStart);
        System.arraycopy(raw, c.bodyEnd, root, c.bodyStart, raw.length - c.bodyEnd);
        return new Parsed(root, c.values);
    }

    private static boolean hasTag(Map<String, byte[]> values, String key, int tag) {
        byte[] value = values.get(key);
        return value != null && value.length > 0 && (value[0] & 255) == tag;
    }

    private static IOException invalid() { return new IOException("Unqualified native NBT stream"); }

    private static final class Cursor {
        private final byte[] raw;
        private int pos;
        private int nodes;
        private Map<String, byte[]> values;
        private int bodyStart;
        private int bodyEnd;
        Cursor(byte[] raw) { this.raw = raw; }
        int u8() throws IOException { require(1); return raw[pos++] & 255; }
        int i32() throws IOException { return (u8() << 24) | (u8() << 16) | (u8() << 8) | u8(); }
        void require(long size) throws IOException { if (size < 0 || size > raw.length - pos) throw invalid(); }
        void skip(long size) throws IOException { require(size); pos += (int) size; }
        String name() throws IOException {
            int start = pos;
            int length = (u8() << 8) | u8();
            skip(length);
            try (var input = new DataInputStream(new ByteArrayInputStream(raw, start, length + 2))) {
                return input.readUTF();
            }
        }
        void compound(int depth, int path) throws IOException {
            if (depth > MAX_DEPTH) throw invalid();
            Set<String> names = new HashSet<>();
            boolean target = path == 3;
            if (target) {
                if (values != null) throw invalid();
                bodyStart = pos;
                values = new LinkedHashMap<>();
            }
            while (true) {
                int start = pos;
                int type = u8();
                if (type == 0) break;
                String name = name();
                if (!names.add(name)) throw invalid();
                int next = -1;
                if (type == 10) {
                    if (path == 0 && name.equals("components")) next = 1;
                    else if (path == 1 && name.equals("minecraft:custom_data")) next = 2;
                    else if (path == 2 && name.equals("PublicBukkitValues")) next = 3;
                }
                payload(type, depth + 1, next);
                if (target) values.put(name, Arrays.copyOfRange(raw, start, pos));
            }
            if (target) bodyEnd = pos;
        }
        void payload(int tag, int depth, int path) throws IOException {
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES) throw invalid();
            switch (tag) {
                case 1 -> skip(1);
                case 2 -> skip(2);
                case 3, 5 -> skip(4);
                case 4, 6 -> skip(8);
                case 7, 11, 12 -> {
                    int length = i32();
                    skip((long) length * (tag == 7 ? 1 : tag == 11 ? 4 : 8));
                }
                case 8 -> name();
                case 9 -> {
                    int element = u8();
                    int length = i32();
                    if (element > 12 || length < 0 || length > MAX_NODES || (element == 0 && length != 0)) throw invalid();
                    for (int i = 0; i < length; i++) payload(element, depth + 1, -1);
                }
                case 10 -> compound(depth, path);
                default -> throw invalid();
            }
        }
    }
}
