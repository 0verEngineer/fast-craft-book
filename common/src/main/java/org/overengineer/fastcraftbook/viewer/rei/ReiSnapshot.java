package org.overengineer.fastcraftbook.viewer.rei;

import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.display.Display;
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
    public Object recipeHandle(int category, int position) {
        return categories.get(category).displays().get(position);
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
                return categories.get(c).uid();
            }

            @Override
            public int count(int c) {
                return categories.get(c).displays().size();
            }

            @Override
            public @Nullable String key(int c, int pos) {
                ReiRecipeExtractor.CategoryRecipes cr = categories.get(c);
                return ReiRecipeExtractor.key(cr.uid(), cr.displays().get(pos));
            }

            @Override
            public @Nullable Recipe<?> content(int c, int pos) {
                ReiRecipeExtractor.CategoryRecipes cr = categories.get(c);
                RecipeHolder<?> backing = null;
                try {
                    backing = ReiRecipeExtractor.backing(cr.displays().get(pos), cr.origins().get(pos));
                } catch (RuntimeException | LinkageError ignored) {
                    // no vanilla object
                }
                return backing == null ? null : backing.value();
            }

            @Override
            public String unnamed(int c, int pos) {
                return categories.get(c).displays().get(pos).getClass().getName();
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
            n += c.displays().size();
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
        return "Displays of " + categories + " REI categories";
    }
}
