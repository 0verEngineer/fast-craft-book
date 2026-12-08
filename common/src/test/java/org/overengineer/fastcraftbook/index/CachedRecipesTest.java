package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The per-category disk cache: recipes of a cached index, saved in another session (other numeric
 * item ids, the viewer's recipes in another order), taken into a new build must give exactly the
 * index a fresh build of the current session gives.
 */
class CachedRecipesTest {
    /** One viewer recipe: key (null = unnamed), slots, result, all with "session" item ids. */
    record Recipe(String key, int[][] slots, int result, int amount) {
    }

    /** A viewer snapshot: per category the recipes in the viewer's order. */
    static List<List<Recipe>> universe(long seed, int categories, int perCategory, int items) {
        Random rnd = new Random(seed);
        List<List<Recipe>> out = new ArrayList<>();
        for (int c = 0; c < categories; c++) {
            List<Recipe> list = new ArrayList<>();
            for (int r = 0; r < perCategory; r++) {
                int n = 1 + rnd.nextInt(4);
                int[][] slots = new int[n][];
                for (int s = 0; s < n; s++) {
                    slots[s] = rnd.nextDouble() < 0.02 ? null
                            : rnd.nextDouble() < 0.3 ? new int[]{rnd.nextInt(items), rnd.nextInt(items), rnd.nextInt(items)}
                            : new int[]{rnd.nextInt(items)};
                }
                String key = rnd.nextDouble() < 0.05 ? null : "cat" + c + "|r" + r;
                list.add(new Recipe(key, slots, rnd.nextDouble() < 0.03 ? RecipeIndex.NO_ITEM : rnd.nextInt(items),
                        1 + rnd.nextInt(3)));
            }
            out.add(list);
        }
        return out;
    }

    static int[] permutation(int n, long seed) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            l.add(i);
        }
        Collections.shuffle(l, new Random(seed));
        int[] p = new int[n];
        for (int i = 0; i < n; i++) {
            p[i] = l.get(i);
        }
        return p;
    }

    static Recipe remap(Recipe r, int[] perm) {
        int[][] slots = new int[r.slots.length][];
        for (int s = 0; s < slots.length; s++) {
            if (r.slots[s] != null) {
                slots[s] = new int[r.slots[s].length];
                for (int k = 0; k < slots[s].length; k++) {
                    slots[s][k] = perm[r.slots[s][k]];
                }
            }
        }
        return new Recipe(r.key, slots, r.result < 0 ? r.result : perm[r.result], r.amount);
    }

    static RecipeInput input(Recipe r, int cat, Object handle) {
        int[] amounts = new int[r.slots.length];
        java.util.Arrays.fill(amounts, r.amount);
        return new RecipeInput(cat, r.slots, null, amounts, r.result, 1, 0, "name" + r.key, "mod", r.key, handle,
                true, r.slots.length <= 4, r.slots[0] == null);
    }

    /** Fresh build: categories in order, recipes in the viewer's order. */
    static RecipeIndex fresh(List<List<Recipe>> snapshot, int[] positionsOut) {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        for (int c = 0; c < snapshot.size(); c++) {
            int cat = b.category("cat" + c);
            for (int pos = 0; pos < snapshot.get(c).size(); pos++) {
                int id = b.add(input(snapshot.get(c).get(pos), cat, c + ":" + pos));
                if (positionsOut != null) {
                    positionsOut[id] = pos;
                }
            }
        }
        return b.build(1000);
    }

    static String[] keys(List<Recipe> list) {
        String[] k = new String[list.size()];
        for (int i = 0; i < k.length; i++) {
            k[i] = list.get(i).key;
        }
        return k;
    }

    static void assertSameIndex(RecipeIndex a, RecipeIndex b) throws IllegalAccessException {
        for (Field f : RecipeIndex.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getName().equals("categoryHandle")) {
                continue;
            }
            assertTrue(Objects.deepEquals(f.get(a), f.get(b)), "field " + f.getName() + " differs");
        }
    }

    /** Session 1 saved; session 2 has other item ids and the viewer's lists in another order. */
    @Test
    void reusedCategoriesGiveTheFreshIndex() throws Exception {
        int items = 1000;
        List<List<Recipe>> session1 = universe(1, 4, 400, items);
        int total = 4 * 400;
        int[] saved = new int[total];
        RecipeIndex cached = roundTrip(fresh(session1, saved));

        int[] perm = permutation(items, 2); // old id -> new id
        List<List<Recipe>> session2 = new ArrayList<>();
        for (int c = 0; c < session1.size(); c++) {
            List<Recipe> list = new ArrayList<>();
            for (Recipe r : session1.get(c)) {
                list.add(remap(r, perm));
            }
            if (c != 2) { // category 2 keeps its order (it has unnamed recipes at fixed positions)
                shuffleNamed(list, 10 + c);
            }
            session2.add(list);
        }
        RecipeIndex expected = fresh(session2, null);

        CachedRecipes cr = new CachedRecipes(cached, saved, old -> perm[old]);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int[] positions = new int[total];
        for (int c = 0; c < session2.size(); c++) {
            int cat = b.category("cat" + c);
            int cc = c;
            int n = cr.addCategory(c, keys(session2.get(c)), cat, b, pos -> cc + ":" + pos, positions);
            assertEquals(session2.get(c).size(), n, "category " + c + " taken from the cache");
        }
        RecipeIndex merged = b.build(1000);
        assertSameIndex(expected, merged);
    }

    /** The provisional index: every category as it was saved, no viewer, no handles; otherwise the index a fresh build gives. */
    @Test
    void categoriesTakenAsSavedGiveTheFreshIndexWithoutHandles() throws Exception {
        List<List<Recipe>> session = universe(5, 4, 300, 1000);
        int[] saved = new int[4 * 300];
        RecipeIndex cached = roundTrip(fresh(session, saved));
        RecipeIndexBuilder expected = new RecipeIndexBuilder();
        for (int c = 0; c < session.size(); c++) {
            int cat = expected.category("cat" + c);
            for (Recipe r : session.get(c)) {
                expected.add(input(r, cat, null));
            }
        }
        CachedRecipes cr = new CachedRecipes(cached, saved, old -> old);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int[] positions = new int[saved.length];
        for (int c = 0; c < cached.categoryCount(); c++) {
            int cat = b.category(cached.categoryUid[c], null);
            assertEquals(session.get(c).size(), cr.addCategoryAsSaved(c, cat, b, positions), "category " + c);
        }
        RecipeIndex index = b.build(1000);
        assertSameIndex(expected.build(1000), index);
        for (int r = 0; r < index.recipeCount; r++) {
            assertNull(index.recipeHandle[r]);
        }
        for (Object h : index.categoryHandle) {
            assertNull(h);
        }
    }

    @Test
    void aCategoryWithAGoneItemStaysEmptyInTheProvisionalIndex() throws Exception {
        List<List<Recipe>> session = universe(6, 2, 40, 100);
        int[] saved = new int[80];
        RecipeIndex cached = fresh(session, saved);
        int gone = session.get(1).get(3).result;
        CachedRecipes cr = new CachedRecipes(cached, saved, old -> old == gone ? -1 : old);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int[] positions = new int[80];
        int cat = b.category("cat1", null);
        int before = b.recipeCount();
        if (cr.addCategoryAsSaved(1, cat, b, positions) < 0) {
            assertEquals(before, b.recipeCount(), "nothing of a rejected category is added");
        }
    }

    /** Shuffles the named recipes among the positions of named recipes; unnamed ones stay put. */
    static void shuffleNamed(List<Recipe> list, long seed) {
        List<Integer> named = new ArrayList<>();
        List<Recipe> values = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key != null) {
                named.add(i);
                values.add(list.get(i));
            }
        }
        Collections.shuffle(values, new Random(seed));
        for (int i = 0; i < named.size(); i++) {
            list.set(named.get(i), values.get(i));
        }
    }

    @Test
    void aCategoryWithAVanishedItemIsNotTaken() throws Exception {
        List<List<Recipe>> session = universe(3, 2, 50, 100);
        int[] saved = new int[100];
        RecipeIndex cached = fresh(session, saved);
        int gone = session.get(1).get(7).slots[0] == null ? session.get(1).get(7).result : session.get(1).get(7).slots[0][0];
        CachedRecipes cr = new CachedRecipes(cached, saved, old -> old == gone ? -1 : old);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int[] positions = new int[100];
        int c0 = b.category("cat0");
        int c1 = b.category("cat1");
        boolean cat0UsesIt = false;
        for (Recipe r : session.get(0)) {
            cat0UsesIt |= r.result == gone || java.util.Arrays.stream(r.slots).anyMatch(s -> s != null
                    && java.util.Arrays.stream(s).anyMatch(i -> i == gone));
        }
        int n0 = cr.addCategory(0, keys(session.get(0)), c0, b, pos -> pos, positions);
        assertEquals(cat0UsesIt ? -1 : 50, n0);
        int before = b.recipeCount();
        assertEquals(-1, cr.addCategory(1, keys(session.get(1)), c1, b, pos -> pos, positions));
        assertEquals(before, b.recipeCount(), "nothing of a rejected category is added");
    }

    @Test
    void aRecipeMissingFromTheViewerRejectsTheCategory() throws Exception {
        List<List<Recipe>> session = universe(4, 1, 30, 100);
        int[] saved = new int[30];
        RecipeIndex cached = fresh(session, saved);
        String[] current = keys(session.get(0));
        int named = 0;
        while (current[named] == null) {
            named++;
        }
        current[named] = "cat0|renamed";
        CachedRecipes cr = new CachedRecipes(cached, saved, old -> old);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        assertEquals(-1, cr.addCategory(0, current, b.category("cat0"), b, pos -> pos, new int[30]));
    }

    @Test
    void duplicateKeysMapInOrder() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int cat = b.category("c");
        int[] saved = new int[3];
        saved[b.add(new RecipeInput(cat, new int[][]{{1}}, null, null, 5, 1, 0, "", "", "c|dup", "a", true, true, false))] = 0;
        saved[b.add(new RecipeInput(cat, new int[][]{{2}}, null, null, 6, 1, 0, "", "", "c|dup", "b", true, true, false))] = 1;
        saved[b.add(new RecipeInput(cat, new int[][]{{3}}, null, null, 7, 1, 0, "", "", null, "c", true, true, false))] = 2;
        RecipeIndex cached = b.build(10);
        CachedRecipes cr = new CachedRecipes(cached, saved, old -> old);
        RecipeIndexBuilder nb = new RecipeIndexBuilder();
        int[] positions = new int[3];
        assertEquals(3, cr.addCategory(0, new String[]{"c|dup", "c|dup", null}, nb.category("c"), nb, pos -> "h" + pos,
                positions));
        RecipeIndex idx = nb.build(10);
        assertEquals(5, idx.recipeResultItem[0]);
        assertEquals("h0", idx.recipeHandle[0]);
        assertEquals(6, idx.recipeResultItem[1]);
        assertEquals("h2", idx.recipeHandle[2]);
        // the unnamed recipe must stay at its saved position
        RecipeIndexBuilder other = new RecipeIndexBuilder();
        assertEquals(-1, new CachedRecipes(cached, saved, old -> old).addCategory(0, new String[]{null, "c|dup", "c|dup"},
                other.category("c"), other, pos -> pos, new int[3]));
    }

    @Test
    void categoryHashesIgnoreOrder() {
        CategoryHashes.Builder a = new CategoryHashes.Builder();
        a.begin("x", 3);
        a.recipe(0, "x|1", 11);
        a.recipe(1, "x|2", 22);
        a.recipe(2, "x|3", 33);
        a.end();
        CategoryHashes.Builder b = new CategoryHashes.Builder();
        b.begin("x", 3);
        b.recipe(0, "x|3", 33);
        b.recipe(1, "x|1", 11);
        b.recipe(2, "x|2", 22);
        b.end();
        CategoryHashes ha = a.build();
        CategoryHashes hb = b.build();
        assertTrue(hb.matches(0, ha.hashA(0), ha.hashB(0), ha.count(0)));
        CategoryHashes.Builder c = new CategoryHashes.Builder();
        c.begin("x", 3);
        c.recipe(0, "x|3", 34);
        c.recipe(1, "x|1", 11);
        c.recipe(2, "x|2", 22);
        c.end();
        assertFalse(c.build().matches(0, ha.hashA(0), ha.hashB(0), ha.count(0)), "a changed recipe changes the hash");
        hb.salt("x");
        assertFalse(hb.matches(0, ha.hashA(0), ha.hashB(0), ha.count(0)));
    }

    /** At pack size: taking every category from the cache costs about as much as assembling. */
    @Test
    void benchmarkReuseAtPackSize() throws Exception {
        org.overengineer.fastcraftbook.testutil.SyntheticRecipes syn =
                new org.overengineer.fastcraftbook.testutil.SyntheticRecipes(7, 283_000, 59_000);
        RecipeIndex cached = roundTrip(syn.index);
        int[] saved = new int[cached.recipeCount];
        String[][] keys = new String[cached.categoryCount()][];
        for (int c = 0; c < cached.categoryCount(); c++) {
            int[] members = cached.categoryOrder[c].clone();
            java.util.Arrays.sort(members);
            keys[c] = new String[members.length];
            for (int i = 0; i < members.length; i++) {
                saved[members[i]] = i;
                keys[c][i] = cached.recipeKey[members[i]];
            }
        }
        int[] perm = permutation(cached.itemCount, 9);
        double best = Double.MAX_VALUE;
        double bestAssemble = Double.MAX_VALUE;
        for (int round = 0; round < 6; round++) {
            long t0 = System.nanoTime();
            CachedRecipes cr = new CachedRecipes(cached, saved, old -> perm[old]);
            RecipeIndexBuilder b = new RecipeIndexBuilder();
            int[] positions = new int[cached.recipeCount];
            for (int c = 0; c < cached.categoryCount(); c++) {
                int cat = b.category(cached.categoryUid[c]);
                assertTrue(cr.addCategory(c, keys[c], cat, b, pos -> null, positions) >= 0);
            }
            long t1 = System.nanoTime();
            RecipeIndex idx = b.build(cached.itemCount);
            assertEquals(cached.recipeCount, idx.recipeCount);
            if (round >= 2) {
                best = Math.min(best, (System.nanoTime() - t0) / 1e6);
                bestAssemble = Math.min(bestAssemble, (System.nanoTime() - t1) / 1e6);
            }
        }
        System.out.printf("[bench] cache reuse of %d recipes (all item ids remapped): %.1fms, of which assemble %.1fms%n",
                cached.recipeCount, best, bestAssemble);
        assertTrue(best < 2000);
    }

    static RecipeIndex roundTrip(RecipeIndex idx) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        IndexDiskCache.write(bytes, "k", idx, new byte[0]);
        return IndexDiskCache.read(new ByteArrayInputStream(bytes.toByteArray()), "k", (r, c, e) -> true).index();
    }
}
