package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Viewer-independent parts of turning a recipe into a {@link RecipeInput}: the direct path for
 * plain vanilla recipe objects (path 1, clean slot structure) and the final assembly with search
 * name, mod and result key.
 */
public final class RecipeInputs {
    private final ContextMap displayContext;

    private final RegistryAccess registryAccess;
    /** Slow {@code Ingredient.getItems()} results, shared with the content hash of the same build. */
    public final IngredientMemo memo = new IngredientMemo();

    public RecipeInputs(RegistryAccess registryAccess) {
        this.registryAccess = registryAccess;
        this.displayContext = displayContext(registryAccess);
    }

    /** What a recipe display needs to resolve its slots (no fuel values: they are only on a level). */
    public static ContextMap displayContext(HolderLookup.Provider registries) {
        ContextMap.Builder builder = ContextMap.builder(); // 26.3: the registries key takes a RegistryAccess
        if (registries instanceof RegistryAccess access) {
            builder.set(SlotDisplayContext.REGISTRIES, access);
        }
        return builder.buildAndValidate(SlotDisplayContext.CONTEXT);
    }

    /**
     * The ingredients of a recipe, one per filled grid position (blank positions of a shaped recipe
     * left out); empty for recipes vanilla cannot place (special recipes).
     */
    public static List<Ingredient> ingredients(Recipe<?> recipe) {
        PlacementInfo placement = recipe.placementInfo();
        return placement.isImpossibleToPlace() ? List.of() : placement.ingredients();
    }

    /** True if a crafting recipe fits an n x n grid (canCraftInDimensions is gone since 1.21.2). */
    public static boolean fits(CraftingRecipe recipe, int n) {
        if (recipe instanceof ShapedRecipe shaped) {
            return shaped.getWidth() <= n && shaped.getHeight() <= n;
        }
        if (recipe.isSpecial()) {
            return true; // decided by the recipe's own matching, keep it permissive
        }
        return ingredients(recipe).size() <= n * n;
    }

    /** Item ids an ingredient accepts. */
    public static int[] itemIds(Ingredient ingredient) {
        return ingredient.items().mapToInt(h -> BuiltInRegistries.ITEM.getId(h.value())).toArray();
    }

