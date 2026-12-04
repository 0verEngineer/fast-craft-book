package org.overengineer.fastcraftbook.viewer;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.SlowCallMemo;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Per index build: remembers, for the few recipes where it is slow, what a recipe's ingredients are
 * ({@link #ingredients}: ATM10 has a mod whose {@code getIngredients()} builds new ingredients with thousands of
 * stacks on every call, ~20 ms and 2.3 s for its 107 recipes) and the result of {@link Ingredient#getItems()}
 * ({@link #items}), so that the content hash and the extraction, which read the same recipes seconds apart, pay
 * for it once ({@link SlowCallMemo}: by identity, only a first call of at least {@link #SLOW_NANOS}). It belongs to one snapshot and is cleared when
 * its build is over ({@link #clear}). Safe to call from several threads (the parallel content hash).
 */
public final class IngredientMemo {
    /** A first call at least this slow is remembered. */
    public static final long SLOW_NANOS = 1_000_000L;
    /** Upper bound for remembered ingredients. */
    private static final int MAX_ENTRIES = 4096;

    private final SlowCallMemo<Recipe<?>, List<Ingredient>> recipes = new SlowCallMemo<>(SLOW_NANOS, MAX_ENTRIES);
    private final SlowCallMemo<Ingredient, ItemStack[]> memo = new SlowCallMemo<>(SLOW_NANOS, MAX_ENTRIES);
    private final AtomicInteger hashFailures = new AtomicInteger();
    private volatile @Nullable String firstHashFailure;

    /** The recipe's ingredients: the remembered list if its first call was slow, else a fresh call. */
    public List<Ingredient> ingredients(Recipe<?> recipe) {
        return recipes.get(recipe, Recipe::getIngredients);
    }

    /** The ingredient's items: the remembered array if its first call was slow, else a fresh call. */
    public ItemStack[] items(Ingredient ingredient) {
        return memo.get(ingredient, Ingredient::getItems);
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
