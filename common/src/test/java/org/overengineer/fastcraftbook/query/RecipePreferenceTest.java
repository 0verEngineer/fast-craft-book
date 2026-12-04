package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;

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
        assertEquals("minecraft", RecipePreference.recipeNamespace("minecraft:crafting|minecraft:stick"));
        assertEquals("pack", RecipePreference.recipeNamespace("minecraft:crafting|pack:sticks_from_logs"));
        assertEquals("pack", RecipePreference.recipeNamespace("c|pack:a/b"), "a path with slashes");
        assertEquals("", RecipePreference.recipeNamespace(null));
        assertEquals("", RecipePreference.recipeNamespace("c|nocolon"));
        assertEquals("", RecipePreference.recipeNamespace("nocolon"));
    }

    @Test
    void theItemOwnRecipeIsThePreferredOne() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("minecraft:crafting");
        b.add(recipe(c, 5, "minecraft", "minecraft:crafting|minecraft:stick")); // 0: the item's own
        b.add(recipe(c, 5, "minecraft", "minecraft:crafting|pack:sticks_from_logs")); // 1: an extra recipe of a pack
        b.add(recipe(c, 6, "minecraft", null)); // 2: no key
        RecipeIndex idx = b.build(10);
        assertTrue(RecipePreference.isOwnRecipe(idx, 0));
        assertFalse(RecipePreference.isOwnRecipe(idx, 1));
        assertFalse(RecipePreference.isOwnRecipe(idx, 2));
        assertTrue(RecipePreference.isOwnRecipe(idx, 0), "the cached answer is the same");
    }

    @Test
    void aNewIndexDropsTheCache() {
        RecipeIndexBuilder a = new RecipeIndexBuilder();
        a.add(recipe(a.category("c"), 5, "minecraft", "c|minecraft:x"));
        RecipeIndex first = a.build(10);
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        b.add(recipe(b.category("c"), 5, "minecraft", "c|other:x"));
        RecipeIndex second = b.build(10);
        assertTrue(RecipePreference.isOwnRecipe(first, 0));
        assertFalse(RecipePreference.isOwnRecipe(second, 0), "another index is not answered from the old one's cache");
    }
}
