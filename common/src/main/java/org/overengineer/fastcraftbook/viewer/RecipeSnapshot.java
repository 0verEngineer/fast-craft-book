package org.overengineer.fastcraftbook.viewer;

import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Locale;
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

    /** Counters of the snapshot and the build. */
    ExtractionStats stats();

    /** "Recipe layouts of N JEI categories", for the client-thread note. */
    String clientThreadNote(int categories);

    /** Time the snapshot took on the client thread. */
    default long collectNanos() {
        return stats().collectNanos;
    }

    /** After {@link #build}: the time split for the "Index built" log line ("collect=... extract=..."). */
    default String buildTimings() {
        ExtractionStats s = stats();
        return "collect=" + Diagnostics.ms(s.collectNanos) + " extract=" + Diagnostics.ms(s.extractNanos) + " assemble="
                + Diagnostics.ms(s.buildNanos);
    }

    /** After {@link #build}: extra fields for the "Index built" log line (" path1=..."). */
    default String buildStats(int recipes) {
        ExtractionStats s = stats();
        return " path1=" + s.path1 + " path3=" + s.path3 + " path4=" + s.path4 + " ("
                + (recipes == 0 ? "0" : String.format(Locale.ROOT, "%.2f", 100.0 * s.path4 / recipes)) + "%) skipped="
                + s.skipped + " variants=" + variants().size();
    }

    /** After {@link #build}: an extra info line (categories read on the client thread), or null. */
    default @Nullable String buildNote() {
        ExtractionStats s = stats();
        if (s.clientThreadCategories.isEmpty()) {
            return null;
        }
        return clientThreadNote(s.clientThreadCategories.size()) + " were read on the client thread ("
                + Diagnostics.ms(s.clientThreadNanos) + " ms in slices): " + s.clientThreadCategories;
    }
}
