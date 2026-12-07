package org.overengineer.fastcraftbook.viewer.emi;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.index.CategoryHashing;
import org.overengineer.fastcraftbook.index.OutputHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.ExtractionLoop;
import org.overengineer.fastcraftbook.viewer.ExtractionStats;
import org.overengineer.fastcraftbook.viewer.ItemNameHashes;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
import org.overengineer.fastcraftbook.viewer.IngredientMemo;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** EMI's category and recipe lists for one index build (see {@link EmiRecipeExtractor}). */
final class EmiSnapshot implements RecipeSnapshot {
    private final EmiRecipeExtractor extractor;
    private final List<EmiRecipeExtractor.CategoryRecipes> categories = new ArrayList<>();
    private final RegistryAccess registries;

    /** Client thread: copies EMI's lists (cheap, no per-recipe work). */
    EmiSnapshot(RegistryAccess registries) {
        long t0 = System.nanoTime();
        this.registries = registries;
        this.extractor = new EmiRecipeExtractor(registries);
        EmiRecipeManager manager = EmiApi.getRecipeManager();
        for (EmiRecipeCategory category : manager.getCategories()) {
            if (EmiRecipeExtractor.isInformational(category.getId())) {
                continue;
            }
            try {
                categories.add(new EmiRecipeExtractor.CategoryRecipes(category, List.copyOf(manager.getRecipes(category))));
            } catch (RuntimeException | LinkageError e) {
                extractor.stats.failCategory(String.valueOf(category.getId()), e);
            }
        }
        extractor.stats.collectNanos = System.nanoTime() - t0;
    }

    @Override
    public Object recipeHandle(int category, int position) {
        return categories.get(category).recipes().get(position);
    }

    @Override
    public CategoryHashing.@Nullable Result hashCategories(ItemNameHashes items, CategoryHashing.Options options) {
        IngredientMemo memo = extractor.memo();
        return CategoryHashing.compute(new CategoryHashing.Source<Recipe<?>>() {
            @Override
            public int categories() {
                return categories.size();
            }

            @Override
            public String uid(int c) {
                return categories.get(c).category().getId().toString();
            }

            @Override
            public int count(int c) {
                return categories.get(c).recipes().size();
            }

            @Override
            public @Nullable String key(int c, int pos) {
                EmiRecipeExtractor.CategoryRecipes cr = categories.get(c);
                return EmiRecipeExtractor.key(cr.category(), cr.recipes().get(pos));
            }

            @Override
            public @Nullable Recipe<?> content(int c, int pos) {
                RecipeHolder<?> backing = null;
                try {
                    backing = categories.get(c).recipes().get(pos).getBackingRecipe();
                } catch (RuntimeException | LinkageError ignored) {
                    // no vanilla object
                }
                return backing == null ? null : backing.value();
            }

            @Override
            public String unnamed(int c, int pos) {
                return categories.get(c).recipes().get(pos).getClass().getName();
            }
        }, recipe -> IndexCacheStore.contentHash(recipe, registries, items, memo), options);
    }

    @Override
    public void finish() {
        extractor.memo().clear();
    }

    @Override
    public @Nullable RecipeIndex build(BooleanSupplier cancelled, @Nullable ClientThread clientThread,
                                       @Nullable ExtractionLoop.Reuse reuse) {
        return extractor.build(categories, cancelled, clientThread, reuse);
    }

    @Override
    public ExtractionLoop loop() {
        return extractor.loop;
    }

    @Override
    public int recipeCount() {
        int n = 0;
        for (var c : categories) {
            n += c.recipes().size();
        }
        return n;
    }

    @Override
    public @Nullable OutputHashes verify(boolean[] which, BooleanSupplier cancelled, @Nullable ClientThread clientThread,
                                         ExtractionStats failures, BuildProgress.@Nullable Phase phase) {
        return extractor.verify(categories, which, cancelled, clientThread, failures, phase);
    }

    @Override
    public int[] sourcePositions() {
        return extractor.loop.sourcePositions;
    }

    @Override
    public ItemVariants variants() {
        return extractor.variants;
    }

    @Override
    public ExtractionStats stats() {
        return extractor.stats;
    }

    @Override
    public String clientThreadNote(int categories) {
        return "Recipes of " + categories + " EMI categories";
    }
}
