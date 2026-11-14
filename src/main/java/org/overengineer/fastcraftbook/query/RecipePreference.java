package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;

/**
 * Which of several recipes for the same result is preferred: the item's own recipe (recipe id
 * namespace = item namespace, e.g. minecraft:stick from planks) before extra recipes a pack adds
 * for the same result (e.g. 16 sticks from logs). Headless; client thread only.
 */
public final class RecipePreference {
    private static RecipeIndex cachedFor;
    private static byte[] own; // per recipe: 0 unknown, 1 own recipe, 2 not

    private RecipePreference() {
    }

    public static boolean isOwnRecipe(RecipeIndex idx, int r) {
        if (cachedFor != idx) {
            cachedFor = idx;
            own = new byte[idx.recipeCount];
        }
        if (own[r] == 0) {
            own[r] = (byte) (recipeNamespace(idx.recipeKey[r]).equals(idx.recipeModId[r]) ? 1 : 2);
        }
        return own[r] == 1;
    }

    /** Namespace of the recipe id in a key "category uid|namespace:path", or "" without one. */
    public static String recipeNamespace(String key) {
        if (key == null) {
            return "";
        }
        int bar = key.lastIndexOf('|');
        int colon = key.indexOf(':', bar + 1);
        return colon < 0 ? "" : key.substring(bar + 1, colon);
    }

    /** Drops the cache (new index or logout). */
    public static void clear() {
        cachedFor = null;
        own = null;
    }
}
