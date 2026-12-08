package org.overengineer.fastcraftbook.index;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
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
    private int[][] byCategory;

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
        int[] members = membersInSavedOrder(category);
        long[] byCurrent = new long[members.length];
        // usually the viewer's order is unchanged: every recipe is still at its saved position
        boolean samePositions = true;
        for (int i = 0; i < members.length && samePositions; i++) {
            int r = members[i];
            int pos = savedPositions[r];
            samePositions = pos >= 0 && pos < currentKeys.length && Objects.equals(currentKeys[pos], cached.recipeKey[r]);
            byCurrent[i] = ((long) pos << 32) | r;
        }
        if (!samePositions) {
            Map<String, Object> free = freeKeys(currentKeys);
            boolean[] used = new boolean[currentKeys.length];
            for (int i = 0; i < members.length; i++) {
                int r = members[i];
                int pos = position(r, free, currentKeys);
                if (pos < 0 || used[pos]) {
                    return -1;
                }
                used[pos] = true;
                byCurrent[i] = ((long) pos << 32) | r;
            }
            Arrays.sort(byCurrent);
        }
        for (int r : members) {
            if (!mappable(r)) {
                return -1;
            }
        }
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

    /**
     * Adds the cached recipes of category {@code category} as they were saved, without a viewer: the positions are the
     * saved ones, there are no handles. This is the stand the book shows before the viewer is ready (an index that is
     * only good for looking at, see {@code BookRuntime}). Returns the number of recipes added, or -1 (nothing added) if an
     * item of the category is gone.
     */
    public int addCategoryAsSaved(int category, int catId, RecipeIndexBuilder builder, int[] positions) {
        int[] members = membersInSavedOrder(category);
        int max = -1;
        for (int r : members) {
            max = Math.max(max, savedPositions[r]);
        }
        String[] keys = new String[max + 1];
        for (int r : members) {
            if (savedPositions[r] >= 0) {
                keys[savedPositions[r]] = cached.recipeKey[r];
            }
        }
        return addCategory(category, keys, catId, builder, pos -> null, positions);
    }

    /** The cached recipes of a category in their saved order (recipes are added in position order). */
    private int[] membersInSavedOrder(int category) {
        if (byCategory == null) {
            int[] counts = new int[cached.categoryCount() + 1];
            for (int r = 0; r < cached.recipeCount; r++) {
                counts[cached.recipeCategoryId[r] + 1]++;
            }
            for (int c = 0; c < cached.categoryCount(); c++) {
                counts[c + 1] += counts[c];
            }
            int[] values = new int[cached.recipeCount];
            int[] cursor = Arrays.copyOf(counts, cached.categoryCount());
            for (int r = 0; r < cached.recipeCount; r++) {
                values[cursor[cached.recipeCategoryId[r]]++] = r;
            }
            byCategory = new int[cached.categoryCount()][];
            for (int c = 0; c < cached.categoryCount(); c++) {
                int[] m = Arrays.copyOfRange(values, counts[c], counts[c + 1]);
                // by saved position, so that recipes with the same key map in order
                boolean sorted = true;
                for (int i = 1; i < m.length && sorted; i++) {
                    sorted = savedPositions[m[i - 1]] < savedPositions[m[i]];
                }
                if (!sorted) {
                    long[] keyed = new long[m.length];
                    for (int i = 0; i < m.length; i++) {
                        keyed[i] = ((long) savedPositions[m[i]] << 32) | m[i];
                    }
                    Arrays.sort(keyed);
                    for (int i = 0; i < m.length; i++) {
                        m[i] = (int) keyed[i];
                    }
                }
                byCategory[c] = m;
            }
        }
        return byCategory[category];
    }

    /** Current key -> its position (or a queue of positions for a key that occurs more than once). */
    private static Map<String, Object> freeKeys(String[] currentKeys) {
        Map<String, Object> free = new HashMap<>(currentKeys.length * 2);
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
        return free;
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
