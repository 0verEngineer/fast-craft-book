package org.overengineer.fastcraftbook.index;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Assembles a {@link RecipeIndex} from recipes that are already reduced to item ids.
 *
 * <p>Headless: knows nothing about JEI or Minecraft. The JEI-facing extraction lives in
 * {@code org.overengineer.fastcraftbook.viewer}. Intended to run once on a background thread.
 */
public final class RecipeIndexBuilder {
    private final IngredientInterner interner = new IngredientInterner();
    private final Map<String, Integer> categoryIds = new HashMap<>();
    private final List<String> categoryUids = new ArrayList<>();
    private final List<IntList> categoryRecipes = new ArrayList<>();
    private final List<Object> categoryHandles = new ArrayList<>();

    private final IntList recipeCategory = new IntList();
    private final IntList recipeResultItem = new IntList();
    private final IntList recipeResultCount = new IntList();
    private final IntList recipeResultKey = new IntList();
    private final List<String> recipeSearchName = new ArrayList<>();
    private final List<String> recipeModId = new ArrayList<>();
    private final List<String> recipeKey = new ArrayList<>();
    private final List<Object> recipeHandle = new ArrayList<>();
    private final IntList slotOffsets = new IntList();
    private final IntList slotIng = new IntList();
    private final IntList slotAmount = new IntList();
    private final List<Boolean> fits2 = new ArrayList<>();
    private final List<Boolean> fits3 = new ArrayList<>();
    private final List<Boolean> approx = new ArrayList<>();
    private final Map<String, String> modIdPool = new HashMap<>();
    private final Map<String, String> namePool = new HashMap<>();
    private int maxItem = -1;

    public RecipeIndexBuilder() {
        slotOffsets.add(0);
    }

    /** Returns the id of the category, registering it on first use. Order of registration is kept. */
    public int category(String uid) {
        return category(uid, null);
    }

    /** Same as {@link #category(String)} and attaches an opaque handle (e.g. the JEI category). */
    public int category(String uid, Object handle) {
        Integer id = categoryIds.get(uid);
        if (id != null) {
            return id;
        }
        int newId = categoryUids.size();
        categoryIds.put(uid, newId);
        categoryUids.add(uid);
        categoryRecipes.add(new IntList());
        categoryHandles.add(handle);
        return newId;
    }

    public int recipeCount() {
        return recipeCategory.size();
    }

    public int ingredientCount() {
        return interner.size();
    }

    /** Adds a recipe and returns its id. */
    public int add(RecipeInput in) {
        int[][] slots = in.slotItems();
        int[] ings = new int[slots.length];
        int[] amounts = new int[slots.length];
        for (int s = 0; s < slots.length; s++) {
            ings[s] = intern(slots[s], in.slotAlwaysSat() != null && in.slotAlwaysSat()[s]);
            amounts[s] = in.slotAmounts() == null ? 1 : Math.max(1, in.slotAmounts()[s]);
        }
        return addInterned(in.category(), ings, amounts, in.resultItem(), in.resultCount(), in.resultKey(), in.searchName(),
                in.modId(), in.key(), in.handle(), in.fits2x2(), in.fits3x3(), in.approximated());
    }

    /**
     * Interns an ingredient (see {@link IngredientInterner#intern}) for {@link #addInterned}.
     * Recipes taken from the disk cache intern each cached ingredient once instead of per slot.
     */
    public int intern(int[] items, boolean alwaysSat) {
        if (items != null) {
            for (int item : items) {
                if (item > maxItem) {
                    maxItem = item;
                }
            }
        }
        return interner.intern(items, alwaysSat);
    }

    /**
     * Adds a recipe whose slots are already interned ({@link #intern}); amounts at least 1.
     * Returns its id.
     */
    public int addInterned(int category, int[] slotIngs, int[] slotAmounts, int resultItem, int resultCount, int resultKey,
                           String searchName, String modId, String key, Object handle, boolean fits2x2, boolean fits3x3,
                           boolean approximated) {
        int id = recipeCategory.size();
        for (int s = 0; s < slotIngs.length; s++) {
            slotIng.add(slotIngs[s]);
            slotAmount.add(slotAmounts[s]);
        }
        slotOffsets.add(slotIng.size());
        recipeCategory.add(category);
        categoryRecipes.get(category).add(id);
        recipeResultItem.add(resultItem);
        recipeResultCount.add(resultCount);
        recipeResultKey.add(resultKey);
        if (resultItem > maxItem) {
            maxItem = resultItem;
        }
        // many recipes share a result: keep one name instance per distinct name
        String name = searchName == null ? "" : searchName;
        recipeSearchName.add(namePool.computeIfAbsent(name, n -> n));
        String mod = modId == null ? "" : modId;
        recipeModId.add(modIdPool.computeIfAbsent(mod, m -> m));
        recipeKey.add(key);
        recipeHandle.add(handle);
        fits2.add(fits2x2);
        fits3.add(fits3x3);
        approx.add(approximated);
        return id;
    }

