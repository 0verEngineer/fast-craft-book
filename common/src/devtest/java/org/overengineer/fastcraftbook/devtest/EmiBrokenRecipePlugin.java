package org.overengineer.fastcraftbook.devtest;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Dev only (loaded by EMI only): a recipe in its own category whose backing vanilla recipe throws when read, once the
 * test switches {@link IndexTests#brokenVanilla} on. The index must skip it, count it and write one warning line
 * ({@link IndexTests}); the JEI counterpart is the plugin in {@link SyntheticRecipesPlugin}.
 */
@EmiEntrypoint
public final class EmiBrokenRecipePlugin implements EmiPlugin {
    private static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
            ResourceLocation.fromNamespaceAndPath("fcbtest", "broken"), EmiStack.of(Items.BARRIER));

    @Override
    public void register(EmiRegistry registry) {
        registry.addCategory(CATEGORY);
        registry.addRecipe(new BrokenEmiRecipe());
    }

    private static final class BrokenEmiRecipe implements EmiRecipe {
        private final RecipeHolder<?> backing = BrokenRecipe.holder(IndexTests.BROKEN_VIEWER_ID);

        @Override
        public EmiRecipeCategory getCategory() {
            return CATEGORY;
        }

        @Override
        public @Nullable ResourceLocation getId() {
            return IndexTests.BROKEN_VIEWER_ID;
        }

        @Override
        public List<EmiIngredient> getInputs() {
            return List.of(EmiStack.of(Items.STRUCTURE_VOID));
        }

        @Override
        public List<EmiStack> getOutputs() {
            return List.of(EmiStack.of(Items.BARRIER));
        }

        @Override
        public int getDisplayWidth() {
            return 18;
        }

        @Override
        public int getDisplayHeight() {
            return 18;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
        }

        @Override
        public @Nullable RecipeHolder<?> getBackingRecipe() {
            return backing;
        }
    }
}
