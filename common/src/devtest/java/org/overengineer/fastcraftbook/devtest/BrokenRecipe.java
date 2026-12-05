package org.overengineer.fastcraftbook.devtest;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.List;

/**
 * The recipe object of the "broken recipe" checks (Aquaculture's fillet recipes in ATM11): a plain shapeless crafting
 * recipe whose ingredients throw when read (an unbound tag). It behaves until the in-game test switches
 * {@link IndexTests#brokenVanilla} on. JEI registers it directly ({@link SyntheticRecipesPlugin}); the REI test
 * plugin hands it to the viewer as the origin of its own display, which is where the book reads it from.
 */
final class BrokenRecipe {
    private BrokenRecipe() {
    }

    static RecipeHolder<CraftingRecipe> holder(Identifier id) {
        // placementInfo() is final and cached since 26.1: the ingredient itself throws, like the
        // placeholder tag in Aquaculture's recipes
        TagKey<Item> knife = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/knife"));
        net.minecraft.core.HolderSet<Item> fragile = new net.minecraft.core.HolderSet.ListBacked<Item>() {
            @Override
            protected List<Holder<Item>> contents() {
                if (IndexTests.brokenVanilla) {
                    throw new UnsupportedOperationException("Tag TagKey[minecraft:item / c:tools/knife] can't be dereferenced (test)");
                }
                return List.of(Items.STRUCTURE_VOID.builtInRegistryHolder());
            }

            @Override
            public boolean isBound() {
                return true;
            }

            @Override
            public com.mojang.datafixers.util.Either<TagKey<Item>, List<Holder<Item>>> unwrap() {
                return com.mojang.datafixers.util.Either.left(knife);
            }

            @Override
            public java.util.Optional<TagKey<Item>> unwrapKey() {
                return java.util.Optional.of(knife);
            }

            @Override
            public boolean contains(Holder<Item> value) {
                return contents().contains(value);
            }
        };
        ShapelessRecipe recipe = new ShapelessRecipe(new net.minecraft.world.item.crafting.Recipe.CommonInfo(true),
                new net.minecraft.world.item.crafting.CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
                new net.minecraft.world.item.ItemStackTemplate(Items.BARRIER, 1), List.of(Ingredient.of(fragile)));
        return new RecipeHolder<CraftingRecipe>(net.minecraft.resources.ResourceKey.create(Registries.RECIPE, id), recipe);
    }
}
