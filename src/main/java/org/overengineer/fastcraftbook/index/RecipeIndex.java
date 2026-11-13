package org.overengineer.fastcraftbook.index;

import java.util.Arrays;

/**
 * Immutable inverted index over every recipe JEI knows (plan section 4.1).
 *
 * <p>All relations are stored as flat {@code int[]} arrays in CSR layout (offset array of length
 * {@code n + 1} plus a value array). Once built, an instance is never mutated; a rebuild creates
 * a new instance which is published through a volatile reference. The arrays are exposed as
 * public final fields for speed and must be treated as read-only.
 *
 * <p>This class must not depend on Minecraft classes; it is tested headless.
 */
public final class RecipeIndex {
    public static final int NO_ITEM = -1;

    public final int recipeCount;
    public final int ingredientCount;
    public final int itemCount;

    /** itemId -> ingredient ids containing this item (sorted). Only cascading ingredients. */
    public final int[] itemIngOffsets;
    public final int[] itemIngValues;

    /** ingredientId -> recipe ids using it, each recipe exactly once. Only cascading ingredients. */
    public final int[] ingRecipeOffsets;
    public final int[] ingRecipeValues;

    /** ingredientId -> item ids that satisfy it (sorted ascending). All ingredients. */
    public final int[] ingItemOffsets;
    public final int[] ingItemValues;

    /** Ingredients excluded from the cascade, they count as permanently satisfied. */
    public final boolean[] ingAlwaysSat;

    /** Number of DISTINCT cascading ingredients per recipe (not slots). */
    public final short[] recipeIngCount;

    /** recipeId -> input slots, each slot = (ingredient, amount). Duplicates kept. */
    public final int[] recipeSlotOffsets;
    public final int[] recipeSlotIng;
    public final int[] recipeSlotAmount;

    public final int[] recipeCategoryId;
    public final int[] recipeResultItem;
    public final int[] recipeResultCount;
    /** Hash of result item + components (count ignored), used to merge same-result recipes. */
    public final int[] recipeResultKey;
    public final String[] recipeSearchName;
    public final String[] recipeModId;
    /** Stable key (category uid + recipe registry name) or null if the recipe has none. */
    public final String[] recipeKey;
    /** Opaque handle to the JEI recipe object (display and transfer). */
    public final Object[] recipeHandle;

    public final long[] fits2x2;
    public final long[] fits3x3;
    /** Recipes whose slot structure could not be resolved (fallback path 4). */
    public final long[] approximated;

    public final String[] categoryUid;
    /** Opaque per-category handle (the JEI category object), may contain nulls. */
    public final Object[] categoryHandle;
    /** Per category: recipe ids in display base order. */
    public final int[][] categoryOrder;

    /**
     * Static alternative groups per category: recipes of one category with the same result
     * (item + components). Per category the groups are listed in base order (by first member);
     * members of group g are {@code groupMembers[groupOffsets[g] .. groupOffsets[g+1])}.
     */
    public final int[] categoryGroupOffsets;
    public final int[] categoryGroups;
    public final int[] groupOffsets;
    public final int[] groupMembers;
    /** recipe -> its group id within its category. */
    public final int[] recipeGroup;
    /** recipe -> group id across all categories (same result), for mergeSameResult. */
    public final int[] recipeMergeGroup;
    public final int mergeGroupCount;

