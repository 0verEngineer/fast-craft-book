package org.overengineer.fastcraftbook.viewer;

import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.SlowCallMemo;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Per index build: remembers the item ids an {@link Ingredient} accepts for the few ingredients where resolving
 * them is slow, so that the content hash and the extraction, which read the same recipes seconds apart, pay for it
 * once ({@link SlowCallMemo}: by identity, only a first call of at least {@link #SLOW_NANOS}). It belongs to one
 * snapshot and is cleared when its build is over ({@link #clear}). Safe to call from several threads (the parallel
 * content hash). The returned array is shared: callers must not change it.
 */
public final class IngredientMemo {
    /** A first call at least this slow is remembered. */
    public static final long SLOW_NANOS = 1_000_000L;
    /** Upper bound for remembered ingredients. */
    private static final int MAX_ENTRIES = 4096;

    private final SlowCallMemo<Recipe<?>, List<Ingredient>> recipes = new SlowCallMemo<>(SLOW_NANOS, MAX_ENTRIES);
    private final SlowCallMemo<Ingredient, int[]> memo = new SlowCallMemo<>(SLOW_NANOS, MAX_ENTRIES);
    private final AtomicInteger hashFailures = new AtomicInteger();
    private volatile @Nullable String firstHashFailure;

    /** The recipe's ingredients: the remembered list if its first call was slow, else a fresh call. */
    public List<Ingredient> ingredients(Recipe<?> recipe) {
        return recipes.get(recipe, RecipeInputs::ingredients);
    }

    /** The item ids of the ingredient: the remembered array if its first call was slow, else a fresh call. */
    public int[] itemIds(Ingredient ingredient) {
        return memo.get(ingredient, RecipeInputs::itemIds);
    }

    /** Number of remembered ingredients (diagnostics). */
    public int size() {
        return recipes.size() + memo.size();
    }

    /** A recipe's content hash caught an exception (counted per build, the extraction reports the recipe). */
    public void hashFailed(String recipe) {
        if (hashFailures.getAndIncrement() == 0) {
            firstHashFailure = recipe;
        }
    }

    public int hashFailures() {
        return hashFailures.get();
    }

    public @Nullable String firstHashFailure() {
        return firstHashFailure;
    }

    /** Drops everything remembered (the build is over). */
    public void clear() {
        recipes.clear();
        memo.clear();
    }
}
