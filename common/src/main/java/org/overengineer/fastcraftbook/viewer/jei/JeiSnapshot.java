package org.overengineer.fastcraftbook.viewer.jei;

import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;

import java.util.List;
import java.util.Locale;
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
    public long collectNanos() {
        return extractor.stats.collectNanos;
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
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void hashRecipes(IndexCacheStore.Hasher md) {
        for (JeiRecipeExtractor.CategoryRecipes cr : categories) {
            IRecipeCategory category = cr.category();
            md.add("cat:" + category.getRecipeType().getUid() + "#" + cr.recipes().size());
            int pos = 0;
            for (Object recipe : cr.recipes()) {
                ResourceLocation name = null;
                try {
                    name = category.getRegistryName(recipe);
                } catch (RuntimeException ignored) {
                    // synthetic recipe without a name
                }
                if (name != null) {
                    md.add(name);
                    if (recipe instanceof RecipeHolder<?> holder) {
                        md.addLong(IndexCacheStore.contentHash(holder.value(), registries));
                    }
                } else {
                    // unnamed recipes are identified by position and class only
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
    public String buildStats(int recipes) {
        JeiRecipeExtractor.Stats s = extractor.stats;
        return " path1=" + s.path1 + " path3=" + s.path3 + " path4=" + s.path4 + " ("
                + (recipes == 0 ? "0" : String.format(Locale.ROOT, "%.2f", 100.0 * s.path4 / recipes)) + "%) skipped="
                + s.skipped + " variants=" + extractor.variants.size();
    }

    @Override
    public @Nullable String buildNote() {
        JeiRecipeExtractor.Stats s = extractor.stats;
        if (s.clientThreadCategories.isEmpty()) {
            return null;
        }
        return "Recipe layouts of " + s.clientThreadCategories.size() + " JEI categories were read on the client thread ("
                + Diagnostics.ms(s.clientThreadNanos) + " ms in slices): " + s.clientThreadCategories;
    }

    @Override
    public String buildTimings() {
        JeiRecipeExtractor.Stats s = extractor.stats;
        return "collect=" + Diagnostics.ms(s.collectNanos) + " extract=" + Diagnostics.ms(s.extractNanos) + " assemble="
                + Diagnostics.ms(s.buildNanos);
    }
}
