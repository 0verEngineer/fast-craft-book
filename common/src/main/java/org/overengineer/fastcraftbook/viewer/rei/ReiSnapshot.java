package org.overengineer.fastcraftbook.viewer.rei;

import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.display.Display;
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
            try {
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
            } catch (RuntimeException | LinkageError e) {
                extractor.stats.failCategory(uid, e);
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
    public CategoryHashes hashCategories(ItemNameHashes items) {
        CategoryHashes.Builder b = new CategoryHashes.Builder();
        for (ReiRecipeExtractor.CategoryRecipes cr : categories) {
            b.begin(cr.uid(), cr.displays().size());
            for (int pos = 0; pos < cr.displays().size(); pos++) {
                Display d = cr.displays().get(pos);
                String key = ReiRecipeExtractor.key(cr.uid(), d);
                long element;
                if (key != null) {
                    element = CategoryHashes.hash(key);
                    RecipeHolder<?> backing = null;
                    try {
                        backing = ReiRecipeExtractor.backing(d, cr.origins().get(pos));
                    } catch (RuntimeException | LinkageError ignored) {
                        // no vanilla object
                    }
                    if (backing != null) {
                        element = element * 31 + IndexCacheStore.contentHash(backing.value(), registries, items);
                    }
                } else {
                    element = CategoryHashes.hash("#" + pos + ":" + d.getClass().getName());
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
        return "Displays of " + categories + " REI categories";
    }
}
