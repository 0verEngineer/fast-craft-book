package org.overengineer.fastcraftbook.jei;

import org.jetbrains.annotations.Nullable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;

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

    public static final class Stats {
        public int path1, path3, path4, skipped;
        public long collectNanos, extractNanos, buildNanos;
        /** Categories whose layouts were read on the client thread, and the time spent there. */
        public final List<String> clientThreadCategories = new ArrayList<>();
        public long clientThreadNanos;
    }

    private final IRecipeManager recipeManager;
    private final IFocusGroup emptyFocus;
    private final RegistryAccess registryAccess;
    private final boolean includeHidden;
    public final Stats stats = new Stats();
    public final ItemVariants variants = new ItemVariants();
    /** recipe id -> position in its category's recipe list of the snapshot (for the disk cache). */
    public int[] sourcePositions = new int[0];

    private final java.util.Set<String> clientThreadCategoryUids;

    /**
     * Runs work on the client thread in slices: {@code step} is called once per client tick until
     * it returns true. Blocks the calling (index) thread until then; false if cancelled meanwhile.
     */
    public interface ClientThread {
        boolean runSliced(java.util.function.BooleanSupplier step, java.util.function.BooleanSupplier cancelled);
    }

    /** Thrown by path 3 on the index thread: the category goes to the client thread. */
    private static final class NeedsClientThread extends RuntimeException {
        NeedsClientThread() {
            super(null, null, false, false);
        }
    }

    private static final long SLICE_NANOS = 3_000_000L;

    public JeiRecipeExtractor(IRecipeManager recipeManager, IFocusGroup emptyFocus, RegistryAccess registryAccess,
                              boolean includeHidden) {
        this(recipeManager, emptyFocus, registryAccess, includeHidden, java.util.Set.of());
    }

    /**
     * @param clientThreadCategories category uids whose layouts are always read on the client
     *                               thread (known problem cases, config mainThreadCategories)
     */
    public JeiRecipeExtractor(IRecipeManager recipeManager, IFocusGroup emptyFocus, RegistryAccess registryAccess,
                              boolean includeHidden, java.util.Set<String> clientThreadCategories) {
        this.recipeManager = recipeManager;
        this.emptyFocus = emptyFocus;
        this.registryAccess = registryAccess;
        this.includeHidden = includeHidden;
        this.clientThreadCategoryUids = clientThreadCategories;
    }

    /** Client thread: enumerate categories and recipes (cheap, no per-recipe work). */
    public List<CategoryRecipes> collect() {
        long t0 = System.nanoTime();
        List<CategoryRecipes> out = new ArrayList<>();
        recipeManager.createRecipeCategoryLookup().includeHidden().get().forEach(cat -> {
            if (isInformational(cat.getRecipeType().getUid())) {
                return;
            }
            var lookup = recipeManager.createRecipeLookup(cat.getRecipeType());
            if (includeHidden) {
                lookup = lookup.includeHidden();
            }
            out.add(new CategoryRecipes(cat, lookup.get().toList()));
        });
        stats.collectNanos = System.nanoTime() - t0;
        return out;
    }

    /**
     * Categories that only display information (tag contents, item info, fuel values) and never
     * describe something a player crafts.
     */
    static boolean isInformational(ResourceLocation uid) {
        String path = uid.getPath();
        return path.startsWith("tag_recipes/")
                || uid.toString().equals("jei:information")
                || uid.toString().equals("minecraft:fuel")
                || uid.toString().equals("minecraft:compostable");
    }

    /** Background thread: build the index. */
    public RecipeIndex build(List<CategoryRecipes> categories) {
        return build(categories, () -> false, null);
    }

    /**
     * Background thread: build the index, or return null as soon as {@code cancelled} says the
     * result is no longer wanted (JEI restarted, /reload), so superseded builds do not pile up.
     */
    public @Nullable RecipeIndex build(List<CategoryRecipes> categories, java.util.function.BooleanSupplier cancelled,
                                       @Nullable ClientThread clientThread) {
        long t0 = System.nanoTime();
        RecipeIndexBuilder builder = new RecipeIndexBuilder();
        int total = 0;
        for (CategoryRecipes cr : categories) {
            total += cr.recipes().size();
        }
        int[] positions = new int[total];
        // categories (with the position to continue from) whose layouts must be read on the client thread
        List<int[]> deferred = new ArrayList<>();
        for (int ci = 0; ci < categories.size(); ci++) {
            CategoryRecipes cr = categories.get(ci);
            String uid = cr.category().getRecipeType().getUid().toString();
            int catId = builder.category(uid, cr.category());
            if (clientThread != null && clientThreadCategoryUids.contains(uid)) {
                deferred.add(new int[]{ci, catId, 0});
                continue;
            }
            List<?> recipes = cr.recipes();
            for (int pos = 0; pos < recipes.size(); pos++) {
                if ((pos & 1023) == 0 && cancelled.getAsBoolean()) {
                    return null;
                }
                RecipeInput in;
                try {
                    in = extract(cr.category(), recipes.get(pos), catId, clientThread != null);
                } catch (NeedsClientThread e) {
                    // the category failed off the render thread: the rest of it goes to the client thread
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
                        stats.clientThreadCategories.add(cr.category().getRecipeType().getUid().toString());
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

    @SuppressWarnings("unchecked")
    private <T> RecipeInput extract(IRecipeCategory<T> category, Object rawRecipe, int catId, boolean offThread) {
        T recipe = (T) rawRecipe;
        String key = null;
        try {
            ResourceLocation id = category.getRegistryName(recipe);
            if (id != null) {
                key = category.getRecipeType().getUid() + "|" + id;
            }
        } catch (RuntimeException ignored) {
            // some categories throw for synthetic recipes
        }

        boolean fits2 = true;
        boolean fits3 = true;
        Recipe<?> vanilla = rawRecipe instanceof RecipeHolder<?> holder ? holder.value() : null;
        if (vanilla instanceof CraftingRecipe crafting) {
            try {
                fits2 = crafting.canCraftInDimensions(2, 2);
                fits3 = crafting.canCraftInDimensions(3, 3);
            } catch (RuntimeException ignored) {
                // keep permissive defaults
            }
        }

        // Path 1
        if (vanilla != null && isPlainVanilla(vanilla)) {
            RecipeInput in = fromVanilla(vanilla, catId, key, rawRecipe, fits2, fits3);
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
                throw new NeedsClientThread();
            }
            // fall through to path 4
        }

        // Path 4: one unresolvable pseudo ingredient -> always candidate
        stats.path4++;
        ItemStack result = vanilla != null ? safeResult(vanilla) : ItemStack.EMPTY;
        return input(catId, new int[][]{null}, new boolean[]{true}, null, result, key, rawRecipe, fits2, fits3, true);
    }

    private static final ResourceLocation BREWING = ResourceLocation.withDefaultNamespace("brewing");

    private static boolean containsSlot(List<int[]> slots, int[] ids) {
        for (int[] s : slots) {
            if (java.util.Arrays.equals(s, ids)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPlainVanilla(Recipe<?> recipe) {
        if (recipe.isSpecial()) {
            return false;
        }
        return recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe || recipe instanceof SingleItemRecipe;
    }

    private RecipeInput fromVanilla(Recipe<?> recipe, int catId, String key, Object handle, boolean fits2, boolean fits3) {
        List<Ingredient> ingredients = recipe.getIngredients();
        List<int[]> slots = new ArrayList<>(ingredients.size());
        List<Boolean> always = new ArrayList<>(ingredients.size());
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                continue; // blank position in a shaped recipe
            }
            ItemStack[] items = ingredient.getItems();
            int[] ids = new int[items.length];
            for (int i = 0; i < items.length; i++) {
                ids[i] = itemId(items[i]);
            }
            slots.add(ids);
            always.add(ingredient.isCustom() || ids.length == 0);
        }
        if (slots.isEmpty()) {
            return null; // let JEI's layout decide
        }
        ItemStack result = safeResult(recipe);
        boolean[] al = new boolean[always.size()];
        for (int i = 0; i < al.length; i++) {
            al[i] = always.get(i);
        }
        return input(catId, slots.toArray(new int[0][]), al, null, result, key, handle, fits2, fits3, false);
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
        return input(catId, slots.toArray(new int[0][]), al, am, result, key, handle, fits2, fits3, false);
    }

    private RecipeInput input(int catId, int[][] slots, boolean[] always, int[] amounts, ItemStack result, String key,
                              Object handle, boolean fits2, boolean fits3, boolean approx) {
        int resultItem = result.isEmpty() ? RecipeIndex.NO_ITEM : itemId(result);
        String name = "";
        String mod = "";
        int resultKey = 0;
        if (!result.isEmpty()) {
            try {
                name = result.getHoverName().getString().toLowerCase(Locale.ROOT);
            } catch (RuntimeException ignored) {
                name = "";
            }
            mod = BuiltInRegistries.ITEM.getKey(result.getItem()).getNamespace();
            resultKey = ItemStack.hashItemAndComponents(result);
        }
        return new RecipeInput(catId, slots, always, amounts, resultItem, result.getCount(), resultKey, name, mod, key,
                handle, fits2, fits3, approx);
    }

    private ItemStack safeResult(Recipe<?> recipe) {
        try {
            ItemStack stack = recipe.getResultItem(registryAccess);
            return stack == null ? ItemStack.EMPTY : stack;
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    static int itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getId(stack.getItem());
    }
}