    RecipeIndex(
            int itemCount,
            int[] itemIngOffsets, int[] itemIngValues,
            int[] ingRecipeOffsets, int[] ingRecipeValues,
            int[] ingItemOffsets, int[] ingItemValues,
            boolean[] ingAlwaysSat,
            short[] recipeIngCount,
            int[] recipeSlotOffsets, int[] recipeSlotIng, int[] recipeSlotAmount,
            int[] recipeCategoryId, int[] recipeResultItem, int[] recipeResultCount, int[] recipeResultKey,
            String[] recipeSearchName, String[] recipeModId, String[] recipeKey, Object[] recipeHandle,
            long[] fits2x2, long[] fits3x3, long[] approximated,
            String[] categoryUid, Object[] categoryHandle, int[][] categoryOrder,
            int[] categoryGroupOffsets, int[] categoryGroups, int[] groupOffsets, int[] groupMembers,
            int[] recipeGroup, int[] recipeMergeGroup, int mergeGroupCount
    ) {
        this.recipeCount = recipeCategoryId.length;
        this.ingredientCount = ingAlwaysSat.length;
        this.itemCount = itemCount;
        this.itemIngOffsets = itemIngOffsets;
        this.itemIngValues = itemIngValues;
        this.ingRecipeOffsets = ingRecipeOffsets;
        this.ingRecipeValues = ingRecipeValues;
        this.ingItemOffsets = ingItemOffsets;
        this.ingItemValues = ingItemValues;
        this.ingAlwaysSat = ingAlwaysSat;
        this.recipeIngCount = recipeIngCount;
        this.recipeSlotOffsets = recipeSlotOffsets;
        this.recipeSlotIng = recipeSlotIng;
        this.recipeSlotAmount = recipeSlotAmount;
        this.recipeCategoryId = recipeCategoryId;
        this.recipeResultItem = recipeResultItem;
        this.recipeResultCount = recipeResultCount;
        this.recipeResultKey = recipeResultKey;
        this.recipeSearchName = recipeSearchName;
        this.recipeModId = recipeModId;
        this.recipeKey = recipeKey;
        this.recipeHandle = recipeHandle;
        this.fits2x2 = fits2x2;
        this.fits3x3 = fits3x3;
        this.approximated = approximated;
        this.categoryUid = categoryUid;
        this.categoryHandle = categoryHandle;
        this.categoryOrder = categoryOrder;
        this.categoryGroupOffsets = categoryGroupOffsets;
        this.categoryGroups = categoryGroups;
        this.groupOffsets = groupOffsets;
        this.groupMembers = groupMembers;
        this.recipeGroup = recipeGroup;
        this.recipeMergeGroup = recipeMergeGroup;
        this.mergeGroupCount = mergeGroupCount;
    }

    public int categoryCount() {
        return categoryUid.length;
    }

    public int groupCount() {
        return groupOffsets.length - 1;
    }

    /** Finds a category id by uid, or -1. */
    public int categoryId(String uid) {
        for (int i = 0; i < categoryUid.length; i++) {
            if (categoryUid[i].equals(uid)) {
                return i;
            }
        }
        return -1;
    }

    public boolean ingredientContainsItem(int ingredient, int item) {
        return Arrays.binarySearch(ingItemValues, ingItemOffsets[ingredient], ingItemOffsets[ingredient + 1], item) >= 0;
    }

    public static boolean bit(long[] bits, int i) {
        return (bits[i >>> 6] & (1L << i)) != 0;
    }

    public static void setBit(long[] bits, int i) {
        bits[i >>> 6] |= 1L << i;
    }

    public static void clearBit(long[] bits, int i) {
        bits[i >>> 6] &= ~(1L << i);
    }

    public static long[] newBitmap(int size) {
        return new long[(size + 63) >>> 6];
    }

    /** Approximate retained size of the array data in bytes (strings and handles estimated). */
    public long estimateBytes() {
        long b = 0;
        b += 4L * (itemIngOffsets.length + itemIngValues.length + ingRecipeOffsets.length + ingRecipeValues.length
                + ingItemOffsets.length + ingItemValues.length);
        b += ingAlwaysSat.length;
        b += 2L * recipeIngCount.length;
        b += 4L * (recipeSlotOffsets.length + recipeSlotIng.length + recipeSlotAmount.length);
        b += 4L * 4 * recipeCount;
        b += 8L * (fits2x2.length + fits3x3.length + approximated.length);
        for (int[] order : categoryOrder) {
            b += 16 + 4L * order.length;
        }
        // names are shared between recipes with the same result: count each instance once
        java.util.Set<String> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = 0; i < recipeCount; i++) {
            if (seen.add(recipeSearchName[i])) {
                b += stringBytes(recipeSearchName[i]);
            }
            b += stringBytes(recipeKey[i]);
        }
        // modid strings are shared per mod; handles are owned by JEI, count only the reference
        b += 3L * 4 * recipeCount;
        b += 4L * (categoryGroupOffsets.length + categoryGroups.length + groupOffsets.length + groupMembers.length
                + recipeGroup.length + recipeMergeGroup.length);
        return b;
    }

    private static long stringBytes(String s) {
        return s == null ? 0 : 24 + 16 + s.length();
    }
}
