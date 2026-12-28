package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.Level;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;
import org.overengineer.fastcraftbook.viewer.RecipeInputs;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Display stacks (with components) for recipe results. The index only stores item ids, so the
 * full stack is resolved lazily for visible entries only and cached per index.
 *
 * <p>{@link #shown} is the result as crafting it now gives it: some recipes set their result from the
 * ingredients ({@code assemble}: a cabinet in the wood it is made of) and only carry a fixed example. For a
 * craftable entry of the visible page the recipe is assembled from the items the exact check picked, cached
 * until the inventory counts change.
 */
public final class ResultStacks {
    private static final Map<Integer, ItemStack> CACHE = new HashMap<>();
    private static RecipeIndex cachedFor;
    private static final Map<Integer, ItemStack> ASSEMBLED = new HashMap<>();
    private static CraftabilityState assembledState;
    private static long assembledCounts;

    private ResultStacks() {
    }

    /** Drops the stacks of the old index (they hold registry objects of the last world). */
    public static void clear() {
        CACHE.clear();
        cachedFor = null;
        ASSEMBLED.clear();
        assembledState = null;
    }

    public static ItemStack get(RecipeIndex idx, int recipe) {
        if (cachedFor != idx) {
            CACHE.clear();
            cachedFor = idx;
        }
        if (CACHE.size() > 4096) {
            CACHE.clear();
        }
        return CACHE.computeIfAbsent(recipe, r -> resolve(idx, r));
    }

    /**
     * The result shown for a recipe: assembled from the inventory's items when it can be crafted and its result
     * may depend on the ingredients, else the recipe's example result ({@link #get}).
     */
    public static ItemStack shown(RecipeIndex idx, int recipe) {
        ItemStack example = get(idx, recipe);
        CraftabilityState st = BookRuntime.state();
        ExactMatcher matcher = BookRuntime.matcher();
        if (st == null || matcher == null || st.index != idx) {
            return example;
        }
        if (assembledState != st || assembledCounts != st.countsVersion()) {
            ASSEMBLED.clear();
            assembledState = st;
            assembledCounts = st.countsVersion();
        }
        ItemStack s = ASSEMBLED.get(recipe);
        if (s == null) {
            s = assembled(idx, recipe, matcher, example);
            ASSEMBLED.put(recipe, s);
        }
        return s;
    }

    private static ItemStack assembled(RecipeIndex idx, int recipe, ExactMatcher matcher, ItemStack example) {
        Object handle = idx.recipeHandle[recipe];
        RecipeViewer viewer = BookRuntime.viewer();
        Level level = Minecraft.getInstance().level;
        try {
            RecipeHolder<?> holder = viewer == null || handle == null || level == null ? null : viewer.vanillaRecipe(handle);
            if (holder == null || !mayDependOnInput(holder.value()) || !matcher.canCraft(recipe)) {
                return example;
            }
            int[] items = matcher.assignment(recipe);
            if (items == null) {
                return example;
            }
            List<ItemStack> stacks = new ArrayList<>(items.length);
            for (int item : items) {
                ItemStack stack = stackOf(item);
                if (stack.isEmpty()) {
                    return example; // a slot the check cannot name: the craft could take anything there
                }
                stacks.add(stack);
            }
            ItemStack result = assemble(holder.value(), stacks, level);
            return result == null || result.isEmpty() ? example : result;
        } catch (RuntimeException | LinkageError e) {
            return example; // another mod's recipe code: the example is still right in most cases
        }
    }

    /** Vanilla's own recipe classes return their fixed result; everything else may look at its input. */
    private static boolean mayDependOnInput(Recipe<?> recipe) {
        Class<?> c = recipe.getClass();
        return c != ShapedRecipe.class && c != ShapelessRecipe.class && c != SmeltingRecipe.class
                && c != BlastingRecipe.class && c != SmokingRecipe.class && c != CampfireCookingRecipe.class
                && c != StonecutterRecipe.class;
    }

    /** One of the item with this id (or component variant id), empty if there is none. */
    static ItemStack stackOf(int item) {
        if (item < 0) {
            return ItemStack.EMPTY;
        }
        if (item >= BookRuntime.variants().firstId()) {
            ItemStack v = BookRuntime.variants().stack(item);
            return v == null ? ItemStack.EMPTY : v.copyWithCount(1);
        }
        return new ItemStack(BuiltInRegistries.ITEM.byId(item));
    }

    /**
     * Puts the stacks where the recipe wants them (each ingredient position gets a stack it accepts) and
     * assembles it like the crafting result slot does; null if they do not make up the recipe's input.
     */
    private static ItemStack assemble(Recipe<?> recipe, List<ItemStack> stacks, Level level) {
        if (recipe instanceof CraftingRecipe crafting) {
            int width;
            int height;
            List<Optional<Ingredient>> positions;
            if (crafting instanceof ShapedRecipe shaped) {
                width = shaped.getWidth();
                height = shaped.getHeight();
                positions = shaped.getIngredients();
            } else {
                positions = new ArrayList<>();
                for (Ingredient ing : RecipeInputs.ingredients(crafting)) {
                    positions.add(Optional.of(ing));
                }
                width = Math.min(3, Math.max(1, positions.size()));
                height = (positions.size() + width - 1) / width;
                while (positions.size() < width * height) {
                    positions.add(Optional.empty());
                }
            }
            if (positions.isEmpty() || width * height != positions.size()) {
                return null;
            }
            List<ItemStack> grid = place(positions, stacks);
            if (grid == null) {
                return null;
            }
            CraftingInput input = CraftingInput.of(width, height, grid);
            return crafting.matches(input, level) ? crafting.assemble(input, level.registryAccess()) : null;
        }
        if ((recipe instanceof SingleItemRecipe || recipe instanceof AbstractCookingRecipe) && stacks.size() == 1) {
            @SuppressWarnings("unchecked")
            Recipe<SingleRecipeInput> single = (Recipe<SingleRecipeInput>) recipe;
            SingleRecipeInput input = new SingleRecipeInput(stacks.get(0));
            return single.matches(input, level) ? single.assemble(input, level.registryAccess()) : null;
        }
        return null;
    }

    /**
     * A stack for every filled position that its ingredient accepts, each stack used once (a small
     * bipartite matching, at most nine positions); null if there is none or stacks are left over.
     */
    private static List<ItemStack> place(List<Optional<Ingredient>> positions, List<ItemStack> stacks) {
        int n = positions.size();
        int[] stackAt = new int[n];
        int[] positionOf = new int[stacks.size()];
        Arrays.fill(stackAt, -1);
        Arrays.fill(positionOf, -1);
        int filled = 0;
        for (int p = 0; p < n; p++) {
            if (positions.get(p).isEmpty()) {
                continue;
            }
            if (!augment(p, positions, stacks, stackAt, positionOf, new boolean[stacks.size()])) {
                return null;
            }
            filled++;
        }
        if (filled != stacks.size()) {
            return null;
        }
        List<ItemStack> grid = new ArrayList<>(n);
        for (int p = 0; p < n; p++) {
            grid.add(stackAt[p] < 0 ? ItemStack.EMPTY : stacks.get(stackAt[p]));
        }
        return grid;
    }

    private static boolean augment(int p, List<Optional<Ingredient>> positions, List<ItemStack> stacks, int[] stackAt,
                                   int[] positionOf, boolean[] tried) {
        for (int s = 0; s < stacks.size(); s++) {
            if (tried[s] || !positions.get(p).get().test(stacks.get(s))) {
                continue;
            }
            tried[s] = true;
            if (positionOf[s] < 0 || augment(positionOf[s], positions, stacks, stackAt, positionOf, tried)) {
                stackAt[p] = s;
                positionOf[s] = p;
                return true;
            }
        }
        return false;
    }

    /** The stack the book knows for a recipe (the viewer's or the vanilla recipe's result), else the bare item. */
    public static ItemStack resolve(RecipeIndex idx, int recipe) {
        Object handle = idx.recipeHandle[recipe];
        Object category = idx.categoryHandle[idx.recipeCategoryId[recipe]];
        RecipeViewer viewer = BookRuntime.viewer();
        Minecraft mc = Minecraft.getInstance();
        try {
            RecipeHolder<?> holder = viewer == null || handle == null ? null : viewer.vanillaRecipe(handle);
            if (holder != null && mc.level != null) {
                ItemStack s = org.overengineer.fastcraftbook.viewer.RecipeInputs.result(holder.value(), net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(mc.level));
                if (s != null && !s.isEmpty()) {
                    return s;
                }
            }
            if (viewer != null && handle != null && category != null) {
                ItemStack s = viewer.resultStack(category, handle);
                if (!s.isEmpty()) {
                    return s;
                }
            }
        } catch (RuntimeException ignored) {
            // fall back to the bare item
        }
        int item = idx.recipeResultItem[recipe];
        if (item < 0) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(BuiltInRegistries.ITEM.byId(item), Math.max(1, idx.recipeResultCount[recipe]));
    }
}
