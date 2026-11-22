package org.overengineer.fastcraftbook.index;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/**
 * Takes the recipes of unchanged categories from a cached index into a new build.
 *
 * <p>The cached index was built in another session: its item ids are remapped to the current
 * ones ({@code itemRemap}: old id to current id, negative if the item is gone; numeric ids are not
 * stable between starts in packs whose mods register items in a nondeterministic order), and its
 * recipes are mapped to the viewer's current positions by their key (recipes without a key keep
 * their saved position, which their element hash covers). A category that cannot be mapped
 * completely is not taken at all and is read from the viewer instead. Within a category the
 * recipes are added in their current position order, so the result is the same as a fresh build.
 *
 * <p>Headless; runs on the index thread.
 */
public final class CachedRecipes {
    private static final int[] GONE = new int[0];

    private final RecipeIndex cached;
    private final int[] savedPositions;
    private final IntUnaryOperator itemRemap;
    /** Cached ingredient -> its items with current ids (null: not mapped yet, GONE: an item is gone). */
    private final int[][] ingItems;
    /** Cached ingredient -> ingredient id in the new builder (-1: not interned yet). */
    private final int[] ingNew;
    private final int[] itemNew;
    private RecipeIndexBuilder internedFor;

    /**
     * @param savedPositions per cached recipe its position in its category when it was saved
     * @param itemRemap      old item id (plain or variant) to current id, negative if it is gone
     */
    public CachedRecipes(RecipeIndex cached, int[] savedPositions, IntUnaryOperator itemRemap) {
        if (savedPositions.length != cached.recipeCount) {
            throw new IllegalArgumentException("positions " + savedPositions.length + " for " + cached.recipeCount + " recipes");
        }
        this.cached = cached;
        this.savedPositions = savedPositions;
        this.itemRemap = itemRemap;
        this.ingItems = new int[cached.ingredientCount][];
        this.ingNew = new int[cached.ingredientCount];
        Arrays.fill(ingNew, -1);
        this.itemNew = new int[cached.itemCount];
        Arrays.fill(itemNew, Integer.MIN_VALUE);
    }

    public RecipeIndex index() {
        return cached;
    }

    /**
     * Adds the recipes of cached category {@code category} to {@code builder} under {@code catId},
     * mapped to the current positions, and records each recipe's position in
     * {@code positions[recipeId]}. Adds nothing if the category cannot be mapped completely.
     *
     * @param currentKeys per current position the recipe's key, null for a recipe without one
     * @param handleAt    current position to the viewer's recipe object
     * @return the number of recipes added, or -1 if the category must be read again
     */
    public int addCategory(int category, String[] currentKeys, int catId, RecipeIndexBuilder builder,
                           IntFunction<Object> handleAt, int[] positions) {
        if (internedFor != builder) {
            internedFor = builder;
            Arrays.fill(ingNew, -1);
        }
        int[] members = cached.categoryOrder[category];
        // cached recipes in their saved order, so that recipes with the same key map in order
        long[] bySaved = new long[members.length];
        for (int i = 0; i < members.length; i++) {
            bySaved[i] = ((long) savedPositions[members[i]] << 32) | members[i];
        }
        Arrays.sort(bySaved);

        Map<String, Object> free = new HashMap<>();
        for (int pos = 0; pos < currentKeys.length; pos++) {
            String k = currentKeys[pos];
            if (k != null) {
                Object prev = free.putIfAbsent(k, pos);
                if (prev != null) {
                    ArrayDeque<Integer> queue;
                    if (prev instanceof Integer first) {
                        queue = new ArrayDeque<>();
                        queue.add(first);
                        free.put(k, queue);
                    } else {
                        @SuppressWarnings("unchecked") ArrayDeque<Integer> q = (ArrayDeque<Integer>) prev;
                        queue = q;
                    }
                    queue.add(pos);
                }
            }
        }
        boolean[] used = new boolean[currentKeys.length];
        long[] byCurrent = new long[members.length];
        for (int i = 0; i < bySaved.length; i++) {
            int r = (int) bySaved[i];
            int pos = position(r, free, currentKeys);
            if (pos < 0 || used[pos] || !mappable(r)) {
                return -1;
            }
            used[pos] = true;
            byCurrent[i] = ((long) pos << 32) | r;
        }
        Arrays.sort(byCurrent);
        for (long e : byCurrent) {
            int r = (int) e;
            int pos = (int) (e >>> 32);
            int from = cached.recipeSlotOffsets[r];
            int to = cached.recipeSlotOffsets[r + 1];
            int[] ings = new int[to - from];
            int[] amounts = new int[to - from];
            for (int s = from; s < to; s++) {
                int ing = cached.recipeSlotIng[s];
                if (ingNew[ing] < 0) {
                    ingNew[ing] = builder.intern(ingItems[ing], cached.ingAlwaysSat[ing]);
                }
                ings[s - from] = ingNew[ing];
                amounts[s - from] = cached.recipeSlotAmount[s];
            }
            int result = cached.recipeResultItem[r];
            int id = builder.addInterned(catId, ings, amounts, result == RecipeIndex.NO_ITEM ? result : item(result),
                    cached.recipeResultCount[r], cached.recipeResultKey[r], cached.recipeSearchName[r], cached.recipeModId[r],
                    cached.recipeKey[r], handleAt.apply(pos), RecipeIndex.bit(cached.fits2x2, r),
                    RecipeIndex.bit(cached.fits3x3, r), RecipeIndex.bit(cached.approximated, r));
            positions[id] = pos;
        }
        return byCurrent.length;
    }

    private int position(int r, Map<String, Object> free, String[] currentKeys) {
        String key = cached.recipeKey[r];
        if (key == null) {
            int pos = savedPositions[r];
            return pos >= 0 && pos < currentKeys.length && currentKeys[pos] == null ? pos : -1;
        }
        Object v = free.get(key);
        if (v instanceof Integer pos) {
            free.remove(key);
            return pos;
        }
        if (v instanceof ArrayDeque<?> queue && !queue.isEmpty()) {
            return (Integer) queue.poll();
        }
        return -1;
    }

    /** True if every item of the recipe still exists (fills the remap caches). */
    private boolean mappable(int r) {
        int result = cached.recipeResultItem[r];
        if (result != RecipeIndex.NO_ITEM && item(result) < 0) {
            return false;
        }
        for (int s = cached.recipeSlotOffsets[r]; s < cached.recipeSlotOffsets[r + 1]; s++) {
            int ing = cached.recipeSlotIng[s];
            int[] items = ingItems[ing];
            if (items == null) {
                int from = cached.ingItemOffsets[ing];
                int to = cached.ingItemOffsets[ing + 1];
                items = new int[to - from];
                for (int k = from; k < to; k++) {
                    int id = item(cached.ingItemValues[k]);
                    if (id < 0) {
                        items = GONE;
                        break;
                    }
                    items[k - from] = id;
                }
                ingItems[ing] = items;
            }
            if (items == GONE) {
                return false;
            }
        }
        return true;
    }

    private int item(int old) {
        if (old < 0 || old >= itemNew.length) {
            return old < 0 ? -1 : itemRemap.applyAsInt(old);
        }
        int v = itemNew[old];
        if (v == Integer.MIN_VALUE) {
            v = itemRemap.applyAsInt(old);
            itemNew[old] = v < 0 ? -1 : v;
        }
        return v;
    }
}
