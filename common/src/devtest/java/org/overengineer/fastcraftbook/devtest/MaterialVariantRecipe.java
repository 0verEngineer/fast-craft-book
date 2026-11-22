package org.overengineer.fastcraftbook.devtest;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.List;

/**
 * Test recipe whose result depends on its ingredients, like the material variants of furniture mods (BettaCraft's
 * aquarium cabinet takes any stone and becomes a cabinet of that stone): a shapeless recipe with the stone brick
 * wall as its fixed example result; crafting it gives the wall of the stone block in the grid. Data:
 * {@code data/fcbtest/recipe/material_variant_wall.json}. The serializer is registered by the loader glue of the
 * test harness (dev runtime only); the integrated server crafts with the same class.
 */
final class MaterialVariantRecipe extends ShapelessRecipe {
    static final Identifier SERIALIZER_ID = Identifier.fromNamespaceAndPath("fcbtest", "material_variant");
    static final Identifier RECIPE_ID = Identifier.fromNamespaceAndPath("fcbtest", "material_variant_wall");
    private static final MapCodec<MaterialVariantRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Recipe.CommonInfo.MAP_CODEC.forGetter(r -> r.common),
            CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> r.book),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> r.example),
            Ingredient.CODEC.listOf(1, 9).fieldOf("ingredients").forGetter(r -> r.inputs)
    ).apply(i, MaterialVariantRecipe::new));
    private static final StreamCodec<RegistryFriendlyByteBuf, MaterialVariantRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, r -> r.common,
            CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> r.book,
            ItemStackTemplate.STREAM_CODEC, r -> r.example,
            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), r -> r.inputs,
            MaterialVariantRecipe::new);
    static final RecipeSerializer<MaterialVariantRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM_CODEC);

    private final Recipe.CommonInfo common;
    private final CraftingRecipe.CraftingBookInfo book;
    private final ItemStackTemplate example;
    private final List<Ingredient> inputs;

    private MaterialVariantRecipe(Recipe.CommonInfo common, CraftingRecipe.CraftingBookInfo book, ItemStackTemplate result,
                                  List<Ingredient> ingredients) {
        super(common, book, result, ingredients);
        this.common = common;
        this.book = book;
        this.example = result;
        this.inputs = ingredients;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public RecipeSerializer<ShapelessRecipe> getSerializer() {
        return (RecipeSerializer) SERIALIZER;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        for (ItemStack stack : input.items()) {
            Item wall = wallOf(stack);
            if (wall != null) {
                return new ItemStack(wall, 2);
            }
        }
        return super.assemble(input);
    }

    static Item wallOf(ItemStack stack) {
        if (stack.is(Items.COBBLESTONE)) return Items.COBBLESTONE_WALL;
        if (stack.is(Items.GRANITE)) return Items.GRANITE_WALL;
        if (stack.is(Items.STONE_BRICKS)) return Items.STONE_BRICK_WALL;
        return null;
    }
}
