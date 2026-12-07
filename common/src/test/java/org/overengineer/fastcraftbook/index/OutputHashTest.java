package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.IntToLongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutputHashTest {
    /** Item "names": the hash of a name, whatever the numeric id is. */
    private static final String[] NAMES = {"minecraft:stick", "minecraft:oak_log", "minecraft:iron_ingot", "mod:gear", "mod:plate"};

    /** Item hashes when name n has the numeric id {@code idOfName[n]}. */
    private static IntToLongFunction items(int[] idOfName) {
        long[] byId = new long[NAMES.length];
        for (int n = 0; n < NAMES.length; n++) {
            byId[idOfName[n]] = CategoryHashes.hash(NAMES[n]);
        }
        return id -> byId[id];
    }

    private static final IntToLongFunction IDS = items(new int[]{0, 1, 2, 3, 4});

    private static RecipeInput recipe(String key, int[][] slots, int[] amounts, int result, int count) {
        return new RecipeInput(0, slots, new boolean[slots.length], amounts, result, count, 0, "x", "mod", key, null, true, true,
                false);
    }

    private static OutputHashes category(List<RecipeInput> recipes, IntToLongFunction item) {
        OutputHashes h = new OutputHashes(1);
        h.done(0);
        for (RecipeInput r : recipes) {
            h.add(0, OutputHash.element(r, item));
        }
        return h;
    }

    private static List<RecipeInput> sample() {
        List<RecipeInput> l = new ArrayList<>();
        l.add(recipe("mod:press|a", new int[][]{{2}, {3, 4}}, new int[]{1, 2}, 0, 4));
        l.add(recipe("mod:press|b", new int[][]{{1}}, new int[]{1}, 0, 8));
        l.add(recipe("mod:press|c", new int[][]{{0, 1}, {2}, {4}}, new int[]{3, 1, 1}, 3, 1));
        return l;
    }

    private static boolean same(OutputHashes x, OutputHashes y) {
        return x.hashA(0) == y.hashA(0) && x.hashB(0) == y.hashB(0);
    }

    @Test
    void doesNotDependOnTheOrderOfTheRecipes() {
        List<RecipeInput> l = sample();
        OutputHashes a = category(l, IDS);
        Random rnd = new Random(7);
        for (int i = 0; i < 20; i++) {
            List<RecipeInput> shuffled = new ArrayList<>(l);
            Collections.shuffle(shuffled, rnd);
            assertTrue(same(a, category(shuffled, IDS)));
        }
    }

    @Test
    void doesNotDependOnNumericItemIds() {
        // the same recipes with every item under another id: the hash goes by the names
        int[] newId = {3, 0, 4, 1, 2};
        List<RecipeInput> renumbered = new ArrayList<>();
        for (RecipeInput r : sample()) {
            int[][] slots = new int[r.slotItems().length][];
            for (int s = 0; s < slots.length; s++) {
                slots[s] = java.util.Arrays.stream(r.slotItems()[s]).map(id -> newId[id]).toArray();
            }
            renumbered.add(recipe(r.key(), slots, r.slotAmounts(), newId[r.resultItem()], r.resultCount()));
        }
        assertTrue(same(category(sample(), IDS), category(renumbered, items(newId))));
    }

    @Test
    void doesNotDependOnTheOrderOfSlotsOrAlternatives() {
        RecipeInput a = recipe("k", new int[][]{{1, 2}, {3}}, new int[]{2, 5}, 0, 1);
        RecipeInput b = recipe("k", new int[][]{{3}, {2, 1}}, new int[]{5, 2}, 0, 1);
        assertEquals(OutputHash.element(a, IDS), OutputHash.element(b, IDS));
    }

    @Test
    void aChangeToSlotAmountOrResultChangesIt() {
        long base = OutputHash.element(recipe("k", new int[][]{{1}, {2}}, new int[]{1, 1}, 0, 1), IDS);
        List<RecipeInput> changed = List.of(
                recipe("k", new int[][]{{1}, {3}}, new int[]{1, 1}, 0, 1), // another item in a slot
                recipe("k", new int[][]{{1}, {2, 3}}, new int[]{1, 1}, 0, 1), // another alternative
                recipe("k", new int[][]{{1}, {2}}, new int[]{1, 2}, 0, 1), // another amount
                recipe("k", new int[][]{{1}, {2}}, new int[]{1, 1}, 4, 1), // another result
                recipe("k", new int[][]{{1}, {2}}, new int[]{1, 1}, 0, 2), // another result count
                recipe("k", new int[][]{{1}, {2}, {2}}, new int[]{1, 1, 1}, 0, 1), // another slot
                recipe("other", new int[][]{{1}, {2}}, new int[]{1, 1}, 0, 1)); // another key
        for (RecipeInput r : changed) {
            assertNotEquals(base, OutputHash.element(r, IDS));
        }
        RecipeInput flagged = new RecipeInput(0, new int[][]{{1}, {2}}, new boolean[]{false, true}, new int[]{1, 1}, 0, 1, 0, "x",
                "mod", "k", null, true, true, false);
        assertNotEquals(base, OutputHash.element(flagged, IDS));
        RecipeInput keyed = new RecipeInput(0, new int[][]{{1}, {2}}, new boolean[2], new int[]{1, 1}, 0, 1, 77, "x", "mod", "k",
                null, true, true, false);
        assertEquals(base, OutputHash.element(keyed, IDS), "the result key is not part of it: components of results vary between sessions");
    }

    @Test
    void aCategoryThatLostOrGainedARecipeDiffers() {
        List<RecipeInput> l = sample();
        OutputHashes all = category(l, IDS);
        assertFalse(same(all, category(l.subList(0, 2), IDS)));
        OutputHashes skipped = category(l, IDS);
        skipped.add(0, OutputHash.skipped("mod:press|d"));
        assertFalse(same(all, skipped));
    }

    @Test
    void aStoredHashMatchesTheOneItCameFrom() {
        OutputHashes read = category(sample(), IDS);
        OutputHashes loaded = new OutputHashes(1);
        loaded.put(0, read.hashA(0), read.hashB(0));
        assertTrue(loaded.matches(0, read.hashA(0), read.hashB(0)));
        assertTrue(read.matches(0, loaded.hashA(0), loaded.hashB(0)));
        // a file without one (zeros) never matches
        OutputHashes none = new OutputHashes(1);
        none.put(0, 0, 0);
        assertFalse(none.has(0));
        assertFalse(read.matches(0, none.hashA(0), none.hashB(0)));
    }
}