    /** The result of a recipe (its first display), or empty. Since 1.21.2 recipes have no result getter. */
    public static ItemStack result(Recipe<?> recipe, ContextMap context) {
        try {
            for (RecipeDisplay display : recipe.display()) {
                net.minecraft.world.item.crafting.display.SlotDisplay slot = display.result();
                if (slot instanceof net.minecraft.world.item.crafting.display.SlotDisplay.SmithingTrimDemoSlotDisplay trim) {
                    // the demo trims a random base item with a random material, seeded by the display
                    // object's identity: another result on every call. Its base is the same each time.
                    slot = trim.base();
                }
                ItemStack stack = slot.resolveForFirstStack(context);
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
        } catch (RuntimeException ignored) {
            // a broken display: no result
        }
        return ItemStack.EMPTY;
    }

    public static boolean isPlainVanilla(Recipe<?> recipe) {
        if (recipe.isSpecial()) {
            return false;
        }
        return recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe || recipe instanceof SingleItemRecipe;
    }

    /**
     * @param variants the build's variant table: a custom ingredient (NeoForge {@code neoforge:components}, Fabric's
     *                 components ingredient, BettaCraft's tanks) whose display's stacks carry components asks for exactly
     *                 those variants, like the layout paths do; the slot is then no longer "always satisfied"
     * @param stats    counts the recipes that got variants, may be null
     */
    public @Nullable RecipeInput fromVanilla(Recipe<?> recipe, int catId, String key, Object handle, boolean fits2, boolean fits3,
                                             ItemVariants variants, @Nullable ExtractionStats stats) {
        List<Ingredient> ingredients = memo.ingredients(recipe);
        List<int[]> slots = new ArrayList<>(ingredients.size());
        List<Boolean> always = new ArrayList<>(ingredients.size());
        boolean anyVariant = false;
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) {
                continue; // blank position in a shaped recipe
            }
            int[] ids = memo.itemIds(ingredient).clone();
            boolean custom = org.overengineer.fastcraftbook.platform.Platform.get().isCustomIngredient(ingredient);
            boolean withComponents = false;
            if (custom) {
                // an ingredient is a set of items here; what a custom one asks of the components is only in its display
                int[] variantIds = componentVariants(ingredient, variants);
                if (variantIds != null) {
                    ids = variantIds;
                    withComponents = true;
                }
            }
            slots.add(ids);
            anyVariant |= withComponents;
            always.add((custom && !withComponents) || ids.length == 0);
        }
        if (slots.isEmpty()) {
            return null; // let the viewer's layout decide
        }
        if (anyVariant && stats != null) {
            stats.path1Components++;
        }
        ItemStack result = safeResult(recipe);
        boolean[] al = new boolean[always.size()];
        for (int i = 0; i < al.length; i++) {
            al[i] = always.get(i);
        }
        return input(catId, slots.toArray(new int[0][]), al, null, result, key, handle, fits2, fits3, false);
    }

    /**
     * The ids a custom ingredient asks for when its display's stacks carry components (item variants through
     * {@link ItemVariants#idForRecipe}), or null when none does (or the display cannot be resolved): the ingredient
     * then stays "always satisfied" like any custom ingredient.
     */
    private int @Nullable [] componentVariants(Ingredient ingredient, ItemVariants variants) {
        try {
            List<ItemStack> stacks = ingredient.display().resolveForStacks(displayContext);
            boolean any = false;
            for (ItemStack stack : stacks) {
                any |= !stack.isEmpty() && !stack.getComponentsPatch().isEmpty();
            }
            if (!any) {
                return null;
            }
            int[] ids = new int[stacks.size()];
            int n = 0;
            for (ItemStack stack : stacks) {
                if (!stack.isEmpty()) {
                    ids[n++] = stack.getComponentsPatch().isEmpty() ? itemId(stack) : variants.idForRecipe(stack);
                }
            }
            return java.util.Arrays.copyOf(ids, n);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public RecipeInput input(int catId, int[][] slots, boolean[] always, int[] amounts, ItemStack result, String key,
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
            resultKey = resultKey(result);
        }
        return new RecipeInput(catId, slots, always, amounts, resultItem, result.getCount(), resultKey, name, mod, key,
                handle, fits2, fits3, approx);
    }

    private final java.util.Map<net.minecraft.core.component.DataComponentPatch, Integer> patchKeys = new java.util.HashMap<>();
    private net.minecraft.resources.@Nullable RegistryOps<net.minecraft.nbt.Tag> nbtOps;

    /**
     * Same-result key (recipes with the same result item and key form one entry): 0 for a plain
     * item, else a hash of the components that is the same in every session. The disk cache
     * keeps keys across starts, and {@code ItemStack.hashItemAndComponents} hashes object
     * identities (the item, component types, registry holders).
     */
    private int resultKey(ItemStack result) {
        net.minecraft.core.component.DataComponentPatch patch = result.getComponentsPatch();
        if (patch.isEmpty()) {
            return 0;
        }
        return patchKeys.computeIfAbsent(patch, this::stableHash);
    }

    private int stableHash(net.minecraft.core.component.DataComponentPatch patch) {
        int h;
        try {
            if (nbtOps == null) {
                nbtOps = registryAccess.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            }
            net.minecraft.nbt.Tag tag = net.minecraft.core.component.DataComponentPatch.CODEC.encodeStart(nbtOps, patch)
                    .result().orElse(null);
            h = tag != null ? tag.hashCode() : patch.toString().hashCode();
        } catch (RuntimeException e) {
            h = patch.toString().hashCode();
        }
        return h == 0 ? 1 : h;
    }

    public ItemStack safeResult(Recipe<?> recipe) {
        return result(recipe, displayContext);
    }

    public static int itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getId(stack.getItem());
    }
}
