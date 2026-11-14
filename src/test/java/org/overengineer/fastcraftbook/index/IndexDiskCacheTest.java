package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.testutil.SyntheticRecipes;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class IndexDiskCacheTest {

    @Test
    void roundTripKeepsEveryArray() throws Exception {
        RecipeIndex idx = new SyntheticRecipes(5, 20_000, 4000).index;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        IndexDiskCache.write(bytes, "key-1", idx, new byte[]{1, 2, 3});

        assertNull(IndexDiskCache.read(new ByteArrayInputStream(bytes.toByteArray()), "other", (r, c, e) -> true),
                "wrong key must not load");

        IndexDiskCache.Loaded loaded = IndexDiskCache.read(new ByteArrayInputStream(bytes.toByteArray()), "key-1",
                (r, c, e) -> {
                    Arrays.fill(r, "handle");
                    return true;
                });
        assertNotNull(loaded);
        assertArrayEquals(new byte[]{1, 2, 3}, loaded.extra());
        RecipeIndex copy = loaded.index();
        for (Field f : RecipeIndex.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getName().equals("recipeHandle") || f.getName().equals("categoryHandle")) {
                continue;
            }
            Object a = f.get(idx);
            Object b = f.get(copy);
            assertTrue(Objects.deepEquals(a, b), "field " + f.getName() + " differs");
        }
        assertEquals("handle", copy.recipeHandle[0]);
    }

    @Test
    void handleSupplierCanRejectTheCache() throws Exception {
        RecipeIndex idx = new SyntheticRecipes(6, 100, 50).index;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        IndexDiskCache.write(bytes, "k", idx, new byte[0]);
        assertNull(IndexDiskCache.read(new ByteArrayInputStream(bytes.toByteArray()), "k", (r, c, e) -> false));
    }

    @Test
    void aDamagedLengthFailsWithARuntimeExceptionNotOutOfMemory() throws Exception {
        RecipeIndex idx = new SyntheticRecipes(8, 100, 50).index;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        IndexDiskCache.write(bytes, "k", idx, new byte[0]);
        byte[] data = bytes.toByteArray();
        // magic, version, key (u16 length + "k"), item count, then the first array length
        java.nio.ByteBuffer.wrap(data).putInt(4 + 4 + 2 + 1 + 4, 0x7FFFFFF0);
        assertThrows(IllegalStateException.class,
                () -> IndexDiskCache.read(new ByteArrayInputStream(data), "k", (r, c, e) -> true));
    }

    @Test
    void benchmarkLoad() throws Exception {
        RecipeIndex idx = new SyntheticRecipes(7, 100_000, 30_000).index;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        IndexDiskCache.write(bytes, "k", idx, new byte[0]);
        byte[] data = bytes.toByteArray();
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long t0 = System.nanoTime();
            IndexDiskCache.read(new ByteArrayInputStream(data), "k", (r, c, e) -> true);
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.printf("[bench] cache size=%.1fMB idx.cacheload(in-memory)=%.1fms%n", data.length / 1048576.0, best / 1e6);
        assertTrue(best < 200_000_000L, "idx.cacheload < 200ms");
    }
}
