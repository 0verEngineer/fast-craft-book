package org.overengineer.fastcraftbook.devtest;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Optional;

/**
 * Checks against JEI's own objects. Kept apart from {@link DevTest}: NeoForge reads every method
 * signature of an event subscriber class, so JEI types there break the start without JEI
 * ({@code -Pviewer=none}).
 */
final class JeiChecks {
    private JeiChecks() {
    }

    /** Phase 0, V1: cost of createRecipeLayoutDrawable and consistency with the index' slots. */
    static void measureLayoutDrawables(Scenario s, int sample) {
        IJeiRuntime jei = org.overengineer.fastcraftbook.viewer.jei.JeiViewer.runtime();
        RecipeIndex idx = BookRuntime.index();
        if (jei == null || idx == null) {
            s.check(false, "V1 needs JEI runtime and index");
            return;
        }
        IRecipeManager rm = jei.getRecipeManager();
        var empty = jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        int measured = 0;
        int present = 0;
        int mismatched = 0;
        int nonHolder = 0;
        long nanos = 0;
        java.util.Map<String, Integer> mismatchByCat = new java.util.TreeMap<>();
        for (int r = 0; r < idx.recipeCount && measured < sample; r++) {
            Object handle = idx.recipeHandle[r];
            if (handle instanceof RecipeHolder<?>) {
                continue;
            }
            nonHolder++;
            Optional<RecipeType<?>> type = rm.getRecipeType(ResourceLocation.parse(idx.categoryUid[idx.recipeCategoryId[r]]));
            if (type.isEmpty()) {
                continue;
            }
            IRecipeCategory<?> cat = rm.getRecipeCategory(type.get());
            long t0 = System.nanoTime();
            Optional<? extends IRecipeLayoutDrawable<?>> layout = create(rm, cat, handle, empty);
            nanos += System.nanoTime() - t0;
            measured++;
            if (layout.isPresent()) {
                present++;
                long nonEmpty = layout.get().getRecipeSlotsView().getSlotViews(RecipeIngredientRole.INPUT).stream()
                        .filter(v -> !v.isEmpty()).count();
                int ours = idx.recipeSlotOffsets[r + 1] - idx.recipeSlotOffsets[r];
                if (idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:brewing")) {
                    // the three bottle slots are deliberately folded into one
                    nonEmpty = layout.get().getRecipeSlotsView().getSlotViews(RecipeIngredientRole.INPUT).stream()
                            .filter(v -> !v.isEmpty()).map(v -> v.getItemStacks().map(net.minecraft.world.item.ItemStack::hashItemAndComponents).toList())
                            .distinct().count();
                }
                if (nonEmpty != ours && !RecipeIndex.bit(idx.approximated, r)) {
                    mismatched++;
                    String c = idx.categoryUid[idx.recipeCategoryId[r]];
                    mismatchByCat.merge(c + " jei=" + nonEmpty + " ours=" + ours, 1, Integer::sum);
                }
            }
        }
        s.log("V1 createRecipeLayoutDrawable: measured=" + measured + " present=" + present + " avg="
                + (measured == 0 ? "-" : Diagnostics.ms(nanos / measured)) + "ms slotMismatch=" + mismatched
                + " (non-RecipeHolder recipes seen=" + nonHolder + ")");
        mismatchByCat.forEach((k, v) -> s.log("  mismatch " + k + " x" + v));
        s.check(measured == 0 || present == measured, "V1 layout drawable obtainable without rendering");
        s.check(mismatched == 0, "V1 index slot structure matches JEI layout input slots");
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<? extends IRecipeLayoutDrawable<?>> create(IRecipeManager rm, IRecipeCategory<T> cat, Object recipe,
                                                                          mezz.jei.api.recipe.IFocusGroup focus) {
        return rm.createRecipeLayoutDrawable(cat, (T) recipe, focus);
    }
}
