package org.overengineer.fastcraftbook.devtest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Test recipe whose result depends on its ingredients, like the material variants of furniture mods (BettaCraft's
 * aquarium cabinet takes any stone and becomes a cabinet of that stone): a shapeless recipe with the stone brick
 * wall as its fixed example result; crafting it gives the wall of the stone block in the grid. Data:
 * {@code data/fcbtest/recipe/material_variant_wall.json}. The serializer is registered by the loader glue of the
 * test harness (dev runtime only); the integrated server crafts with the same class.
 */
final class MaterialVariantRecipe extends ShapelessRecipe {
    static final ResourceLocation SERIALIZER_ID = ResourceLocation.fromNamespaceAndPath("fcbtest", "material_variant");
    static final ResourceLocation RECIPE_ID = ResourceLocation.fromNamespaceAndPath("fcbtest", "material_variant_wall");
    static final RecipeSerializer<MaterialVariantRecipe> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<MaterialVariantRecipe> codec =
                RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(MaterialVariantRecipe::new, r -> r);
        private final StreamCodec<RegistryFriendlyByteBuf, MaterialVariantRecipe> streamCodec =
                RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(MaterialVariantRecipe::new, r -> r);

        @Override
        public MapCodec<MaterialVariantRecipe> codec() {
            return codec;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, MaterialVariantRecipe> streamCodec() {
            return streamCodec;
        }
    };

    private MaterialVariantRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        for (ItemStack stack : input.items()) {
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