    /**
     * @param itemCount size of the item id space (registry size). Item ids seen during
     *                  {@link #add} beyond this extend it automatically.
     */
    public RecipeIndex build(int itemCount) {
        int items = Math.max(itemCount, maxItem + 1);
        int ings = interner.size();
        int recipes = recipeCategory.size();

        boolean[] alwaysSat = new boolean[ings];
        int[] ingItemOffsets = new int[ings + 1];
        for (int i = 0; i < ings; i++) {
            alwaysSat[i] = interner.isAlwaysSat(i);
            ingItemOffsets[i + 1] = ingItemOffsets[i] + interner.itemsOf(i).length;
        }
        int[] ingItemValues = new int[ingItemOffsets[ings]];
        for (int i = 0; i < ings; i++) {
            int[] arr = interner.itemsOf(i);
            System.arraycopy(arr, 0, ingItemValues, ingItemOffsets[i], arr.length);
        }

        // item -> cascading ingredients (inverse of ingItems, alwaysSat excluded)
        int[] itemIngOffsets = new int[items + 1];
        for (int i = 0; i < ings; i++) {
            if (alwaysSat[i]) {
                continue;
            }
            for (int k = ingItemOffsets[i]; k < ingItemOffsets[i + 1]; k++) {
                itemIngOffsets[ingItemValues[k] + 1]++;
            }
        }
        prefixSum(itemIngOffsets);
        int[] itemIngValues = new int[itemIngOffsets[items]];
        int[] cursor = Arrays.copyOf(itemIngOffsets, items);
        for (int i = 0; i < ings; i++) {
            if (alwaysSat[i]) {
                continue;
            }
            for (int k = ingItemOffsets[i]; k < ingItemOffsets[i + 1]; k++) {
                itemIngValues[cursor[ingItemValues[k]]++] = i; // ascending i -> sorted
            }
        }

        // recipe -> distinct cascading ingredients; ingredient -> recipes
        int[] sOff = slotOffsets.toArray();
        int[] sIng = slotIng.toArray();
        short[] recipeIngCount = new short[recipes];
        int[] ingRecipeOffsets = new int[ings + 1];
        int[] seen = new int[ings];
        Arrays.fill(seen, -1);
        for (int r = 0; r < recipes; r++) {
            int distinct = 0;
            for (int s = sOff[r]; s < sOff[r + 1]; s++) {
                int ing = sIng[s];
                if (alwaysSat[ing] || seen[ing] == r) {
                    continue;
                }
                seen[ing] = r;
                distinct++;
                ingRecipeOffsets[ing + 1]++;
            }
            recipeIngCount[r] = (short) Math.min(distinct, Short.MAX_VALUE);
        }
        prefixSum(ingRecipeOffsets);
        int[] ingRecipeValues = new int[ingRecipeOffsets[ings]];
        int[] ingCursor = Arrays.copyOf(ingRecipeOffsets, ings);
        Arrays.fill(seen, -1);
        for (int r = 0; r < recipes; r++) {
            for (int s = sOff[r]; s < sOff[r + 1]; s++) {
                int ing = sIng[s];
                if (alwaysSat[ing] || seen[ing] == r) {
                    continue;
                }
                seen[ing] = r;
                ingRecipeValues[ingCursor[ing]++] = r;
            }
        }

        long[] fits2x2 = RecipeIndex.newBitmap(recipes);
        long[] fits3x3 = RecipeIndex.newBitmap(recipes);
        long[] approximated = RecipeIndex.newBitmap(recipes);
        for (int r = 0; r < recipes; r++) {
            if (fits2.get(r)) RecipeIndex.setBit(fits2x2, r);
            if (fits3.get(r)) RecipeIndex.setBit(fits3x3, r);
            if (approx.get(r)) RecipeIndex.setBit(approximated, r);
        }

        int[][] categoryOrder = new int[categoryUids.size()][];
        for (int c = 0; c < categoryOrder.length; c++) {
            categoryOrder[c] = byResult(categoryRecipes.get(c).toArray(), recipeResultItem);
        }

        // Static alternative groups: same category + same result key. Recipes without a result
        // form singleton groups.
        int[] resultItems = recipeResultItem.toArray();
        int[] resultKeys = recipeResultKey.toArray();
        int[] recipeGroup = new int[recipes];
        IntList groupFirst = new IntList();
        int[] groupSize = new int[recipes + 1];
        int[] categoryGroupOffsets = new int[categoryOrder.length + 1];
        IntList categoryGroups = new IntList();
        for (int c = 0; c < categoryOrder.length; c++) {
            // the base order is by result item: recipes with the same item are adjacent, so a group
            // is found among the groups of the current run of that item
            int[] order = categoryOrder[c];
            int runStart = groupFirst.size();
            int runItem = Integer.MIN_VALUE;
            for (int r : order) {
                int item = resultItems[r];
                if (item != runItem) {
                    runItem = item;
                    runStart = groupFirst.size();
                }
                int g = -1;
                if (item != RecipeIndex.NO_ITEM) {
                    for (int k = runStart; k < groupFirst.size(); k++) {
                        if (resultKeys[groupFirst.get(k)] == resultKeys[r]) {
                            g = k;
                            break;
                        }
                    }
                }
                if (g < 0) {
                    g = groupFirst.size();
                    groupFirst.add(r);
                    categoryGroups.add(g);
                }
                recipeGroup[r] = g;
                groupSize[g]++;
            }
            categoryGroupOffsets[c + 1] = categoryGroups.size();
        }
        int groups = groupFirst.size();
        int[] groupOffsets = new int[groups + 1];
        for (int g = 0; g < groups; g++) {
            groupOffsets[g + 1] = groupOffsets[g] + groupSize[g];
        }
        int[] groupMembers = new int[recipes];
        int[] gCursor = Arrays.copyOf(groupOffsets, groups);
        // Global merge groups by result key only.
        int[] recipeMergeGroup = new int[recipes];
        LongIntMap mergeByKey = new LongIntMap(recipes);
        int mergeGroups = 0;
        for (int r = 0; r < recipes; r++) {
            if (resultItems[r] == RecipeIndex.NO_ITEM) {
                recipeMergeGroup[r] = mergeGroups++;
            } else {
                long key = groupKey(resultItems[r], resultKeys[r]);
                int g = mergeByKey.get(key);
                if (g < 0) {
                    g = mergeGroups++;
                    mergeByKey.put(key, g);
                }
                recipeMergeGroup[r] = g;
            }
        }

        RecipeIndex idx = new RecipeIndex(
                items,
                itemIngOffsets, itemIngValues,
                ingRecipeOffsets, ingRecipeValues,
                ingItemOffsets, ingItemValues,
                alwaysSat,
                recipeIngCount,
                sOff, sIng, slotAmount.toArray(),
                recipeCategory.toArray(), recipeResultItem.toArray(), recipeResultCount.toArray(), recipeResultKey.toArray(),
                recipeSearchName.toArray(new String[0]), recipeModId.toArray(new String[0]),
                recipeKey.toArray(new String[0]), recipeHandle.toArray(),
                fits2x2, fits3x3, approximated,
                categoryUids.toArray(new String[0]), categoryHandles.toArray(), categoryOrder,
                categoryGroupOffsets, categoryGroups.toArray(), groupOffsets, groupMembers,
                recipeGroup, recipeMergeGroup, mergeGroups
        );
        // the preferred recipe of an item first, conversions last (needs the finished arrays above)
        for (int[] order : categoryOrder) {
            RecipeRank.sortSameResults(idx, order);
        }
        for (int[] order : categoryOrder) {
            for (int r : order) {
                groupMembers[gCursor[recipeGroup[r]]++] = r;
            }
        }
        return idx;
    }

