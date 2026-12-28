package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeRank;

/**
 * Which of several recipes for the same result is preferred ({@link RecipeRank}: the item's own recipe, then extra
 * ones, conversions last), remembered per recipe. Headless; client thread only.
 */
public final class RecipePreference {
    private static RecipeIndex cachedFor;
    private static byte[] ranks; // per recipe: 0 unknown, else rank + 1

    private RecipePreference() {
    }

    /** The recipe's {@link RecipeRank}: lower is preferred. */
    public static int rank(RecipeIndex idx, int r) {
        if (cachedFor != idx) {
            cachedFor = idx;
            ranks = new byte[idx.recipeCount];
        }
        if (ranks[r] == 0) {
            ranks[r] = (byte) (RecipeRank.of(idx, r) + 1);
        }
        return ranks[r] - 1;
    }

    /** Drops the cache (new index or logout). */
    public static void clear() {
        cachedFor = null;
        ranks = null;
    }
}
