package org.overengineer.fastcraftbook.devtest;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Dev only: adds {@code -Dfastcraftbook.synthetic=N} fake crafting recipes to JEI so the whole
 * pipeline can be measured at modpack scale (~100k recipes) in a vanilla dev client.
 * The server does not know these recipes; they are for index/UI performance only.
 */
@JeiPlugin
public final class SyntheticRecipesPlugin implements IModPlugin {
    private static final int COUNT = Integer.getInteger("fastcraftbook.synthetic", 0);

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("fastcraftbook", "devtest_synthetic");
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        if (COUNT <= 0) {
            return;
        }
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).toList();
        List<TagKey<Item>> tags = List.of(ItemTags.PLANKS, ItemTags.LOGS, ItemTags.WOOL, ItemTags.STONE_CRAFTING_MATERIALS,
                ItemTags.COALS, ItemTags.SAND, ItemTags.WOODEN_SLABS);
        Random rnd = new Random(1234);
        List<RecipeHolder<CraftingRecipe>> recipes = new ArrayList<>(COUNT);
        for (int i = 0; i < COUNT; i++) {
            int n = 1 + rnd.nextInt(9);
            NonNullList<Ingredient> ings = NonNullList.create();
            for (int k = 0; k < n; k++) {
                if (rnd.nextDouble() < 0.3) {
                    ings.add(Ingredient.of(tags.get(rnd.nextInt(tags.size()))));
                } else {
                    // skewed towards a popular subset
                    int idx = (int) (Math.pow(rnd.nextDouble(), 3) * items.size());
                    ings.add(Ingredient.of(items.get(idx)));
                }
            }
            ItemStack result = new ItemStack(items.get(rnd.nextInt(items.size())), 1 + rnd.nextInt(4));
            ShapelessRecipe recipe = new ShapelessRecipe("", CraftingBookCategory.MISC, result, ings);
            recipes.add(new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("fcbtest", "synthetic_" + i), recipe));
        }
        registration.addRecipes(RecipeTypes.CRAFTING, recipes);
    }
}
