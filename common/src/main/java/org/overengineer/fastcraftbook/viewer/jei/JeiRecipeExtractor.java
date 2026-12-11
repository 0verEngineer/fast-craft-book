package org.overengineer.fastcraftbook.viewer.jei;

import org.jetbrains.annotations.Nullable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import org.overengineer.fastcraftbook.index.BuildProgress;
import org.overengineer.fastcraftbook.index.OutputHashes;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.viewer.ExtractionLoop;
import org.overengineer.fastcraftbook.viewer.ExtractionStats;
import org.overengineer.fastcraftbook.viewer.ItemVariants;
import org.overengineer.fastcraftbook.viewer.RecipeInputs;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns JEI recipes into {@link RecipeInput}s (plan section 3.3).
 *
 * <ol>
 *   <li>Path 1: real vanilla-style {@link Recipe} objects (crafting, cooking, stonecutting) are
 *       read directly from {@code getIngredients()} - fast and with clean slot structure.</li>
 *   <li>Path 3: everything else is laid out through {@link SlotCapture}, a recording builder
 *       passed to {@code category.setRecipe()}.</li>
 *   <li>Path 4: if that throws, the recipe becomes one unresolvable pseudo ingredient and is
 *       treated as "always candidate".</li>
 * </ol>
 * Path 2 ({@code createRecipeLayoutDrawable}) is not used for the index: it runs the same
 * {@code setRecipe} plus widget creation, i.e. strictly more work.
 */
public final class JeiRecipeExtractor {
    /** Snapshot of one category taken on the client thread. */
    public record CategoryRecipes(IRecipeCategory<?> category, List<?> recipes) {
    }

    private final IRecipeManager recipeManager;
    private final IFocusGroup emptyFocus;
    private final RegistryAccess registryAccess;
    private final RecipeInputs inputs;
    private final boolean includeHidden;
    public final ExtractionLoop loop = new ExtractionLoop();
    public final ExtractionStats stats = loop.stats;
    public volatile ItemVariants variants = new ItemVariants();

    private final java.util.Set<String> clientThreadCategoryUids;

    /**
     * @param clientThreadCategories category uids whose layouts are always read on the client
     *                               thread (known problem cases, config mainThreadCategories)
     */
    public JeiRecipeExtractor(IRecipeManager recipeManager, IFocusGroup emptyFocus, RegistryAccess registryAccess,
                              boolean includeHidden, java.util.Set<String> clientThreadCategories) {
        this.recipeManager = recipeManager;
        this.emptyFocus = emptyFocus;
        this.registryAccess = registryAccess;
        this.inputs = new RecipeInputs(registryAccess);
        this.includeHidden = includeHidden;
        this.clientThreadCategoryUids = clientThreadCategories;
    }

    /** The slow-ingredient memo of this build (the content hash uses it too). */
    public org.overengineer.fastcraftbook.viewer.IngredientMemo memo() {
        return inputs.memo;
    }

    /** Client thread: enumerate categories and recipes (cheap, no per-recipe work). */
    public List<CategoryRecipes> collect() {
        long t0 = System.nanoTime();
        List<CategoryRecipes> out = new ArrayList<>();
        recipeManager.createRecipeCategoryLookup().includeHidden().get().forEach(cat -> {
            if (isInformational(cat.getRecipeType().getUid())) {
                return;
            }
            try {
                var lookup = recipeManager.createRecipeLookup(cat.getRecipeType());
                if (includeHidden) {
                    lookup = lookup.includeHidden();
                }
                out.add(new CategoryRecipes(cat, lookup.get().toList()));
            } catch (RuntimeException | LinkageError e) {
                stats.failCategory(String.valueOf(cat.getRecipeType().getUid()), e);
            }
        });
        stats.collectNanos = System.nanoTime() - t0;
        return out;
    }

    /**
     * Categories that only display information (tag contents, item info, fuel values) and never
     * describe something a player crafts.
     */
    static boolean isInformational(Identifier uid) {
        String path = uid.getPath();
        return path.startsWith("tag_recipes/")
                || uid.toString().equals("jei:information")
                || uid.toString().equals("minecraft:fuel")
                // JEI 27+: one fuel category per furnace type
                || uid.getNamespace().equals("minecraft") && path.endsWith("_fuel")
                || uid.toString().equals("minecraft:compostable");
    }

    /**
     * Background thread: build the index, or return null as soon as {@code cancelled} says the
     * result is no longer wanted (JEI restarted, /reload), so superseded builds do not pile up.
     */
    public @Nullable RecipeIndex build(List<CategoryRecipes> categories, java.util.function.BooleanSupplier cancelled,
                                       @Nullable RecipeSnapshot.ClientThread clientThread, @Nullable ExtractionLoop.Reuse reuse) {
        return loop.run(reader(categories), clientThreadCategoryUids, cancelled, clientThread, reuse);
    }

