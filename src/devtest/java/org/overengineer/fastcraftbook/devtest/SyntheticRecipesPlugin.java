package org.overengineer.fastcraftbook.devtest;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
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
        addDirectHolderRecipe(registration);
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

    /**
     * Reproduces a mod seen in the real pack: an enchanted book whose enchantment is a direct
     * (unregistered) holder. Such a stack cannot be written to NBT by name; the index cache must
     * still be written and loaded.
     */
    private static void addDirectHolderRecipe(IRecipeRegistration registration) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return;
        }
        var enchantments = connection.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        Enchantment sharpness = enchantments.get(Enchantments.SHARPNESS);
        if (sharpness == null) {
            return;
        }
        ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        m.set(Holder.direct(sharpness), 3);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(DataComponents.STORED_ENCHANTMENTS, m.toImmutable());
        registration.addRecipes(RecipeTypes.ANVIL, List.of(registration.getVanillaRecipeFactory()
                .createAnvilRecipe(new ItemStack(Items.IRON_SWORD), List.of(book), List.of(new ItemStack(Items.IRON_SWORD)),
                        ResourceLocation.fromNamespaceAndPath("fcbtest", "direct_holder_book"))));
    }
}
