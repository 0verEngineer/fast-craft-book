package org.overengineer.fastcraftbook.ui;

import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Display stacks (with components) for recipe results. The index only stores item ids, so the
 * full stack is resolved lazily for visible entries only and cached per index.
 */
public final class ResultStacks {
    private static final Map<Integer, ItemStack> CACHE = new HashMap<>();
    private static RecipeIndex cachedFor;

    private ResultStacks() {
    }

    /** Drops the stacks of the old index (they hold registry objects of the last world). */
    public static void clear() {
        CACHE.clear();
        cachedFor = null;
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

    @SuppressWarnings("unchecked")
    private static <T> ItemStack resolve(RecipeIndex idx, int recipe) {
        Object handle = idx.recipeHandle[recipe];
        Minecraft mc = Minecraft.getInstance();
        try {
            if (handle instanceof RecipeHolder<?> holder && mc.level != null) {
                ItemStack s = holder.value().getResultItem(mc.level.registryAccess());
                if (s != null && !s.isEmpty()) {
                    return s;
                }
            }
            IJeiRuntime jei = BookRuntime.jei();
            if (jei != null && idx.categoryHandle[idx.recipeCategoryId[recipe]] instanceof IRecipeCategory<?> cat) {
                List<ItemStack> outs = jei.getRecipeManager()
                        .getRecipeIngredients((IRecipeCategory<T>) cat, (T) handle)
                        .getIngredients(RecipeIngredientRole.OUTPUT).stream()
                        .map(t -> t.getItemStack().orElse(ItemStack.EMPTY))
                        .filter(s -> !s.isEmpty())
                        .toList();
                if (!outs.isEmpty()) {
                    return outs.getFirst();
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
