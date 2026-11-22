package org.overengineer.fastcraftbook.viewer.emi;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.CategoryHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.ExtractionLoop;
import org.overengineer.fastcraftbook.viewer.ExtractionStats;
import org.overengineer.fastcraftbook.viewer.ItemNameHashes;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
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
    public int categoryCount() {
        return categories.size();
    }

    @Override
    public String categoryUid(int category) {
        return categories.get(category).category().getId().toString();
    }

    @Override
    public Object categoryHandle(int category) {
        return categories.get(category).category();
    }

    @Override
    public int recipeCount(int category) {
        return categories.get(category).recipes().size();
    }

    @Override
    public Object recipeHandle(int category, int position) {
        return categories.get(category).recipes().get(position);
    }

    @Override
    public CategoryHashes hashCategories(ItemNameHashes items) {
        CategoryHashes.Builder b = new CategoryHashes.Builder();
        for (EmiRecipeExtractor.CategoryRecipes cr : categories) {
            b.begin(cr.category().getId().toString(), cr.recipes().size());
            for (int pos = 0; pos < cr.recipes().size(); pos++) {
                EmiRecipe recipe = cr.recipes().get(pos);
                String key = EmiRecipeExtractor.key(cr.category(), recipe);
                long element;
                if (key != null) {
                    element = CategoryHashes.hash(key);
                    RecipeHolder<?> backing = null;
                    try {
                        backing = recipe.getBackingRecipe();
                    } catch (RuntimeException | LinkageError ignored) {
                        // no vanilla object
                    }
                    if (backing != null) {
                        element = element * 31 + IndexCacheStore.contentHash(backing.value(), registries, items);
                    }
                } else {
                    element = CategoryHashes.hash("#" + pos + ":" + recipe.getClass().getName());
                }
                b.recipe(pos, key, element);
            }
            b.end();
        }
        return b.build();
    }

    @Override
    public @Nullable RecipeIndex build(BooleanSupplier cancelled, @Nullable ClientThread clientThread,
                                       @Nullable ExtractionLoop.Reuse reuse) {
        return extractor.build(categories, cancelled, clientThread, reuse);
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
