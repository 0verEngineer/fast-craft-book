package org.overengineer.fastcraftbook.viewer.rei;

import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.plugin.common.displays.crafting.CraftingDisplay;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeInputs;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Turns REI displays into {@link RecipeInput}s, like {@code JeiRecipeExtractor} does for JEI.
 *
 * <ol>
 *   <li>Path 1: displays filled from a plain vanilla {@link Recipe} (the display's origin, or the
 *       crafting display's own recipe) are read from it.</li>
 *   <li>Path 3: everything else from {@link Display#getInputEntries()}: one slot per non-empty
 *       {@link EntryIngredient}; non-item entries (fluids) make the slot unreliable.</li>
 *   <li>Path 4: a display whose entries throw becomes one unresolvable pseudo ingredient.</li>
 * </ol>
 * Runs on the index thread. A category that throws there is continued on the client thread in
 * slices, as with JEI.
 */
final class ReiRecipeExtractor {
    /** Snapshot of one category taken on the client thread. */
    record CategoryRecipes(CategoryRegistry.CategoryConfiguration<?> category, String uid, List<Display> displays,
                           List<Object> origins) {
    }

    static final class Stats {
        int path1, path3, path4, skipped;
        long collectNanos, extractNanos, buildNanos;
        final List<String> clientThreadCategories = new ArrayList<>();
        long clientThreadNanos;
    }

    private static final long SLICE_NANOS = 3_000_000L;
    /** Categories (after {@link #uid}) that only show information or happen in the world, not at a station. */
    private static final Set<String> INFORMATIONAL = Set.of("minecraft:information", "minecraft:info", "minecraft:fuel",
            "minecraft:composting", "minecraft:tag", "minecraft:beacon_base", "minecraft:beacon_payment",
            "minecraft:stripping", "minecraft:tilling", "minecraft:pathing", "minecraft:waxing", "minecraft:wax_scraping",
            "minecraft:oxidizing", "minecraft:oxidation_scraping", "jei:information");

    private final RecipeInputs inputs;
    final Stats stats = new Stats();
    final ItemVariants variants = new ItemVariants();
    int[] sourcePositions = new int[0];

    ReiRecipeExtractor(RegistryAccess registryAccess) {
        this.inputs = new RecipeInputs(registryAccess);
    }

    /**
     * The category id the index uses, the same as JEI and EMI ("minecraft:crafting"): REI names
     * some of its vanilla categories "minecraft:plugins/..." and two of them differently.
     */
    static String uid(Identifier id) {
        String path = id.getPath();
        if (id.getNamespace().equals("minecraft") && path.startsWith("plugins/")) {
            path = path.substring("plugins/".length());
        }
        if (id.getNamespace().equals("minecraft")) {
            path = switch (path) {
                case "campfire" -> "campfire_cooking";
                case "stone_cutting" -> "stonecutting";
                default -> path;
            };
        }
        return id.getNamespace() + ":" + path;
    }

    static boolean isInformational(String uid) {
        return INFORMATIONAL.contains(uid) || uid.contains("tag_recipes/") || uid.endsWith("/information")
                || uid.endsWith(":information");
    }

    /** Thrown on the index thread: the category goes to the client thread. */
    private static final class NeedsClientThread extends RuntimeException {
        NeedsClientThread() {
            super(null, null, false, false);
        }
    }

    @Nullable RecipeIndex build(List<CategoryRecipes> categories, BooleanSupplier cancelled,
                                @Nullable RecipeSnapshot.ClientThread clientThread) {
        long t0 = System.nanoTime();
        RecipeIndexBuilder builder = new RecipeIndexBuilder();
        int total = 0;
        for (CategoryRecipes cr : categories) {
            total += cr.displays().size();
        }
        int[] positions = new int[total];
        List<int[]> deferred = new ArrayList<>();
        for (int ci = 0; ci < categories.size(); ci++) {
            CategoryRecipes cr = categories.get(ci);
            int catId = builder.category(cr.uid(), cr.category());
            for (int pos = 0; pos < cr.displays().size(); pos++) {
                if ((pos & 1023) == 0 && cancelled.getAsBoolean()) {
                    return null;
                }
                RecipeInput in;
                try {
                    in = extract(cr, pos, catId, clientThread != null);
                } catch (NeedsClientThread e) {
                    deferred.add(new int[]{ci, catId, pos});
                    break;
                }
                if (in != null) {
                    positions[builder.add(in)] = pos;
                } else {
                    stats.skipped++;
                }
            }
        }
        if (!deferred.isEmpty() && clientThread != null) {
            int[] at = {0, deferred.get(0)[2]};
            boolean finished = clientThread.runSliced(() -> {
                long s0 = System.nanoTime();
                while (at[0] < deferred.size() && System.nanoTime() - s0 < SLICE_NANOS) {
                    int[] d = deferred.get(at[0]);
                    CategoryRecipes cr = categories.get(d[0]);
                    if (at[1] >= cr.displays().size()) {
                        stats.clientThreadCategories.add(cr.uid());
                        at[0]++;
                        at[1] = at[0] < deferred.size() ? deferred.get(at[0])[2] : 0;
                        continue;
                    }
                    RecipeInput in = extract(cr, at[1], d[1], false);
                    if (in != null) {
                        positions[builder.add(in)] = at[1];
                    } else {
                        stats.skipped++;
                    }
                    at[1]++;
                }
                stats.clientThreadNanos += System.nanoTime() - s0;
                return at[0] >= deferred.size();
            }, cancelled);
            if (!finished) {
                return null;
            }
        }
        sourcePositions = java.util.Arrays.copyOf(positions, builder.recipeCount());
        long t1 = System.nanoTime();
        RecipeIndex index = builder.build(BuiltInRegistries.ITEM.size());
        stats.extractNanos = t1 - t0;
        stats.buildNanos = System.nanoTime() - t1;
        return index;
    }

    static @Nullable String key(String uid, Display display) {
        try {
            return display.getDisplayLocation().map(id -> uid + "|" + id).orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The vanilla recipe a display was made from, if any. */
    static @Nullable RecipeHolder<?> backing(Display display, @Nullable Object origin) {
        if (origin instanceof RecipeHolder<?> h) {
            return h;
        }
        try {
            // REI 21 displays only name their recipe; the recipe objects exist only on the (integrated) server
            var location = display.getDisplayLocation();
            var mc = net.minecraft.client.Minecraft.getInstance();
            var server = mc.hasSingleplayerServer() ? mc.getSingleplayerServer() : null;
            if (location.isPresent() && server != null) {
                return server.getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.RECIPE, location.get())).orElse(null);
            }
        } catch (RuntimeException ignored) {
            // no vanilla object
        }
        return null;
    }

    private @Nullable RecipeInput extract(CategoryRecipes cr, int pos, int catId, boolean offThread) {
        Display display = cr.displays().get(pos);
        String key = key(cr.uid(), display);
        RecipeHolder<?> backing = backing(display, cr.origins().get(pos));
        Recipe<?> vanilla = backing == null ? null : backing.value();
        boolean fits2 = true;
        boolean fits3 = true;
        try {
            if (vanilla instanceof CraftingRecipe crafting) {
                fits2 = RecipeInputs.fits(crafting, 2);
                fits3 = RecipeInputs.fits(crafting, 3);
            } else if (display instanceof CraftingDisplay crafting) {
                fits2 = crafting.getWidth() <= 2 && crafting.getHeight() <= 2;
                fits3 = crafting.getWidth() <= 3 && crafting.getHeight() <= 3;
            }
        } catch (RuntimeException ignored) {
            // keep permissive defaults
        }

        // Path 1
        if (vanilla != null && RecipeInputs.isPlainVanilla(vanilla)) {
            RecipeInput in = inputs.fromVanilla(vanilla, catId, key, display, fits2, fits3);
            if (in != null) {
                stats.path1++;
                return in;
            }
        }

        // Path 3
        try {
            RecipeInput in = fromDisplay(display, catId, key, fits2, fits3);
            if (in != null) {
                stats.path3++;
            }
            return in;
        } catch (RuntimeException | LinkageError e) {
            if (offThread) {
                throw new NeedsClientThread();
            }
        }

        // Path 4
        stats.path4++;
        ItemStack result = vanilla != null ? inputs.safeResult(vanilla) : ItemStack.EMPTY;
        return inputs.input(catId, new int[][]{null}, new boolean[]{true}, null, result, key, display, fits2, fits3, true);
    }

    private @Nullable RecipeInput fromDisplay(Display display, int catId, String key, boolean fits2, boolean fits3) {
        List<int[]> slots = new ArrayList<>();
        List<Boolean> always = new ArrayList<>();
        List<Integer> amounts = new ArrayList<>();
        List<EntryIngredient> ins = display.getInputEntries();
        for (EntryIngredient ing : ins) {
            if (ing == null || ing.isEmpty()) {
                continue; // blank grid position
            }
            int[] ids = new int[ing.size()];
            int n = 0;
            int amount = 1;
            boolean nonItem = false;
            for (EntryStack<?> st : ing) {
                if (st.isEmpty()) {
                    continue;
                }
                if (st.getType() != VanillaEntryTypes.ITEM) {
                    nonItem = true; // a fluid or another non-item entry
                    continue;
                }
                ItemStack is = st.castValue();
                if (is.isEmpty()) {
                    continue;
                }
                if (n == 0) {
                    amount = is.getCount();
                }
                ids[n++] = variants.idForRecipe(is);
            }
            if (n == 0 && !nonItem) {
                continue; // nothing but empty entries: a blank grid position
            }
            slots.add(java.util.Arrays.copyOf(ids, n));
            always.add(nonItem || n == 0);
            amounts.add(Math.max(1, amount));
        }
        ItemStack result = firstItem(display.getOutputEntries());
        if (slots.isEmpty() && result.isEmpty()) {
            return null; // nothing usable
        }
        boolean[] al = new boolean[always.size()];
        int[] am = new int[amounts.size()];
        for (int i = 0; i < al.length; i++) {
            al[i] = always.get(i);
            am[i] = amounts.get(i);
        }
        return inputs.input(catId, slots.toArray(new int[0][]), al, am, result, key, display, fits2, fits3, false);
    }

    static ItemStack firstItem(List<EntryIngredient> entries) {
        for (EntryIngredient ing : entries) {
            for (EntryStack<?> st : ing) {
                if (!st.isEmpty() && st.getType() == VanillaEntryTypes.ITEM) {
                    ItemStack is = st.castValue();
                    if (!is.isEmpty()) {
                        return is;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
