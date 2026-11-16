package org.overengineer.fastcraftbook.state;

import org.overengineer.fastcraftbook.index.RecipeIndex;

/**
 * The inventory cascade (plan section 5.1).
 *
 * <p>An ingredient flips at most once per distinct item type change, so the total work of a
 * full build-up is bounded by the posting lists of the ingredients that become satisfied; a
 * typical delta costs microseconds.
 */
final class Cascade {
    private Cascade() {
    }

    static void onDistinctItemAdded(CraftabilityState st, int item) {
        RecipeIndex idx = st.index;
        short[] support = st.ingredientSupport;
        short[] satisfied = st.recipeSatisfied;
        short[] required = idx.recipeIngCount;
        long[] cand = st.candidates;
        int[] ingRecipeOffsets = idx.ingRecipeOffsets;
        int[] ingRecipeValues = idx.ingRecipeValues;
        for (int k = idx.itemIngOffsets[item], end = idx.itemIngOffsets[item + 1]; k < end; k++) {
            int ing = idx.itemIngValues[k];
            if (++support[ing] == 1) {
                for (int j = ingRecipeOffsets[ing], jEnd = ingRecipeOffsets[ing + 1]; j < jEnd; j++) {
                    int r = ingRecipeValues[j];
                    if (++satisfied[r] == required[r]) {
                        cand[r >>> 6] |= 1L << r;
                        st.candidateCount++;
                    }
                }
            }
        }
    }

    static void onDistinctItemRemoved(CraftabilityState st, int item) {
        RecipeIndex idx = st.index;
        short[] support = st.ingredientSupport;
        short[] satisfied = st.recipeSatisfied;
        short[] required = idx.recipeIngCount;
        long[] cand = st.candidates;
        int[] ingRecipeOffsets = idx.ingRecipeOffsets;
        int[] ingRecipeValues = idx.ingRecipeValues;
        for (int k = idx.itemIngOffsets[item], end = idx.itemIngOffsets[item + 1]; k < end; k++) {
            int ing = idx.itemIngValues[k];
            if (--support[ing] == 0) {
                for (int j = ingRecipeOffsets[ing], jEnd = ingRecipeOffsets[ing + 1]; j < jEnd; j++) {
                    int r = ingRecipeValues[j];
                    if (satisfied[r]-- == required[r]) {
                        cand[r >>> 6] &= ~(1L << r);
                        st.candidateCount--;
                    }
                }
            }
        }
    }
}