    /**
     * A category's base order: by result item id, i.e. registry order (grouped by mod, each mod's
     * items in the order it registers them), recipes without an item result last. JEI hands the
     * recipes over in the recipe manager's order, which for crafting is a hash order and looks
     * random in the book. Stable; {@link RecipeRank#sortSameResults} then orders the recipes of one item.
     */
    static int[] byResult(int[] recipes, IntList results) {
        long[] keyed = new long[recipes.length];
        for (int i = 0; i < recipes.length; i++) {
            int item = results.get(recipes[i]);
            long key = item < 0 ? Integer.MAX_VALUE : item;
            keyed[i] = (key << 32) | i;
        }
        Arrays.sort(keyed);
        int[] out = new int[recipes.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = recipes[(int) keyed[i]];
        }
        return out;
    }

    private static void prefixSum(int[] a) {
        for (int i = 1; i < a.length; i++) {
            a[i] += a[i - 1];
        }
    }

    /** Open-addressing map from long keys to non-negative ints (no boxing; 283k merge keys). */
    static final class LongIntMap {
        private final long[] keys;
        private final int[] values;
        private final int mask;

        LongIntMap(int expected) {
            int cap = Integer.highestOneBit(Math.max(4, expected * 2 - 1)) << 1;
            keys = new long[cap];
            values = new int[cap];
            Arrays.fill(values, -1);
            mask = cap - 1;
        }

        private int slot(long key) {
            long h = key * 0x9E3779B97F4A7C15L;
            int i = (int) (h ^ (h >>> 32)) & mask;
            while (values[i] >= 0 && keys[i] != key) {
                i = (i + 1) & mask;
            }
            return i;
        }

        /** The value, or -1 if absent. */
        int get(long key) {
            return values[slot(key)];
        }

        void put(long key, int value) {
            int i = slot(key);
            keys[i] = key;
            values[i] = value;
        }
    }

    /** Minimal growable int array to avoid boxing during the build. */
    static final class IntList {
        private int[] data = new int[16];
        private int size;

        void add(int v) {
            if (size == data.length) {
                data = Arrays.copyOf(data, size * 2);
            }
            data[size++] = v;
        }

        int size() {
            return size;
        }

        int get(int i) {
            return data[i];
        }

        int[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }

    /**
     * Same-result key: the item id plus the 32-bit hash of item and components. The hash alone
     * can collide between different items and would merge their recipes into one entry.
     */
    private static long groupKey(int item, int resultKey) {
        return ((long) item << 32) | (resultKey & 0xFFFFFFFFL);
    }
}
