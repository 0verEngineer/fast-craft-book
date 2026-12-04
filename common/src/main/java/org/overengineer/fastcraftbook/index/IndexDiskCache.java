package org.overengineer.fastcraftbook.index;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Binary serialization of a {@link RecipeIndex} for the disk cache (plan, phase 1).
 *
 * <p>Everything except the opaque handles is written; handles are supplied again on load by
 * the caller, which maps recipes back to its freshly enumerated JEI recipe objects. Whether a
 * cache file is still valid is decided by the caller through the {@code key} (a hash over
 * mod versions, item registry, language, tags and the recipe viewer) and per category by the category hashes.
 *
 * <p>Headless. Arrays are written in bulk through byte buffers to keep load times low.
 */
public final class IndexDiskCache {
    private static final int MAGIC = 0x46434249; // "FCBI"
    private static final int VERSION = 1;

    private IndexDiskCache() {
    }

    /** Writes the index; the last four bytes of the file are the CRC-32 of everything before them. */
    public static void write(OutputStream raw, String key, RecipeIndex idx, byte[] extra) throws IOException {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new java.util.zip.CheckedOutputStream(raw, crc), 1 << 16));
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeUTF(key);
        out.writeInt(idx.itemCount);
        ints(out, idx.itemIngOffsets);
        ints(out, idx.itemIngValues);
        ints(out, idx.ingRecipeOffsets);
        ints(out, idx.ingRecipeValues);
        ints(out, idx.ingItemOffsets);
        ints(out, idx.ingItemValues);
        bools(out, idx.ingAlwaysSat);
        shorts(out, idx.recipeIngCount);
        ints(out, idx.recipeSlotOffsets);
        ints(out, idx.recipeSlotIng);
        ints(out, idx.recipeSlotAmount);
        ints(out, idx.recipeCategoryId);
        ints(out, idx.recipeResultItem);
        ints(out, idx.recipeResultCount);
        ints(out, idx.recipeResultKey);
        strings(out, idx.recipeSearchName);
        strings(out, idx.recipeModId);
        strings(out, idx.recipeKey);
        longs(out, idx.fits2x2);
        longs(out, idx.fits3x3);
        longs(out, idx.approximated);
        strings(out, idx.categoryUid);
        out.writeInt(idx.categoryOrder.length);
        for (int[] order : idx.categoryOrder) {
            ints(out, order);
        }
        ints(out, idx.categoryGroupOffsets);
        ints(out, idx.categoryGroups);
        ints(out, idx.groupOffsets);
        ints(out, idx.groupMembers);
        ints(out, idx.recipeGroup);
        ints(out, idx.recipeMergeGroup);
        out.writeInt(idx.mergeGroupCount);
        out.writeInt(extra.length);
        out.write(extra);
        out.flush();
        new DataOutputStream(raw).writeInt((int) crc.getValue()); // not part of the checksum
    }

    /** Result of {@link #read}: the index plus the caller's extra payload. */
    public record Loaded(RecipeIndex index, byte[] extra) {
    }

    public static Loaded read(InputStream raw, String key, HandleSupplier handles) throws IOException {
        return read(ByteBuffer.wrap(raw.readAllBytes()), key, handles);
    }

    /**
     * Parses a whole cache file held in memory (one bulk read is much faster than streaming).
     *
     * @return null if the file does not match the key or the handles cannot be restored
     */
    public static Loaded read(ByteBuffer buf, String key, HandleSupplier handles) {
        buf.order(ByteOrder.BIG_ENDIAN);
        if (buf.getInt() != MAGIC || buf.getInt() != VERSION) {
            return null;
        }
        int keyLen = buf.getShort() & 0xFFFF;
        String fileKey = new String(buf.array(), buf.arrayOffset() + buf.position(), keyLen, StandardCharsets.UTF_8);
        buf.position(buf.position() + keyLen);
        if (!fileKey.equals(key)) {
            return null;
        }
        // a file that parses but holds garbage would fail later and on every start: check it first
        if (buf.limit() - buf.position() < 4) {
            throw new IllegalStateException("damaged cache file: truncated");
        }
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(buf.array(), buf.arrayOffset(), buf.limit() - 4);
        if ((int) crc.getValue() != buf.getInt(buf.limit() - 4)) {
            throw new IllegalStateException("damaged cache file: checksum mismatch");
        }
        buf.limit(buf.limit() - 4);
        int itemCount = buf.getInt();
        int[] itemIngOffsets = ints(buf);
        int[] itemIngValues = ints(buf);
        int[] ingRecipeOffsets = ints(buf);
        int[] ingRecipeValues = ints(buf);
        int[] ingItemOffsets = ints(buf);
        int[] ingItemValues = ints(buf);
        boolean[] ingAlwaysSat = bools(buf);
        short[] recipeIngCount = shorts(buf);
        int[] recipeSlotOffsets = ints(buf);
        int[] recipeSlotIng = ints(buf);
        int[] recipeSlotAmount = ints(buf);
        int[] recipeCategoryId = ints(buf);
        int[] recipeResultItem = ints(buf);
        int[] recipeResultCount = ints(buf);
        int[] recipeResultKey = ints(buf);
        String[] recipeSearchName = strings(buf);
        String[] recipeModId = strings(buf);
        String[] recipeKey = strings(buf);
        long[] fits2x2 = longs(buf);
        long[] fits3x3 = longs(buf);
        long[] approximated = longs(buf);
        String[] categoryUid = strings(buf);
        int[][] categoryOrder = new int[length(buf, 4)][];
        for (int c = 0; c < categoryOrder.length; c++) {
            categoryOrder[c] = ints(buf);
        }
        int[] categoryGroupOffsets = ints(buf);
        int[] categoryGroups = ints(buf);
        int[] groupOffsets = ints(buf);
        int[] groupMembers = ints(buf);
        int[] recipeGroup = ints(buf);
        int[] recipeMergeGroup = ints(buf);
        int mergeGroupCount = buf.getInt();
        byte[] extra = new byte[length(buf, 1)];
        buf.get(extra);

        Object[] recipeHandle = new Object[recipeCategoryId.length];
        Object[] categoryHandle = new Object[categoryUid.length];
        if (!handles.fill(recipeHandle, categoryHandle, extra)) {
            return null;
        }
        RecipeIndex idx = new RecipeIndex(itemCount, itemIngOffsets, itemIngValues, ingRecipeOffsets, ingRecipeValues,
                ingItemOffsets, ingItemValues, ingAlwaysSat, recipeIngCount, recipeSlotOffsets, recipeSlotIng,
                recipeSlotAmount, recipeCategoryId, recipeResultItem, recipeResultCount, recipeResultKey, recipeSearchName,
                recipeModId, recipeKey, recipeHandle, fits2x2, fits3x3, approximated, categoryUid, categoryHandle,
                categoryOrder, categoryGroupOffsets, categoryGroups, groupOffsets, groupMembers, recipeGroup,
                recipeMergeGroup, mergeGroupCount);
        return new Loaded(idx, extra);
    }

    /** Supplies the opaque handles for a loaded index. */
    public interface HandleSupplier {
        /** @return false if the handles cannot be restored (cache unusable) */
        boolean fill(Object[] recipeHandles, Object[] categoryHandles, byte[] extra);
    }

    // ---- primitives

    private static void ints(DataOutputStream out, int[] a) throws IOException {
        out.writeInt(a.length);
        ByteBuffer buf = ByteBuffer.allocate(a.length * 4).order(ByteOrder.BIG_ENDIAN);
        buf.asIntBuffer().put(a);
        out.write(buf.array());
    }

    /**
     * Reads an array length and checks it against the bytes left, so a damaged file fails with a
     * RuntimeException (-> rebuild) instead of an OutOfMemoryError from a garbage length.
     */
    private static int length(ByteBuffer buf, int elementBytes) {
        int n = buf.getInt();
        if (n < 0 || (long) n * elementBytes > buf.remaining()) {
            throw new IllegalStateException("damaged cache file: length " + n + " at " + buf.position());
        }
        return n;
    }

    private static int[] ints(ByteBuffer buf) {
        int n = length(buf, 4);
        int[] a = new int[n];
        buf.asIntBuffer().get(a);
        buf.position(buf.position() + n * 4);
        return a;
    }

    private static void longs(DataOutputStream out, long[] a) throws IOException {
        out.writeInt(a.length);
        ByteBuffer buf = ByteBuffer.allocate(a.length * 8);
        buf.asLongBuffer().put(a);
        out.write(buf.array());
    }

    private static long[] longs(ByteBuffer buf) {
        int n = length(buf, 8);
        long[] a = new long[n];
        buf.asLongBuffer().get(a);
        buf.position(buf.position() + n * 8);
        return a;
    }

    private static void shorts(DataOutputStream out, short[] a) throws IOException {
        out.writeInt(a.length);
        ByteBuffer buf = ByteBuffer.allocate(a.length * 2);
        buf.asShortBuffer().put(a);
        out.write(buf.array());
    }

    private static short[] shorts(ByteBuffer buf) {
        int n = length(buf, 2);
        short[] a = new short[n];
        buf.asShortBuffer().get(a);
        buf.position(buf.position() + n * 2);
        return a;
    }

    private static void bools(DataOutputStream out, boolean[] a) throws IOException {
        out.writeInt(a.length);
        byte[] b = new byte[a.length];
        for (int i = 0; i < a.length; i++) {
            b[i] = (byte) (a[i] ? 1 : 0);
        }
        out.write(b);
    }

    private static boolean[] bools(ByteBuffer buf) {
        byte[] b = new byte[length(buf, 1)];
        buf.get(b);
        boolean[] a = new boolean[b.length];
        for (int i = 0; i < b.length; i++) {
            a[i] = b[i] != 0;
        }
        return a;
    }

    /** Strings with a per-file string table: mod ids and many names repeat. */
    private static void strings(DataOutputStream out, String[] a) throws IOException {
        Map<String, Integer> table = new HashMap<>();
        int[] refs = new int[a.length];
        java.util.List<String> unique = new java.util.ArrayList<>();
        for (int i = 0; i < a.length; i++) {
            String s = a[i];
            if (s == null) {
                refs[i] = -1;
                continue;
            }
            Integer id = table.get(s);
            if (id == null) {
                id = unique.size();
                table.put(s, id);
                unique.add(s);
            }
            refs[i] = id;
        }
        out.writeInt(unique.size());
        for (String s : unique) {
            byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
            out.writeInt(bytes.length);
            out.write(bytes);
        }
        ints(out, refs);
    }

    private static String[] strings(ByteBuffer buf) {
        String[] unique = new String[length(buf, 4)];
        byte[] arr = buf.array();
        for (int i = 0; i < unique.length; i++) {
            int len = length(buf, 1);
            unique[i] = new String(arr, buf.arrayOffset() + buf.position(), len, StandardCharsets.UTF_8);
            buf.position(buf.position() + len);
        }
        int[] refs = ints(buf);
        String[] a = new String[refs.length];
        for (int i = 0; i < refs.length; i++) {
            a[i] = refs[i] < 0 ? null : unique[refs[i]];
        }
        return a;
    }
}
