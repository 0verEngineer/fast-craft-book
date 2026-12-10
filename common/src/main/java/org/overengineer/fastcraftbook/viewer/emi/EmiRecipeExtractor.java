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
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.index.OutputHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.viewer.ExtractionLoop;
import org.overengineer.fastcraftbook.viewer.ExtractionStats;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.IngredientMemo;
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

    private final RecipeInputs inputs;
    final ExtractionLoop loop = new ExtractionLoop();
    final ExtractionStats stats = loop.stats;
    volatile ItemVariants variants = new ItemVariants();

    EmiRecipeExtractor(RegistryAccess registryAccess) {
        this.inputs = new RecipeInputs(registryAccess);
    }

    /** The slow-ingredient memo of this build (the content hash uses it too). */
    IngredientMemo memo() {
        return inputs.memo;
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

    @Nullable RecipeIndex build(List<CategoryRecipes> categories, BooleanSupplier cancelled,
                                @Nullable RecipeSnapshot.ClientThread clientThread, @Nullable ExtractionLoop.Reuse reuse) {
        return loop.run(reader(categories), java.util.Set.of(), cancelled, clientThread, reuse);
    }

    /**
     * Index thread, after a build that took categories from the disk cache: reads the categories {@code which}
     * marks again, with a variant table of their own (the published one must not grow), and returns their output
     * hashes. See {@link ExtractionLoop#verify}.
     */
    @Nullable OutputHashes verify(List<CategoryRecipes> categories, boolean[] which, BooleanSupplier cancelled,
            @Nullable RecipeSnapshot.ClientThread clientThread, ExtractionStats failures, BuildProgress.@Nullable Phase phase) {
        ItemVariants published = variants;
        variants = new ItemVariants();
        try {
            return loop.verify(reader(categories), java.util.Set.of(), which, cancelled, clientThread, failures, phase);
        } finally {
            variants = published;
        }
    }

    private ExtractionLoop.Reader reader(List<CategoryRecipes> categories) {
        return new ExtractionLoop.Reader() {
            @Override
            public int categoryCount() {
                return categories.size();
            }

            @Override
            public String uid(int category) {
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
            public @Nullable RecipeInput read(int category, int position, int catId, boolean offThread) {
                CategoryRecipes cr = categories.get(category);
                return extract(cr.category(), cr.recipes().get(position), catId, offThread);
            }

            @Override
            public @Nullable String describe(int category, int position) {
                CategoryRecipes cr = categories.get(category);
                return key(cr.category(), cr.recipes().get(position));
            }
        };
    }

    /** The recipe's key in the index ("category id|recipe id"), or null if it has no id. Never throws. */
    static @Nullable String key(EmiRecipeCategory category, EmiRecipe recipe) {
        try {
            ResourceLocation id = recipe.getId();
            return id == null ? null : category.getId() + "|" + id;
        } catch (RuntimeException | LinkageError e) {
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

        // Path 1 (a recipe object whose ingredients throw is skipped and counted by the loop)
        if (vanilla != null && RecipeInputs.isPlainVanilla(vanilla)) {
            RecipeInput in = inputs.fromVanilla(vanilla, catId, key, recipe, fits2, fits3, variants, stats);
            if (in != null) {
                stats.path1++;
                return in;
            }
        }

        // Path 3
        try {
            RecipeInput in = fromEmi(recipe, catId, key, fits2, fits3, BREWING.equals(category.getId()));
            if (in != null) {
                stats.path3++;
            }
            return in;
        } catch (RuntimeException | LinkageError e) {
            if (offThread) {
                throw ExtractionLoop.NeedsClientThread.INSTANCE;
            }
        }

        // Path 4
        stats.path4++;
        ItemStack result = vanilla != null ? inputs.safeResult(vanilla) : ItemStack.EMPTY;
        return inputs.input(catId, new int[][]{null}, new boolean[]{true}, null, result, key, recipe, fits2, fits3, true);
    }

    private static final ResourceLocation BREWING = ResourceLocation.withDefaultNamespace("brewing");

    /**
     * @param brewing EMI's brewing recipes ask for three bottles (the stand shows three), but the
     *                stand brews with one: every input counts once, like JEI's brewing slots
     */
    private @Nullable RecipeInput fromEmi(EmiRecipe recipe, int catId, String key, boolean fits2, boolean fits3,
                                          boolean brewing) {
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
            amounts.add(brewing ? 1 : (int) Math.max(1, Math.min(Integer.MAX_VALUE, ing.getAmount())));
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
