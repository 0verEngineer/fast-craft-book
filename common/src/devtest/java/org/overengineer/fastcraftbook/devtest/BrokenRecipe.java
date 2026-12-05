package org.overengineer.fastcraftbook.devtest;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.List;

/**
 * The recipe object of the "broken recipe" checks (Aquaculture's fillet recipes in ATM11): a plain shapeless crafting
 * recipe whose ingredients throw when read (an unbound tag). It behaves until the in-game test switches
 * {@link IndexTests#brokenVanilla} on. JEI registers it directly ({@link SyntheticRecipesPlugin}); the EMI and REI test
 * plugins hand it to the viewer as the backing recipe of their own recipe, which is where the book reads it from.
 */
final class BrokenRecipe {
    private BrokenRecipe() {
    }

    static RecipeHolder<CraftingRecipe> holder(Identifier id) {
        ShapelessRecipe recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(Items.BARRIER),
                List.of(Ingredient.of(Items.STRUCTURE_VOID))) {
            @Override
            public PlacementInfo placementInfo() {
                if (IndexTests.brokenVanilla) {
                    throw new UnsupportedOperationException("Tag TagKey[minecraft:item / c:tools/knife] can't be dereferenced (test)");
                }
                return super.placementInfo();
            }
        };
        return new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, id), recipe);
    }
}
