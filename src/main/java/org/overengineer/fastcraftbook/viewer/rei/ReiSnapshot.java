package org.overengineer.fastcraftbook.viewer.rei;

import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.display.Display;
import net.minecraft.core.RegistryAccess;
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

/** REI's categories and displays for one index build (see {@link ReiRecipeExtractor}). */
final class ReiSnapshot implements RecipeSnapshot {
    private final ReiRecipeExtractor extractor;
    private final List<ReiRecipeExtractor.CategoryRecipes> categories = new ArrayList<>();
    private final RegistryAccess registries;

    /** Client thread: copies REI's lists and each display's origin (a map lookup per display). */
    ReiSnapshot(RegistryAccess registries, boolean includeHidden) {
        long t0 = System.nanoTime();
        this.registries = registries;
        this.extractor = new ReiRecipeExtractor(registries);
        DisplayRegistry displays = DisplayRegistry.getInstance();
        for (CategoryRegistry.CategoryConfiguration<?> config : CategoryRegistry.getInstance()) {
            String uid = ReiRecipeExtractor.uid(config.getCategoryIdentifier().getIdentifier());
            if (ReiRecipeExtractor.isInformational(uid)) {
                continue;
            }
            List<Display> list = new ArrayList<>();
            List<Object> origins = new ArrayList<>();
            for (Display d : displays.get(config.getCategoryIdentifier())) {
                if (!includeHidden && displays.isDisplayInvisible(d)) {
                    continue;
                }
                list.add(d);
                origins.add(displays.getDisplayOrigin(d));
            }
            categories.add(new ReiRecipeExtractor.CategoryRecipes(config, uid, list, origins));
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
        return categories.get(category).uid();
    }

    @Override
    public Object categoryHandle(int category) {
        return categories.get(category).category();
    }

    @Override
    public int recipeCount(int category) {
        return categories.get(category).displays().size();
    }

    @Override
    public Object recipeHandle(int category, int position) {
        return categories.get(category).displays().get(position);
    }

    @Override
    public void hashRecipes(IndexCacheStore.Hasher md) {
        for (ReiRecipeExtractor.CategoryRecipes cr : categories) {
            md.add("cat:" + cr.uid() + "#" + cr.displays().size());
            for (int pos = 0; pos < cr.displays().size(); pos++) {
                Display d = cr.displays().get(pos);
                String key = ReiRecipeExtractor.key(cr.uid(), d);
                if (key != null) {
                    md.add(key);
                    RecipeHolder<?> backing = ReiRecipeExtractor.backing(d, cr.origins().get(pos));
                    if (backing != null) {
                        md.addLong(IndexCacheStore.contentHash(backing.value(), registries));
                    }
                } else {
                    md.add("#" + pos + ":" + d.getClass().getName());
                }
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
        ReiRecipeExtractor.Stats s = extractor.stats;
        return "collect=" + Diagnostics.ms(s.collectNanos) + " extract=" + Diagnostics.ms(s.extractNanos) + " assemble="
                + Diagnostics.ms(s.buildNanos);
    }

    @Override
    public String buildStats(int recipes) {
        ReiRecipeExtractor.Stats s = extractor.stats;
        return " path1=" + s.path1 + " path3=" + s.path3 + " path4=" + s.path4 + " ("
                + (recipes == 0 ? "0" : String.format(Locale.ROOT, "%.2f", 100.0 * s.path4 / recipes)) + "%) skipped="
                + s.skipped + " variants=" + extractor.variants.size();
    }

    @Override
    public @Nullable String buildNote() {
        ReiRecipeExtractor.Stats s = extractor.stats;
        if (s.clientThreadCategories.isEmpty()) {
            return null;
        }
        return "Displays of " + s.clientThreadCategories.size() + " REI categories were read on the client thread ("
                + Diagnostics.ms(s.clientThreadNanos) + " ms in slices): " + s.clientThreadCategories;
    }
}
