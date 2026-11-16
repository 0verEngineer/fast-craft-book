package org.overengineer.fastcraftbook.viewer.emi;

import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
import java.util.function.BooleanSupplier;

/**
 * Turns EMI recipes into {@link RecipeInput}s, like {@code JeiRecipeExtractor} does for JEI.
 *
 * <ol>
 *   <li>Path 1: recipes backed by a plain vanilla {@link Recipe} are read from it (clean slot
 *       structure, same as with JEI).</li>
 *   <li>Path 3: everything else from {@link EmiRecipe#getInputs()}: one slot per non-empty
 *       {@link EmiIngredient} with its amount; non-item stacks (fluids) make the slot unreliable.</li>
 *   <li>Path 4: a recipe whose inputs throw becomes one unresolvable pseudo ingredient.</li>
 * </ol>
 * Runs on the index thread. A category that throws there is continued on the client thread in
 * slices, as with JEI.
 */
final class EmiRecipeExtractor {
    /** Snapshot of one category taken on the client thread. */
    record CategoryRecipes(EmiRecipeCategory category, List<EmiRecipe> recipes) {
    }

    static final class Stats {
        int path1, path3, path4, skipped;
        long collectNanos, extractNanos, buildNanos;
        final List<String> clientThreadCategories = new ArrayList<>();
        long clientThreadNanos;
    }

    private static final long SLICE_NANOS = 3_000_000L;

    private final RecipeInputs inputs;
    final Stats stats = new Stats();
    final ItemVariants variants = new ItemVariants();
    int[] sourcePositions = new int[0];

    EmiRecipeExtractor(RegistryAccess registryAccess) {
        this.inputs = new RecipeInputs(registryAccess);
    }

    /**
     * Categories that only display information or that nothing is crafted in at a station (tag
     * lists, info pages, fuel and compost values, world interactions), also those JEI plugins
     * bring in through EMI's JEI compatibility (JEMI).
     */
    static boolean isInformational(ResourceLocation id) {
        String s = id.toString();
        return id.getNamespace().equals("emi") || id.getPath().startsWith("tag_recipes/") || s.equals("jei:information")
                || s.equals("minecraft:info") || s.equals("minecraft:fuel") || s.equals("minecraft:composting")
                || s.equals("minecraft:world_interaction") || s.equals("minecraft:tag");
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
            total += cr.recipes().size();
        }
        int[] positions = new int[total];
        List<int[]> deferred = new ArrayList<>();
        for (int ci = 0; ci < categories.size(); ci++) {
            CategoryRecipes cr = categories.get(ci);
            int catId = builder.category(cr.category().getId().toString(), cr.category());
            List<EmiRecipe> recipes = cr.recipes();
            for (int pos = 0; pos < recipes.size(); pos++) {
                if ((pos & 1023) == 0 && cancelled.getAsBoolean()) {
                    return null;
                }
                RecipeInput in;
                try {
                    in = extract(cr.category(), recipes.get(pos), catId, clientThread != null);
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
                    if (at[1] >= cr.recipes().size()) {
                        stats.clientThreadCategories.add(cr.category().getId().toString());
                        at[0]++;
                        at[1] = at[0] < deferred.size() ? deferred.get(at[0])[2] : 0;
                        continue;
                    }
                    RecipeInput in = extract(cr.category(), cr.recipes().get(at[1]), d[1], false);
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

    static @Nullable String key(EmiRecipeCategory category, EmiRecipe recipe) {
        try {
            ResourceLocation id = recipe.getId();
            return id == null ? null : category.getId() + "|" + id;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private @Nullable RecipeInput extract(EmiRecipeCategory category, EmiRecipe recipe, int catId, boolean offThread) {
        String key = key(category, recipe);
        RecipeHolder<?> backing = null;
        try {
            backing = recipe.getBackingRecipe();
        } catch (RuntimeException ignored) {
            // treated as a recipe without a vanilla object
        }
        Recipe<?> vanilla = backing == null ? null : backing.value();
        boolean fits2 = true;
        boolean fits3 = true;
        try {
            if (vanilla instanceof CraftingRecipe crafting) {
                fits2 = crafting.canCraftInDimensions(2, 2);
                fits3 = crafting.canCraftInDimensions(3, 3);
            } else if (recipe instanceof EmiCraftingRecipe crafting) {
                fits2 = crafting.canFit(2, 2);
                fits3 = crafting.canFit(3, 3);
            }
        } catch (RuntimeException ignored) {
            // keep permissive defaults
        }

        // Path 1
        if (vanilla != null && RecipeInputs.isPlainVanilla(vanilla)) {
            RecipeInput in = inputs.fromVanilla(vanilla, catId, key, recipe, fits2, fits3);
            if (in != null) {
                stats.path1++;
                return in;
            }
        }

        // Path 3
        try {
            RecipeInput in = fromEmi(recipe, catId, key, fits2, fits3);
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
        return inputs.input(catId, new int[][]{null}, new boolean[]{true}, null, result, key, recipe, fits2, fits3, true);
    }

    private @Nullable RecipeInput fromEmi(EmiRecipe recipe, int catId, String key, boolean fits2, boolean fits3) {
        List<int[]> slots = new ArrayList<>();
        List<Boolean> always = new ArrayList<>();
        List<Integer> amounts = new ArrayList<>();
        List<EmiIngredient> ins = recipe.getInputs();
        for (EmiIngredient ing : ins) {
            if (ing == null || ing.isEmpty()) {
                continue; // blank grid position
            }
            List<EmiStack> stacks = ing.getEmiStacks();
            int[] ids = new int[stacks.size()];
            int n = 0;
            boolean nonItem = false;
            for (EmiStack st : stacks) {
                ItemStack is = st.getItemStack();
                if (is.isEmpty()) {
                    nonItem = true; // a fluid or another non-item ingredient
                    continue;
                }
                ids[n++] = variants.idForRecipe(is);
            }
            ids = java.util.Arrays.copyOf(ids, n);
            slots.add(ids);
            always.add(nonItem || n == 0);
            amounts.add((int) Math.max(1, Math.min(Integer.MAX_VALUE, ing.getAmount())));
        }
        ItemStack result = ItemStack.EMPTY;
        for (EmiStack out : recipe.getOutputs()) {
            ItemStack is = out.getItemStack();
            if (!is.isEmpty()) {
                result = is.copyWithCount((int) Math.max(1, Math.min(is.getMaxStackSize(), out.getAmount())));
                break;
            }
        }
        if (ins.isEmpty() && result.isEmpty()) {
            return null; // nothing usable
        }
        boolean[] al = new boolean[always.size()];
        int[] am = new int[amounts.size()];
        for (int i = 0; i < al.length; i++) {
            al[i] = always.get(i);
            am[i] = amounts.get(i);
        }
        return inputs.input(catId, slots.toArray(new int[0][]), al, am, result, key, recipe, fits2, fits3, false);
    }
}
