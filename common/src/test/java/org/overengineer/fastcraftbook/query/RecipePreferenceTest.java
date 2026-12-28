package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.index.RecipeRank;

import static org.junit.jupiter.api.Assertions.*;

class RecipePreferenceTest {
    @AfterEach
    void clear() {
        RecipePreference.clear();
    }

    private static RecipeInput recipe(int cat, int result, String modId, String key) {
        return new RecipeInput(cat, new int[][]{{1}}, null, null, result, 1, result, "r", modId, key, null, true, true, false);
    }

    @Test
    void namespaceOfTheRecipeIdInAKey() {
        assertEquals("minecraft", RecipeRank.recipeNamespace("minecraft:crafting|minecraft:stick"));
        assertEquals("pack", RecipeRank.recipeNamespace("minecraft:crafting|pack:sticks_from_logs"));
        assertEquals("pack", RecipeRank.recipeNamespace("c|pack:a/b"), "a path with slashes");
        assertEquals("", RecipeRank.recipeNamespace(null));
        assertEquals("", RecipeRank.recipeNamespace("c|nocolon"));
        assertEquals("", RecipeRank.recipeNamespace("nocolon"));
    }

    @Test
    void theItemOwnRecipeIsThePreferredOne() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("minecraft:crafting");
        b.add(recipe(c, 5, "minecraft", "minecraft:crafting|minecraft:stick")); // 0: the item's own
        b.add(recipe(c, 5, "minecraft", "minecraft:crafting|pack:sticks_from_logs")); // 1: an extra recipe of a pack
        b.add(recipe(c, 6, "minecraft", null)); // 2: no key
        RecipeIndex idx = b.build(10);
        assertEquals(RecipeRank.OWN, RecipePreference.rank(idx, 0));
        assertEquals(RecipeRank.OTHER, RecipePreference.rank(idx, 1));
        assertEquals(RecipeRank.OTHER, RecipePreference.rank(idx, 2));
        assertEquals(RecipeRank.OWN, RecipePreference.rank(idx, 0), "the cached answer is the same");
    }

    @Test
    void aNewIndexDropsTheCache() {
        RecipeIndexBuilder a = new RecipeIndexBuilder();
        a.add(recipe(a.category("c"), 5, "minecraft", "c|minecraft:x"));
        RecipeIndex first = a.build(10);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        b.add(recipe(b.category("c"), 5, "minecraft", "c|other:x"));
        RecipeIndex second = b.build(10);
        assertEquals(RecipeRank.OWN, RecipePreference.rank(first, 0));
        assertEquals(RecipeRank.OTHER, RecipePreference.rank(second, 0), "another index is not answered from the old one's cache");
    }

    /** Create's item vault and Create Connected's item silo: made from materials, or turned into each other. */
    @Test
    void conversionsComeLast() {
        int plate = 1, barrel = 2, silo = 5, vault = 6, dye = 7;
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(make(c, vault, 1, "create", "c|create:clear_vault", vault));                 // 0: from itself
        b.add(make(c, vault, 1, "create", "c|connected:vault_from_conversion", silo));     // 1
        b.add(make(c, vault, 1, "create", "c|pack:vault", plate, dye));                    // 2
        b.add(make(c, vault, 1, "create", "c|create:item_vault", plate, barrel, plate));   // 3
        b.add(make(c, silo, 1, "connected", "c|connected:silo_from_conversion", vault));   // 4
        b.add(make(c, silo, 1, "connected", "c|connected:item_silo", plate, barrel, plate)); // 5
        b.add(make(c, dye, 2, "m", "c|m:duplicate", dye, plate));                          // 6: one more dye
        b.add(make(c, barrel, 1, "m", "c|m:barrel", plate));                               // 7: no way back
        RecipeIndex idx = b.build(10);
        assertArrayEquals(new int[]{7, 5, 4, 3, 2, 0, 1, 6}, idx.categoryOrder[c],
                "per item: its own recipe, other ones, conversions");
        assertEquals(RecipeRank.OWN, RecipePreference.rank(idx, 6), "yields more than it takes: no conversion");
        assertEquals(RecipeRank.OWN, RecipePreference.rank(idx, 7), "one to one without a way back: no conversion");
        int g = idx.recipeGroup[3];
        assertArrayEquals(new int[]{3, 2, 0, 1},
                java.util.Arrays.copyOfRange(idx.groupMembers, idx.groupOffsets[g], idx.groupOffsets[g + 1]),
                "the groups have the same order");
    }

    private static RecipeInput make(int cat, int result, int count, String modId, String key, int... items) {
        int[][] slots = java.util.Arrays.stream(items).mapToObj(i -> new int[]{i}).toArray(int[][]::new);
        return new RecipeInput(cat, slots, null, null, result, count, result, "r", modId, key, null, true, true, false);
    }
}
