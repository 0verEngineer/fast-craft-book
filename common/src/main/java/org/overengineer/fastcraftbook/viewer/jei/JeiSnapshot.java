package org.overengineer.fastcraftbook.viewer.jei;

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

import java.util.List;
import java.util.function.BooleanSupplier;

/** JEI's category and recipe lists for one index build (see {@link JeiRecipeExtractor}). */
final class JeiSnapshot implements RecipeSnapshot {
    private final JeiRecipeExtractor extractor;
    private final List<JeiRecipeExtractor.CategoryRecipes> categories;
    private final RegistryAccess registries;

    JeiSnapshot(JeiRecipeExtractor extractor, RegistryAccess registries) {
        this.extractor = extractor;
        this.registries = registries;
        this.categories = extractor.collect();
    }

    @Override
    public int categoryCount() {
        return categories.size();
    }

    @Override
    public String categoryUid(int category) {
        return categories.get(category).category().getRecipeType().getUid().toString();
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
        for (JeiRecipeExtractor.CategoryRecipes cr : categories) {
            List<?> recipes = cr.recipes();
            b.begin(cr.category().getRecipeType().getUid().toString(), recipes.size());
            for (int pos = 0; pos < recipes.size(); pos++) {
                Object recipe = recipes.get(pos);
                String key = JeiRecipeExtractor.key(cr.category(), recipe);
                long element;
                if (key != null) {
                    element = CategoryHashes.hash(key);
                    if (recipe instanceof RecipeHolder<?> holder) {
                        element = element * 31 + IndexCacheStore.contentHash(holder.value(), registries, items);
                    }
                } else {
                    // unnamed recipes are identified by position and class only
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
        return "Recipe layouts of " + categories + " JEI categories";
    }
}
