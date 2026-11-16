package org.overengineer.fastcraftbook.index;

/**
 * One recipe as handed to {@link RecipeIndexBuilder}, already reduced to item ids.
 *
 * @param category      category id from {@link RecipeIndexBuilder#category(String)}
 * @param slotItems     per input slot the accepted item ids; {@code null} or empty = unresolvable
 * @param slotAlwaysSat per input slot whether the item list is unreliable (custom ingredient,
 *                      non-item alternatives); may be {@code null} = all reliable
 * @param slotAmounts   per input slot the required count; may be {@code null} = all 1
 * @param resultItem    item id of the (first) output or {@link RecipeIndex#NO_ITEM}
 * @param resultCount   output count
 * @param resultKey     hash of output item + components, count ignored
 * @param searchName    lowercase display name of the output, used for search
 * @param modId         namespace of the recipe / output
 * @param key           stable key for persistence, may be null
 * @param handle        JEI recipe object
 * @param fits2x2       recipe can be crafted in a 2x2 grid (true for non-grid recipes)
 * @param fits3x3       recipe can be crafted in a 3x3 grid (true for non-grid recipes)
 * @param approximated  slot structure is a flat union (fallback path 4)
 */
public record RecipeInput(
        int category,
        int[][] slotItems,
        boolean[] slotAlwaysSat,
        int[] slotAmounts,
        int resultItem,
        int resultCount,
        int resultKey,
        String searchName,
        String modId,
        String key,
        Object handle,
        boolean fits2x2,
        boolean fits3x3,
        boolean approximated
) {
}
