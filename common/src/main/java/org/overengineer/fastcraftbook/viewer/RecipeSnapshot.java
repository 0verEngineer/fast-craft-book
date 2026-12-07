package org.overengineer.fastcraftbook.viewer;

import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.index.CategoryHashing;
import org.overengineer.fastcraftbook.index.OutputHashes;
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

    Object recipeHandle(int category, int position);

    /**
     * Index thread: per category an order-independent hash over everything about its recipes
     * that is baked into the index (recipe names and, where known, their content, items by
     * registry name) and per position the recipe's key, for the per-category disk cache. The content
     * hashes are spread over worker threads ({@link CategoryHashing}); null if cancelled meanwhile.
     */
    CategoryHashing.@Nullable Result hashCategories(ItemNameHashes items, CategoryHashing.Options options);

    /**
     * Index thread: builds the index, or null as soon as {@code cancelled} says the result is
     * no longer wanted. Categories {@code reuse} accepts are taken from the disk cache.
     */
    @Nullable RecipeIndex build(BooleanSupplier cancelled, @Nullable ClientThread clientThread,
                                @Nullable ExtractionLoop.Reuse reuse);

    /** The extraction loop of this snapshot (its output hashes and the categories taken from the cache). */
    ExtractionLoop loop();

    /** Number of recipes in all categories of the snapshot (for the progress, no per-recipe work). */
    int recipeCount();

    /**
     * Index thread, before {@link #build}: makes the build compute the output hashes of the categories it reads and
     * count its recipes into {@code extraction}.
     */
    default void prepareOutputs(ItemNameHashes items, net.minecraft.resources.RegistryOps<net.minecraft.nbt.Tag> ops,
                                BuildProgress.@Nullable Phase extraction) {
        loop().outputHasher = new OutputHasher(items, this::variants, ops);
        loop().progress = extraction;
    }

    /**
     * Index thread, after a {@link #build} that took categories from the disk cache and before {@link #finish}: reads
     * the categories {@code which} marks again and returns their output hashes, which the caller compares with those
     * of the file; the recipes are dropped. Null if cancelled. Needs {@link #prepareOutputs}.
     */
    @Nullable OutputHashes verify(boolean[] which, BooleanSupplier cancelled, @Nullable ClientThread clientThread,
                                  ExtractionStats failures, BuildProgress.@Nullable Phase phase);

    /** After {@link #build}: per recipe of the index, its position in its category of this snapshot. */
    int[] sourcePositions();

    /** The variant table the index is built with (filled by {@link #build}). */
    ItemVariants variants();

    /**
     * Index thread, after the build and the cache file are done (also when the build failed or was superseded):
     * drops what only lived for this build (the slow-ingredient memo).
     */
    default void finish() {
    }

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
