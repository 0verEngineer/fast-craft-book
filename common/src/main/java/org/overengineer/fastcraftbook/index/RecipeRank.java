package org.overengineer.fastcraftbook.index;

import java.util.Arrays;

/**
 * Which of several recipes for the same result comes first: the item's own recipe (recipe id namespace = item
 * namespace, e.g. minecraft:stick from planks), then extra recipes a pack or another mod adds (16 sticks from logs),
 * and last the ones that make nothing new: recipes that use up the item they make (a recolored or cleared one), and
 * conversions back and forth between two items (Create Connected: item vault to item silo and back). Headless.
 */
public final class RecipeRank {
    public static final byte OWN = 0;
    public static final byte OTHER = 1;
    public static final byte CONVERSION = 2;

    private RecipeRank() {
    }

    public static byte of(RecipeIndex idx, int r) {
        if (isConversion(idx, r)) {
            return CONVERSION;
        }
        return recipeNamespace(idx.recipeKey[r]).equals(idx.recipeModId[r]) ? OWN : OTHER;
    }

    /** True if the recipe makes nothing new: it uses up its own result, or one recipe turns it back one for one. */
    static boolean isConversion(RecipeIndex idx, int r) {
        int result = idx.recipeResultItem[r];
        if (result < 0) {
            return false;
        }
        int from = idx.recipeSlotOffsets[r];
        int to = idx.recipeSlotOffsets[r + 1];
        for (int s = from; s < to; s++) {
            if (idx.recipeSlotAmount[s] >= idx.recipeResultCount[r]
                    && idx.ingredientContainsItem(idx.recipeSlotIng[s], result)) {
                return true;
            }
        }
        if (!isOneToOne(idx, r)) {
            return false;
        }
        int ing = idx.recipeSlotIng[from];
        for (int k = idx.ingItemOffsets[ing]; k < idx.ingItemOffsets[ing + 1]; k++) {
            if (turnsInto(idx, idx.categoryOrder[idx.recipeCategoryId[r]], result, idx.ingItemValues[k])) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOneToOne(RecipeIndex idx, int r) {
        int s = idx.recipeSlotOffsets[r];
        return idx.recipeSlotOffsets[r + 1] - s == 1 && idx.recipeSlotAmount[s] == 1 && idx.recipeResultCount[r] == 1;
    }

    /** True if a one to one recipe of the category (its order is by result item) makes {@code to} from {@code from}. */
    private static boolean turnsInto(RecipeIndex idx, int[] order, int from, int to) {
        int lo = 0;
        int hi = order.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            int item = idx.recipeResultItem[order[mid]];
            if (item >= 0 && item < to) lo = mid + 1; // recipes without an item result are last
            else hi = mid;
        }
        for (; lo < order.length && idx.recipeResultItem[order[lo]] == to; lo++) {
            int r = order[lo];
            if (isOneToOne(idx, r) && idx.ingredientContainsItem(idx.recipeSlotIng[idx.recipeSlotOffsets[r]], from)) {
                return true;
            }
        }
        return false;
    }

    /** Sorts the recipes of each result item in a category's order by rank; stable, only runs of several are looked at. */
    static void sortSameResults(RecipeIndex idx, int[] order) {
        for (int start = 0, end; start < order.length; start = end) {
            int item = idx.recipeResultItem[order[start]];
            end = start + 1;
            while (end < order.length && idx.recipeResultItem[order[end]] == item) end++;
            if (item < 0 || end - start < 2) {
                continue;
            }
            int[] run = Arrays.copyOfRange(order, start, end);
            byte[] ranks = new byte[run.length];
            for (int i = 0; i < run.length; i++) {
                ranks[i] = of(idx, run[i]);
            }
            int n = start;
            for (byte rank = OWN; rank <= CONVERSION; rank++) {
                for (int i = 0; i < run.length; i++) {
                    if (ranks[i] == rank) order[n++] = run[i];
                }
            }
        }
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
}
