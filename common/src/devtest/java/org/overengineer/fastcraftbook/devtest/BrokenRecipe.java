package org.overengineer.fastcraftbook.devtest;

import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * The recipe object of the "broken recipe" checks (Aquaculture's fillet recipes in ATM11): a plain shapeless crafting
 * recipe whose ingredients throw when read (an unbound tag). It behaves until the in-game test switches
 * {@link IndexTests#brokenVanilla} on. JEI registers it directly ({@link SyntheticRecipesPlugin}); the EMI and REI test
 * plugins hand it to the viewer as the backing recipe of their own recipe, which is where the book reads it from.
 */
final class BrokenRecipe {
    private BrokenRecipe() {
    }

    static RecipeHolder<CraftingRecipe> holder(ResourceLocation id) {
        NonNullList<Ingredient> ings = NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.STRUCTURE_VOID));
        ShapelessRecipe recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(Items.BARRIER), ings) {
            @Override
            public NonNullList<Ingredient> getIngredients() {
                if (IndexTests.brokenVanilla) {
                    throw new UnsupportedOperationException("Tag TagKey[minecraft:item / c:tools/knife] can't be dereferenced (test)");
                }
                return super.getIngredients();
            }
        };
        return new RecipeHolder<>(id, recipe);
    }
}
