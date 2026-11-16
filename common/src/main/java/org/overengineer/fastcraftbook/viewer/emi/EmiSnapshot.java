package org.overengineer.fastcraftbook.viewer.emi;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
            categories.add(new EmiRecipeExtractor.CategoryRecipes(category, List.copyOf(manager.getRecipes(category))));
        }
        extractor.stats.collectNanos = System.nanoTime() - t0;
    }

    @Override
    public long collectNanos() {
        return extractor.stats.collectNanos;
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
    public void hashRecipes(IndexCacheStore.Hasher md) {
        for (EmiRecipeExtractor.CategoryRecipes cr : categories) {
            md.add("cat:" + cr.category().getId() + "#" + cr.recipes().size());
            int pos = 0;
            for (EmiRecipe recipe : cr.recipes()) {
                ResourceLocation id = null;
                try {
                    id = recipe.getId();
                } catch (RuntimeException ignored) {
                    // recipe without an id
                }
                if (id != null) {
                    md.add(id);
                    RecipeHolder<?> backing = null;
                    try {
                        backing = recipe.getBackingRecipe();
                    } catch (RuntimeException ignored) {
                        // no vanilla object
                    }
                    if (backing != null) {
                        md.addLong(IndexCacheStore.contentHash(backing.value(), registries));
                    }
                } else {
                    md.add("#" + pos + ":" + recipe.getClass().getName());
                }
                pos++;
            }
        }
    }

    @Override
    public @Nullable RecipeIndex build(BooleanSupplier cancelled, @Nullable ClientThread clientThread) {
        return extractor.build(categories, cancelled, clientThread);
    }

    @Override
    public int[] sourcePositions() {
        return extractor.sourcePositions;
    }

    @Override
    public ItemVariants variants() {
        return extractor.variants;
    }

    @Override
    public String buildTimings() {
        EmiRecipeExtractor.Stats s = extractor.stats;
        return "collect=" + Diagnostics.ms(s.collectNanos) + " extract=" + Diagnostics.ms(s.extractNanos) + " assemble="
                + Diagnostics.ms(s.buildNanos);
    }

    @Override
    public String buildStats(int recipes) {
        EmiRecipeExtractor.Stats s = extractor.stats;
        return " path1=" + s.path1 + " path3=" + s.path3 + " path4=" + s.path4 + " ("
                + (recipes == 0 ? "0" : String.format(Locale.ROOT, "%.2f", 100.0 * s.path4 / recipes)) + "%) skipped="
                + s.skipped + " variants=" + extractor.variants.size();
    }

    @Override
    public @Nullable String buildNote() {
        EmiRecipeExtractor.Stats s = extractor.stats;
        if (s.clientThreadCategories.isEmpty()) {
            return null;
        }
        return "Recipes of " + s.clientThreadCategories.size() + " EMI categories were read on the client thread ("
                + Diagnostics.ms(s.clientThreadNanos) + " ms in slices): " + s.clientThreadCategories;
    }
}
