package org.overengineer.fastcraftbook.index;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class RecipeIndexBuilderTest {

    static RecipeInput recipe(int cat, int result, int[]... slots) {
        return new RecipeInput(cat, slots, null, null, result, 1, result, "r" + result, "test", "test:r" + result,
                null, true, true, false);
    }

    @Test
    void differentResultsWithAnEqualHashAreNotGrouped() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        // result items 10 and 11 with the same 32-bit result hash (a hash collision)
        b.add(new RecipeInput(c, new int[][]{{1}}, null, null, 10, 1, 777, "a", "m", null, null, true, true, false));
        b.add(new RecipeInput(c, new int[][]{{2}}, null, null, 11, 1, 777, "b", "m", null, null, true, true, false));
        RecipeIndex idx = b.build(20);
        assertNotEquals(idx.recipeGroup[0], idx.recipeGroup[1]);
        assertNotEquals(idx.recipeMergeGroup[0], idx.recipeMergeGroup[1]);
    }

    @Test
    void internsIngredientsByItemSetIgnoringOrderAndDuplicates() {
        IngredientInterner interner = new IngredientInterner();
        int a = interner.intern(new int[]{3, 1, 2}, false);
        int b = interner.intern(new int[]{1, 2, 3, 3}, false);
        int c = interner.intern(new int[]{1, 2}, false);
        int d = interner.intern(new int[]{1, 2, 3}, true);
        assertEquals(a, b);
        assertNotEquals(a, c);
        assertNotEquals(a, d, "always-satisfied ingredients are interned separately");
        assertArrayEquals(new int[]{1, 2, 3}, interner.itemsOf(a));
    }

    @Test
    void emptyIngredientIsAlwaysSatisfied() {
        IngredientInterner interner = new IngredientInterner();
        int e = interner.intern(new int[0], false);
        int n = interner.intern(null, false);
        assertEquals(e, n);
        assertTrue(interner.isAlwaysSat(e));
    }

    @Test
    void buildsConsistentCsr() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int cat = b.category("minecraft:crafting");
        // r0: 3x planks(1|2) + 2x stick(5)
        b.add(recipe(cat, 10, new int[]{1, 2}, new int[]{2, 1}, new int[]{1, 2}, new int[]{5}, new int[]{5}));
        // r1: stick only
        b.add(recipe(cat, 11, new int[]{5}));
        // r2: unresolvable slot + planks
        b.add(recipe(cat, 12, null, new int[]{1, 2}));
        RecipeIndex idx = b.build(20);

        assertEquals(3, idx.recipeCount);
        assertEquals(20, idx.itemCount);
        assertEquals(2, idx.recipeIngCount[0], "distinct ingredients, not slots");
        assertEquals(1, idx.recipeIngCount[1]);
        assertEquals(1, idx.recipeIngCount[2], "always-satisfied ingredient not counted");
        assertEquals(5, idx.recipeSlotOffsets[1] - idx.recipeSlotOffsets[0], "slots kept with duplicates");

        // item 5 (stick) -> one ingredient -> recipes 0 and 1, each once
        int[] ings = slice(idx.itemIngOffsets, idx.itemIngValues, 5);
        assertEquals(1, ings.length);
        assertArrayEquals(new int[]{0, 1}, slice(idx.ingRecipeOffsets, idx.ingRecipeValues, ings[0]));

        // planks ingredient is used by r0 and r2, each exactly once
        int planks = slice(idx.itemIngOffsets, idx.itemIngValues, 1)[0];
        assertArrayEquals(new int[]{0, 2}, slice(idx.ingRecipeOffsets, idx.ingRecipeValues, planks));
        assertTrue(idx.ingredientContainsItem(planks, 2));
        assertFalse(idx.ingredientContainsItem(planks, 5));

        assertArrayEquals(new int[]{0, 1, 2}, idx.categoryOrder[cat]);
    }

    @Test
    void itemSpaceGrowsWithSeenIds() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int cat = b.category("c");
        b.add(recipe(cat, 99, new int[]{50}));
        RecipeIndex idx = b.build(10);
        assertEquals(100, idx.itemCount);
    }

    static int[] slice(int[] off, int[] val, int i) {
        return Arrays.copyOfRange(val, off[i], off[i + 1]);
    }
}