    /**
     * Index thread, after a build that took categories from the disk cache: reads the categories {@code which}
     * marks again, with a variant table of their own (the published one must not grow), and returns their output
     * hashes. See {@link ExtractionLoop#verify}.
     */
    @Nullable OutputHashes verify(List<CategoryRecipes> categories, boolean[] which, java.util.function.BooleanSupplier cancelled,
            @Nullable RecipeSnapshot.ClientThread clientThread, ExtractionStats failures, BuildProgress.@Nullable Phase phase) {
        ItemVariants published = variants;
        variants = new ItemVariants();
        try {
            return loop.verify(reader(categories), clientThreadCategoryUids, which, cancelled, clientThread, failures, phase);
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

    /** The recipe's key in the index ("category uid|recipe id"), or null if it has no name. Never throws. */
    @SuppressWarnings("unchecked")
    static <T> @Nullable String key(IRecipeCategory<T> category, Object recipe) {
        try {
            Identifier id = category.getRegistryName((T) recipe);
            return id == null ? null : category.getRecipeType().getUid() + "|" + id;
        } catch (RuntimeException | LinkageError e) {
            return null; // some categories throw for synthetic recipes
        }
    }

    @SuppressWarnings("unchecked")
    private <T> RecipeInput extract(IRecipeCategory<T> category, Object rawRecipe, int catId, boolean offThread) {
        T recipe = (T) rawRecipe;
        String key = key(category, recipe);

        boolean fits2 = true;
        boolean fits3 = true;
        Recipe<?> vanilla = rawRecipe instanceof RecipeHolder<?> holder ? holder.value() : null;
        if (vanilla instanceof CraftingRecipe crafting) {
            try {
                fits2 = RecipeInputs.fits(crafting, 2);
                fits3 = RecipeInputs.fits(crafting, 3);
            } catch (RuntimeException ignored) {
                // keep permissive defaults
            }
        }

        // Path 1. A recipe object whose ingredients throw (Aquaculture's fillet recipes in ATM11,
        // an unbound tag) is broken on any thread: it is skipped and counted by the loop.
        if (vanilla != null && RecipeInputs.isPlainVanilla(vanilla)) {
            RecipeInput in = inputs.fromVanilla(vanilla, catId, key, rawRecipe, fits2, fits3, variants, stats);
            if (in != null) {
                stats.path1++;
                return in;
            }
        }

        // Path 3
        try {
            if (!category.isHandled(recipe)) {
                return null;
            }
            SlotCapture capture = new SlotCapture();
            // Categories are written for the render thread. This runs on the index thread: a
            // category that fails here is continued on the client thread (NeedsClientThread);
            // known problem cases are listed in the config (mainThreadCategories). A category
            // that silently corrupts its own state off-thread cannot be detected.
            category.setRecipe(capture.builder(), recipe, emptyFocus);
            boolean optionalRepeats = BREWING.equals(category.getRecipeType().getUid());
            RecipeInput in = fromCapture(capture, catId, key, rawRecipe, fits2, fits3, optionalRepeats);
            if (in != null) {
                stats.path3++;
                return in;
            }
        } catch (RuntimeException | LinkageError e) {
            if (offThread) {
                throw ExtractionLoop.NeedsClientThread.INSTANCE;
            }
            // fall through to path 4
        }

        // Path 4: one unresolvable pseudo ingredient -> always candidate
        stats.path4++;
        ItemStack result = vanilla != null ? inputs.safeResult(vanilla) : ItemStack.EMPTY;
        return inputs.input(catId, new int[][]{null}, new boolean[]{true}, null, result, key, rawRecipe, fits2, fits3, true);
    }

    private static final Identifier BREWING = Identifier.withDefaultNamespace("brewing");

    private static boolean containsSlot(List<int[]> slots, int[] ids) {
        for (int[] s : slots) {
            if (java.util.Arrays.equals(s, ids)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param optionalRepeats identical input slots are alternatives, not additional requirements
     *                        (the brewing stand shows three bottle slots but brews with one)
     */
    private RecipeInput fromCapture(SlotCapture capture, int catId, String key, Object handle, boolean fits2, boolean fits3,
                                    boolean optionalRepeats) {
        List<int[]> slots = new ArrayList<>();
        List<Boolean> always = new ArrayList<>();
        List<Integer> amounts = new ArrayList<>();
        ItemStack result = ItemStack.EMPTY;
        boolean anyInputSlot = false;
        for (SlotCapture.Slot slot : capture.slots) {
            if (slot.role == RecipeIngredientRole.OUTPUT) {
                if (result.isEmpty() && !slot.stacks.isEmpty()) {
                    result = slot.stacks.getFirst();
                }
                continue;
            }
            if (slot.role != RecipeIngredientRole.INPUT) {
                continue; // catalysts and render-only slots are not consumed
            }
            anyInputSlot = true;
            if (slot.isEmpty()) {
                continue; // blank grid position
            }
            int[] ids = new int[slot.stacks.size()];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = variants.idForRecipe(slot.stacks.get(i));
            }
            if (optionalRepeats && containsSlot(slots, ids)) {
                continue;
            }
            slots.add(ids);
            always.add(slot.nonItem || ids.length == 0);
            amounts.add(slot.stacks.isEmpty() ? 1 : slot.stacks.getFirst().getCount());
        }
        if (!anyInputSlot && result.isEmpty()) {
            return null; // nothing usable (info pages etc.) -> path 4 decides
        }
        boolean[] al = new boolean[always.size()];
        int[] am = new int[amounts.size()];
        for (int i = 0; i < al.length; i++) {
            al[i] = always.get(i);
            am[i] = amounts.get(i);
        }
        return inputs.input(catId, slots.toArray(new int[0][]), al, am, result, key, handle, fits2, fits3, false);
    }

}
