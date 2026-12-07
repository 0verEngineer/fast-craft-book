package org.overengineer.fastcraftbook.devtest;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import com.mojang.blaze3d.systems.RenderSystem;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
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
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath("fastcraftbook", "devtest_synthetic");
    }

    /** A recipe of the render-thread-only test category: one input, one output. */
    public record RenderOnlyRecipe(Item input, Item output) {
    }

    public static final IRecipeType<RenderOnlyRecipe> RENDER_ONLY =
            IRecipeType.create("fcbtest", "render_only", RenderOnlyRecipe.class);

    /**
     * Like a mod category that only works on the render thread: setRecipe throws elsewhere. The
     * index must still read its layouts (on the client thread, M05) instead of approximating them.
     */
    private static final class RenderOnlyCategory implements IRecipeCategory<RenderOnlyRecipe> {
        @Override
        public IRecipeType<RenderOnlyRecipe> getRecipeType() {
            return RENDER_ONLY;
        }

        @Override
        public Component getTitle() {
            return Component.literal("Render thread only (test)");
        }

        @Override
        public int getWidth() {
            return 60;
        }

        @Override
        public int getHeight() {
            return 20;
        }

        @Override
        public IDrawable getIcon() {
            return null;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, RenderOnlyRecipe recipe, IFocusGroup focuses) {
            if (!RenderSystem.isOnRenderThread()) {
                throw new IllegalStateException("this test category only works on the render thread");
            }
            builder.addSlot(RecipeIngredientRole.INPUT, 1, 1).addItemStack(new ItemStack(recipe.input()));
            builder.addSlot(RecipeIngredientRole.OUTPUT, 40, 1).addItemStack(new ItemStack(recipe.output()));
        }
    }

    /**
     * A recipe of a mod class that does not say what it needs: the category reads {@link IndexTests#opaqueInput}
     * when the layout is built, so the content of the recipe can change under the same id (a script, another
     * server's datapack) without anything the disk cache hashes changing.
     */
    public record OpaqueRecipe(String id) {
    }

    public static final IRecipeType<OpaqueRecipe> OPAQUE = IRecipeType.create("fcbtest", "opaque", OpaqueRecipe.class);

    private static final class OpaqueCategory implements IRecipeCategory<OpaqueRecipe> {
        @Override
        public IRecipeType<OpaqueRecipe> getRecipeType() {
            return OPAQUE;
        }

        @Override
        public Component getTitle() {
            return Component.literal("Opaque recipes (test)");
        }

        @Override
        public int getWidth() {
            return 60;
        }

        @Override
        public int getHeight() {
            return 20;
        }

        @Override
        public IDrawable getIcon() {
            return null;
        }

        @Override
        public Identifier getRegistryName(OpaqueRecipe recipe) {
            return Identifier.fromNamespaceAndPath("fcbtest", recipe.id());
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, OpaqueRecipe recipe, IFocusGroup focuses) {
            builder.addSlot(RecipeIngredientRole.INPUT, 1, 1).addItemStack(new ItemStack(IndexTests.opaqueInputNow()));
            builder.addSlot(RecipeIngredientRole.OUTPUT, 40, 1).addItemStack(new ItemStack(IndexTests.opaqueOutput, IndexTests.opaqueCount));
        }
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new RenderOnlyCategory(), new OpaqueCategory());
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        addDirectHolderRecipe(registration);
        addBrokenVanillaRecipe(registration);
        registration.addRecipes(OPAQUE, List.of(new OpaqueRecipe("opaque_1"), new OpaqueRecipe("opaque_2")));
        registration.addRecipes(RENDER_ONLY, List.of(new RenderOnlyRecipe(Items.DIAMOND, Items.EMERALD),
                new RenderOnlyRecipe(Items.EMERALD, Items.DIAMOND), new RenderOnlyRecipe(Items.GOLD_INGOT, Items.IRON_INGOT)));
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
                    ings.add(Ingredient.of(BuiltInRegistries.ITEM.getOrThrow(tags.get(rnd.nextInt(tags.size())))));
                } else {
                    // skewed towards a popular subset
                    int idx = (int) (Math.pow(rnd.nextDouble(), 3) * items.size());
                    ings.add(Ingredient.of(items.get(idx)));
                }
            }
            ItemStack result = new ItemStack(items.get(rnd.nextInt(items.size())), 1 + rnd.nextInt(4));
            ShapelessRecipe recipe = new ShapelessRecipe(new net.minecraft.world.item.crafting.Recipe.CommonInfo(true),
                    new net.minecraft.world.item.crafting.CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
                    new net.minecraft.world.item.ItemStackTemplate(result.getItem(), result.getCount()), ings);
            recipes.add(new RecipeHolder<>(net.minecraft.resources.ResourceKey.create(Registries.RECIPE,
                    Identifier.fromNamespaceAndPath("fcbtest", "synthetic_" + i)), recipe));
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
        var enchantments = connection.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Enchantment sharpness = enchantments.getValue(Enchantments.SHARPNESS);
        if (sharpness == null) {
            return;
        }
        ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        m.set(Holder.direct(sharpness), 3);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(DataComponents.STORED_ENCHANTMENTS, m.toImmutable());
        registration.addRecipes(RecipeTypes.ANVIL, List.of(registration.getVanillaRecipeFactory()
                .createAnvilRecipe(new ItemStack(Items.IRON_SWORD), List.of(book), List.of(new ItemStack(Items.IRON_SWORD)),
                        Identifier.fromNamespaceAndPath("fcbtest", "direct_holder_book"))));
    }

    /**
     * Reproduces Aquaculture's fillet recipes in ATM11: a plain shapeless crafting recipe whose
     * ingredients throw when read (an unbound tag). It behaves until the in-game test switches
     * {@link IndexTests#brokenVanilla} on, so JEI itself registers it normally.
     */
    private static void addBrokenVanillaRecipe(IRecipeRegistration registration) {
        registration.addRecipes(RecipeTypes.CRAFTING, List.of(BrokenRecipe.holder(IndexTests.BROKEN_ID)));
    }
}
