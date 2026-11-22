package org.overengineer.fastcraftbook.state;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.testutil.SyntheticRecipes;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CraftabilityStateTest {
    static final int PLANK_A = 1, PLANK_B = 2, STICK = 5, IRON = 7, GOLD = 8, COAL = 9;

    private static RecipeInput r(int cat, int[][] slots, int[] amounts, boolean[] always) {
        return new RecipeInput(cat, slots, always, amounts, 100, 1, 100, "x", "test", null, null, true, true, false);
    }

    private static CraftabilityState state(RecipeInput... recipes) {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        b.category("c");
        for (RecipeInput in : recipes) {
            b.add(in);
        }
        return new CraftabilityState(b.build(20));
    }

    private static void inv(CraftabilityState st, int... idAmountPairs) {
        int n = idAmountPairs.length / 2;
        int[] ids = new int[n];
        int[] am = new int[n];
        for (int i = 0; i < n; i++) {
            ids[i] = idAmountPairs[2 * i];
            am[i] = idAmountPairs[2 * i + 1];
        }
        st.update(ids, am, n);
    }

    @Test
    void amountsAreCheckedExactlyButNotByTheCascade() {
        int[] planks = {PLANK_A, PLANK_B};
        // 3 planks + 2 sticks
        CraftabilityState st = state(r(0, new int[][]{planks, planks, planks, {STICK}, {STICK}}, null, null));
        ExactMatcher m = new ExactMatcher(st);

        inv(st, PLANK_A, 2, STICK, 2);
        assertTrue(st.isCandidate(0), "cascade ignores amounts");
        assertFalse(m.canCraft(0), "only 2 planks");

        inv(st, PLANK_A, 2, PLANK_B, 1, STICK, 2);
        assertTrue(m.canCraft(0), "mixed plank types satisfy the tag");

        inv(st, PLANK_A, 3, STICK, 1);
        assertFalse(m.canCraft(0), "only 1 stick");
    }

    @Test
    void manyPresentTypesUseTheIngredientsOwnItemList() {
        // a storage network: hundreds of item types present, the recipe needs 2 of item 5
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        b.category("c");
        b.add(r(0, new int[][]{{5}, {5}, {7, 9}}, null, null));
        CraftabilityState st = new CraftabilityState(b.build(2000));
        ExactMatcher m = new ExactMatcher(st);
        int[] pairs = new int[2 * 900];
        for (int i = 0; i < 900; i++) {
            pairs[2 * i] = 1000 + i;
            pairs[2 * i + 1] = 64;
        }
        int[] with = java.util.Arrays.copyOf(pairs, pairs.length + 4);
        with[pairs.length] = 5;
        with[pairs.length + 1] = 1;
        with[pairs.length + 2] = 9;
        with[pairs.length + 3] = 3;
        inv(st, with);
        assertFalse(m.canCraft(0), "only one of item 5");
        with[pairs.length + 1] = 2;
        inv(st, with);
        assertTrue(m.canCraft(0));
    }

    @Test
    void checkWithoutIgnoresTheGivenAmounts() {
        CraftabilityState st = state(r(0, new int[][]{{IRON}, {IRON}, {STICK}}, null, null));
        ExactMatcher m = new ExactMatcher(st);
        inv(st, IRON, 2, STICK, 1);
        int[] network = new int[20];
        assertTrue(m.checkWithout(0, network), "nothing from the network");
        network[IRON] = 1; // one of the two iron comes from the network
        assertFalse(m.checkWithout(0, network));
        assertTrue(m.canCraft(0), "the normal check still counts everything");
    }

    @Test
    void aVariantStackNeverCountsTwice() {
        // item 15 is a variant (e.g. water bottle) of plain item 3 (potion); the inventory reports a
        // variant stack under both ids. Recipe: one "any potion" + one water bottle.
        final int POTION = 3, WATER = 15;
        CraftabilityState st = state(r(0, new int[][]{{POTION}, {WATER}}, null, null));
        int[] base = new int[20 - 15];
        java.util.Arrays.fill(base, -1);
        base[0] = POTION;
        ExactMatcher m = new ExactMatcher(st, 15, base);

        inv(st, POTION, 1, WATER, 1); // one water bottle
        assertFalse(m.canCraft(0), "one water bottle cannot be both ingredients");

        inv(st, POTION, 2, WATER, 2); // two water bottles
        assertTrue(m.canCraft(0), "a water bottle also counts as 'any potion'");

        inv(st, POTION, 2, WATER, 1); // a water bottle and another potion
        assertTrue(m.canCraft(0));

        inv(st, POTION, 2); // two potions, no water bottle
        assertFalse(m.canCraft(0));
    }

    @Test
    void sameItemWantedByTwoDifferentIngredients() {
        // slot0 accepts IRON, slot1 accepts IRON|GOLD
        CraftabilityState st = state(r(0, new int[][]{{IRON}, {IRON, GOLD}}, null, null));
        ExactMatcher m = new ExactMatcher(st);
        inv(st, IRON, 1);
        assertTrue(st.isCandidate(0));
        assertFalse(m.canCraft(0), "one iron cannot fill both slots");
        inv(st, IRON, 2);
        assertTrue(m.canCraft(0));
        inv(st, IRON, 1, GOLD, 1);
        assertTrue(m.canCraft(0), "matching must put gold into the flexible slot");
    }

    @Test
    void slotAmountsGreaterThanOne() {
        CraftabilityState st = state(r(0, new int[][]{{COAL}, {IRON}}, new int[]{4, 1}, null));
        ExactMatcher m = new ExactMatcher(st);
        inv(st, COAL, 3, IRON, 1);
        assertFalse(m.canCraft(0));
        inv(st, COAL, 4, IRON, 1);
        assertTrue(m.canCraft(0));
    }

    @Test
    void unresolvableIngredientsCountAsSatisfied() {
        CraftabilityState st = state(
                r(0, new int[][]{null, {STICK}}, null, null),
                r(0, new int[][]{{}}, null, null),
                r(0, new int[][]{{IRON}, {GOLD}}, null, new boolean[]{true, false}));
        ExactMatcher m = new ExactMatcher(st);
        assertFalse(st.isCandidate(0));
        assertTrue(st.isCandidate(1), "only-unresolvable recipe is always a candidate");
        assertTrue(m.canCraft(1));
        assertFalse(st.isCandidate(2));

        inv(st, STICK, 1);
        assertTrue(st.isCandidate(0));
        assertTrue(m.canCraft(0));

        inv(st, GOLD, 1);
        assertTrue(st.isCandidate(2), "custom ingredient does not block the cascade");
        assertFalse(m.canCraft(2), "but the exact check still wants one of its listed items");
        inv(st, GOLD, 1, IRON, 1);
        assertTrue(m.canCraft(2));
    }

    @Test
    void assignmentNamesTheItemsACraftTakes() {
        int[] planks = {PLANK_A, PLANK_B};
        CraftabilityState st = state(
                r(0, new int[][]{planks, planks, {STICK}}, null, null),
                r(0, new int[][]{null, {IRON}}, null, null));
        ExactMatcher m = new ExactMatcher(st);
        inv(st, PLANK_A, 1, STICK, 1);
        assertNull(m.assignment(0), "not craftable: no assignment");

        inv(st, PLANK_A, 1, PLANK_B, 1, STICK, 1);
        int[] a = m.assignment(0);
        assertNotNull(a);
        assertEquals(3, a.length);
        int[] sortedPlanks = {a[0], a[1]};
        java.util.Arrays.sort(sortedPlanks);
        assertArrayEquals(new int[]{PLANK_A, PLANK_B}, sortedPlanks, "each plank once, as the inventory has them");
        assertEquals(STICK, a[2]);

        inv(st, PLANK_B, 5, STICK, 1);
        assertArrayEquals(new int[]{PLANK_B, PLANK_B, STICK}, m.assignment(0), "the only plank type present");

        inv(st, IRON, 1);
        assertArrayEquals(new int[]{-1, IRON}, m.assignment(1), "a slot without item list stays unknown");
    }

    @Test
    void partialMarkingAndCountOnlyChanges() {
        CraftabilityState st = state(r(0, new int[][]{{IRON}, {GOLD}, {COAL}}, null, null));
        inv(st, IRON, 1, GOLD, 1);
        assertTrue(st.isPartial(0));
        assertEquals(2, st.satisfied(0));
        assertEquals(3, st.required(0));

        long types = st.typesVersion();
        assertEquals(CraftabilityState.Change.COUNTS, st.update(new int[]{IRON, GOLD}, new int[]{5, 1}, 2));
        assertEquals(types, st.typesVersion(), "count change must not run the cascade");
        assertEquals(CraftabilityState.Change.NONE, st.update(new int[]{GOLD, IRON}, new int[]{1, 5}, 2));
        assertEquals(CraftabilityState.Change.TYPES, st.update(new int[]{GOLD}, new int[]{1}, 1));
        assertEquals(1, st.satisfied(0));
    }

    @Test
    void duplicateIdsInSnapshotAreSummed() {
        CraftabilityState st = state(r(0, new int[][]{{COAL}}, new int[]{4}, null));
        ExactMatcher m = new ExactMatcher(st);
        st.update(new int[]{COAL, COAL, COAL}, new int[]{2, 1, 1}, 3);
        assertEquals(4, st.count(COAL));
        assertTrue(m.canCraft(0));
    }

    @Test
    void randomizedAgainstBruteForce() {
        SyntheticRecipes syn = new SyntheticRecipes(42, 10_000, 3000);
        CraftabilityState st = new CraftabilityState(syn.index);
        ExactMatcher m = new ExactMatcher(st);
        Random rnd = new Random(7);
        int[] ids = new int[46];
        int[] am = new int[46];
        for (int step = 0; step < 60; step++) {
            int n = rnd.nextInt(46);
            int[] counts = new int[syn.itemCount];
            for (int i = 0; i < n; i++) {
                ids[i] = rnd.nextDouble() < 0.5 ? rnd.nextInt(60) : rnd.nextInt(syn.itemCount);
                am[i] = 1 + rnd.nextInt(5);
                counts[ids[i]] += am[i];
            }
            st.update(ids, am, n);
            int cand = 0;
            for (int r = 0; r < syn.index.recipeCount; r++) {
                boolean expected = syn.bruteCandidate(r, counts);
                assertEquals(expected, st.isCandidate(r), "candidate mismatch, step " + step + " recipe " + r);
                if (expected) {
                    cand++;
                    assertEquals(syn.bruteExact(r, counts), m.canCraft(r), "exact mismatch, step " + step + " recipe " + r);
                }
            }
            assertEquals(cand, st.candidateCount());
        }
    }

    @Test
    void benchmarkCascade() {
        SyntheticRecipes syn = new SyntheticRecipes(1, 100_000, 30_000);
        RecipeIndex idx = syn.index;
        Random rnd = new Random(3);
        int[] ids = new int[46];
        int[] am = new int[46];
        for (int i = 0; i < 46; i++) {
            ids[i] = i < 20 ? rnd.nextInt(200) : rnd.nextInt(idx.itemCount);
            am[i] = 1 + rnd.nextInt(64);
        }
        long fullBest = Long.MAX_VALUE;
        long deltaBest = Long.MAX_VALUE;
        long exactBest = Long.MAX_VALUE;
        int candidates = 0;
        for (int round = 0; round < 15; round++) {
            CraftabilityState st = new CraftabilityState(idx);
            ExactMatcher m = new ExactMatcher(st);
            long t0 = System.nanoTime();
            st.update(ids, am, 46);
            long t1 = System.nanoTime();
            // typical delta: one item type swapped
            int old = ids[45];
            ids[45] = rnd.nextInt(idx.itemCount);
            st.update(ids, am, 46);
            long t2 = System.nanoTime();
            ids[45] = old;
            // exact check of a page (first 20 candidates)
            int checked = 0;
            long t3 = System.nanoTime();
            for (int r = 0; r < idx.recipeCount && checked < 20; r++) {
                if (st.isCandidate(r)) {
                    m.canCraft(r);
                    checked++;
                }
            }
            long t4 = System.nanoTime();
            fullBest = Math.min(fullBest, t1 - t0);
            deltaBest = Math.min(deltaBest, t2 - t1);
            exactBest = Math.min(exactBest, t4 - t3);
            candidates = st.candidateCount();
        }
        System.out.printf("[bench] recipes=%d ings=%d mem=%.1fMB casc.full=%.3fms casc.delta=%.3fms exact.page=%.3fms candidates=%d%n",
                idx.recipeCount, idx.ingredientCount, idx.estimateBytes() / 1048576.0,
                fullBest / 1e6, deltaBest / 1e6, exactBest / 1e6, candidates);
        assertTrue(fullBest < 50_000_000L, "casc.full target < 50ms");
        assertTrue(deltaBest < 5_000_000L, "casc.delta target < 5ms");
    }
}
