package org.overengineer.fastcraftbook.state;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** M38: what the tooltip of a recipe that cannot be crafted names as missing. */
class ExactMatcherMissingTest {
    private static final int PLATE = 1, BARREL = 2, OAK = 3, BIRCH = 4, RESULT = 9;
    private static final int POTION = 5, WATER = 20; // WATER: a component variant of POTION

    private RecipeIndex idx;
    private CraftabilityState st;
    private ExactMatcher m;

    private void recipe(int[][] slots, boolean[] alwaysSat, int[] amounts) {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(new RecipeInput(c, slots, alwaysSat, amounts, RESULT, 1, RESULT, "r", "m", "c|m:r", null, true, true, false));
        idx = b.build(30);
        st = new CraftabilityState(idx);
        int[] base = {POTION};
        m = new ExactMatcher(st, WATER, base);
    }

    private void inv(int... itemsAndAmounts) {
        int n = itemsAndAmounts.length / 2;
        int[] ids = new int[n];
        int[] amounts = new int[n];
        for (int i = 0; i < n; i++) {
            ids[i] = itemsAndAmounts[2 * i];
            amounts[i] = itemsAndAmounts[2 * i + 1];
        }
        st.update(ids, amounts, n);
    }

    /** "need/missing" of the ingredient that accepts the item, or null if it is not missing. */
    private String of(int item) {
        for (ExactMatcher.Missing x : m.missing(0)) {
            if (idx.ingredientContainsItem(x.ingredient(), item)) {
                return x.need() + "/" + x.missing();
            }
        }
        return null;
    }

    @Test
    void nothingAtHandNamesEverythingOnce() {
        recipe(new int[][]{{PLATE}, {BARREL}, {PLATE}}, null, new int[]{1, 1, 3});
        assertEquals(2, m.missing(0).size(), "equal ingredients are one entry");
        assertEquals("4/4", of(PLATE));
        assertEquals("1/1", of(BARREL));
    }

    @Test
    void amountsThatAreTooSmall() {
        recipe(new int[][]{{PLATE}, {BARREL}, {PLATE}}, null, new int[]{1, 1, 3});
        inv(PLATE, 1, BARREL, 5);
        assertEquals("4/3", of(PLATE));
        assertEquals(1, m.missing(0).size(), "what is there is not named");
        inv(PLATE, 4, BARREL, 1);
        assertEquals(List.of(), m.missing(0));
        assertTrue(m.canCraft(0));
    }

    @Test
    void twoIngredientsThatWantTheSameItem() {
        recipe(new int[][]{{OAK}, {OAK, BIRCH}}, null, new int[]{2, 2});
        inv(OAK, 3);
        assertEquals(1, m.missing(0).stream().mapToInt(ExactMatcher.Missing::missing).sum(), "three of four are there");
        inv(OAK, 2, BIRCH, 1);
        assertEquals("2/1", of(BIRCH));
        assertEquals(1, m.missing(0).size());
    }

    @Test
    void variantsCountForThePlainItem() {
        recipe(new int[][]{{POTION}}, null, new int[]{3});
        inv(POTION, 1, WATER, 1); // one water bottle, reported under both ids
        assertEquals("3/2", of(POTION));
    }

    @Test
    void anIngredientThatCannotBeCheckedIsNotNamed() {
        recipe(new int[][]{{}, {PLATE}}, new boolean[]{true, false}, null);
        assertEquals(1, m.missing(0).size());
        assertEquals("1/1", of(PLATE));
        assertFalse(m.check(0), "the normal check still works after it");
    }

    @Test
    void howOftenARecipeCanBeCrafted() {
        recipe(new int[][]{{PLATE}, {BARREL}, {PLATE}}, null, new int[]{1, 1, 3});
        assertEquals(0, m.maxCrafts(0, 100));
        inv(PLATE, 23, BARREL, 9);
        assertEquals(5, m.maxCrafts(0, 100));
        assertEquals(3, m.maxCrafts(0, 3), "not more than asked for");
        assertTrue(m.check(0), "a check after it asks for one craft again");
        inv(PLATE, 4, BARREL, 1);
        assertEquals(1, m.maxCrafts(0, 100));
        // two ingredients that compete for the same items
        recipe(new int[][]{{OAK, BIRCH}, {OAK}}, null, new int[]{1, 1});
        inv(OAK, 6, BIRCH, 2);
        assertEquals(4, m.maxCrafts(0, 100), "4 oak for the second slot, 2 oak and 2 birch for the first");
    }
}
