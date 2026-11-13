package org.overengineer.fastcraftbook.feature;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.ItemStack;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.List;

/**
 * Replacement for brbe's built-in recipe viewer (plan 7.7): from a book entry, open JEI either
 * on exactly this recipe (recipeViewKey) or on the usages of its result (usageViewKey).
 */
public final class JeiLookup {
    private JeiLookup() {
    }

    @SuppressWarnings("unchecked")
    public static <T> boolean showRecipe(RecipeIndex idx, int recipe) {
        IJeiRuntime jei = BookRuntime.jei();
        if (jei == null || !(idx.categoryHandle[idx.recipeCategoryId[recipe]] instanceof IRecipeCategory<?> cat)) {
            return false;
        }
        IRecipeCategory<T> category = (IRecipeCategory<T>) cat;
        jei.getRecipesGui().showRecipes(category, List.of((T) idx.recipeHandle[recipe]), List.of());
        return true;
    }

    public static boolean showUsages(ItemStack result) {
        IJeiRuntime jei = BookRuntime.jei();
        if (jei == null || result.isEmpty()) {
            return false;
        }
        jei.getRecipesGui().show(jei.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, result));
        return true;
    }
}
