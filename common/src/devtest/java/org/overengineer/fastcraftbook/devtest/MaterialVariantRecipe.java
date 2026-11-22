package org.overengineer.fastcraftbook.devtest;

import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Test recipe whose result depends on its ingredients, like the material variants of furniture mods (BettaCraft's
 * aquarium cabinet takes any stone and becomes a cabinet of that stone): a shapeless recipe with the stone brick
 * wall as its fixed example result; crafting it gives the wall of the stone block in the grid. Data:
 * {@code data/fcbtest/recipes/material_variant_wall.json}. The serializer is registered by the loader glue of the
 * test harness (dev runtime only); the integrated server crafts with the same class.
 */
final class MaterialVariantRecipe extends ShapelessRecipe {
    static final ResourceLocation SERIALIZER_ID = new ResourceLocation("fcbtest", "material_variant");
    static final ResourceLocation RECIPE_ID = new ResourceLocation("fcbtest", "material_variant_wall");
    static final RecipeSerializer<MaterialVariantRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MaterialVariantRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new MaterialVariantRecipe(RecipeSerializer.SHAPELESS_RECIPE.fromJson(id, json));
        }

        @Override
        public MaterialVariantRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            return new MaterialVariantRecipe(RecipeSerializer.SHAPELESS_RECIPE.fromNetwork(id, buf));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, MaterialVariantRecipe recipe) {
            RecipeSerializer.SHAPELESS_RECIPE.toNetwork(buf, recipe);
        }
    };

    private MaterialVariantRecipe(ShapelessRecipe base) {
        super(base.getId(), base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        for (ItemStack stack : input.getItems()) {
            Item wall = wallOf(stack);
            if (wall != null) {
                return new ItemStack(wall, 2);
            }
        }
        return super.assemble(input, registries);
    }

    static Item wallOf(ItemStack stack) {
        if (stack.is(Items.COBBLESTONE)) return Items.COBBLESTONE_WALL;
        if (stack.is(Items.GRANITE)) return Items.GRANITE_WALL;
        if (stack.is(Items.STONE_BRICKS)) return Items.STONE_BRICK_WALL;
        return null;
    }
}
