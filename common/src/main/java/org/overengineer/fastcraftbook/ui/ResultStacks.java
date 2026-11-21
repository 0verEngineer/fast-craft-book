package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;

import java.util.HashMap;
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

    private static ItemStack resolve(RecipeIndex idx, int recipe) {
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
