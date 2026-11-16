package org.overengineer.fastcraftbook.viewer;

import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.function.BooleanSupplier;

/**
 * The recipe lists of one viewer, taken on the client thread, for one index build. The build
 * and the cache key run on the index thread.
 */
public interface RecipeSnapshot {
    /**
     * Runs work on the client thread in slices: {@code step} is called once per client tick until
     * it returns true. Blocks the calling (index) thread until then; false if cancelled meanwhile.
     */
    interface ClientThread {
        boolean runSliced(BooleanSupplier step, BooleanSupplier cancelled);
    }

    /** Time the snapshot took on the client thread. */
    long collectNanos();

    int categoryCount();

    String categoryUid(int category);

    Object categoryHandle(int category);

    int recipeCount(int category);

    Object recipeHandle(int category, int position);

    /**
     * Adds everything about the recipes that is baked into the index to the cache key: category
     * uids, recipe names in order and, where known, their content.
     */
    void hashRecipes(IndexCacheStore.Hasher hasher);

    /**
     * Index thread: builds the index, or null as soon as {@code cancelled} says the result is
     * no longer wanted.
     */
    @Nullable RecipeIndex build(BooleanSupplier cancelled, @Nullable ClientThread clientThread);

    /** After {@link #build}: per recipe of the index, its position in its category of this snapshot. */
    int[] sourcePositions();

    /** After {@link #build}: the variant table the index was built with. */
    ItemVariants variants();

    /** After {@link #build}: the time split for the "Index built" log line ("collect=... extract=..."). */
    String buildTimings();

    /** After {@link #build}: extra fields for the "Index built" log line (" path1=..."), may be empty. */
    String buildStats(int recipes);

    /** After {@link #build}: an extra info line (categories read on the client thread), or null. */
    @Nullable String buildNote();
}
