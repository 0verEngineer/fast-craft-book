package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;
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
    private final RegistryAccess registryAccess;
    /** Slow {@code Ingredient.getItems()} results, shared with the content hash of the same build. */
    public final IngredientMemo memo = new IngredientMemo();

    public RecipeInputs(RegistryAccess registryAccess) {
        this.registryAccess = registryAccess;
    }

    public static boolean isPlainVanilla(Recipe<?> recipe) {
        if (recipe.isSpecial()) {
            return false;
        }
        return recipe instanceof CraftingRecipe || recipe instanceof AbstractCookingRecipe || recipe instanceof SingleItemRecipe;
    }

    /**
     * @param variants the build's variant table: a custom ingredient (NeoForge {@code neoforge:components}, Fabric's
     *                 components ingredient, BettaCraft's tanks) whose stacks carry components asks for exactly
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
            ItemStack[] items = memo.items(ingredient);
            boolean custom = org.overengineer.fastcraftbook.platform.Platform.get().isCustomIngredient(ingredient);
            int[] ids = new int[items.length];
            boolean withComponents = false;
            for (int i = 0; i < items.length; i++) {
                if (custom && !items[i].getComponentsPatch().isEmpty()) {
                    ids[i] = variants.idForRecipe(items[i]);
                    withComponents = true;
                } else {
                    ids[i] = itemId(items[i]);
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
        try {
            ItemStack stack = recipe.getResultItem(registryAccess);
            return stack == null ? ItemStack.EMPTY : stack;
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    public static int itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getId(stack.getItem());
    }
}
