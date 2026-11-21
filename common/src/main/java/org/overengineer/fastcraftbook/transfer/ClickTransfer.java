package org.overengineer.fastcraftbook.transfer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.function.Predicate;

/**
 * Transfers by simulated clicks for stations whose recipe viewer has no handler: the brewing
 * stand (JEI's handler insists on all three bottles, EMI and REI have none) and the smithing
 * table (EMI has none). The clicks are the packets a player's clicks would send, so this works
 * client-only. The recipe's slots come from the index, in the viewer's order: for smithing
 * template, base, addition.
 */
public final class ClickTransfer {
    private static final int BOTTLES = 3;
    private static final int INGREDIENT = 3;
    private static final int BREWING_INVENTORY = 5;
    private static final int SMITHING_INPUTS = 3;
    private static final int SMITHING_INVENTORY = 4;

    private ClickTransfer() {
    }

    /** True if this menu and category can be served by clicks. */
    public static boolean supports(AbstractContainerMenu menu, String categoryUid) {
        return menu instanceof BrewingStandMenu && categoryUid.equals("minecraft:brewing")
                || menu instanceof SmithingMenu && categoryUid.equals("minecraft:smithing")
                || prefers(menu, categoryUid);
    }

    /**
     * Stations where these clicks are used even when the viewer has a handler: the vanilla furnaces.
     * JEI 29 (26.1) refuses its own furnace transfer on the server ("invalid slots, they are fake
     * slots (recipe outputs): 0"), so the book moves the input itself.
     */
    public static boolean prefers(AbstractContainerMenu menu, String categoryUid) {
        return menu instanceof AbstractFurnaceMenu && COOKING.contains(categoryUid);
    }

    private static final java.util.Set<String> COOKING = java.util.Set.of("minecraft:smelting", "minecraft:blasting",
            "minecraft:smoking");
    private static final int FURNACE_INPUT = AbstractFurnaceMenu.INGREDIENT_SLOT;
    private static final int FURNACE_INVENTORY = AbstractFurnaceMenu.SLOT_COUNT;

    /** Index-based transfer for {@link #supports supported} stations. */
    static TransferService.Result transfer(AbstractContainerMenu menu, RecipeIndex idx, int recipe, boolean max, boolean doTransfer) {
        if (menu instanceof AbstractFurnaceMenu) {
            return cook(menu, idx, recipe, max, doTransfer) ? TransferService.Result.TRANSFERRED : TransferService.Result.REFUSED;
        }
        if (menu instanceof BrewingStandMenu brewing) {
            Predicate<ItemStack> bottle = null;
            Predicate<ItemStack> ingredient = null;
            for (int sl = idx.recipeSlotOffsets[recipe]; sl < idx.recipeSlotOffsets[recipe + 1]; sl++) {
                int ing = idx.recipeSlotIng[sl];
                Predicate<ItemStack> p = s -> matches(idx, ing, s);
                if (isBottleSlot(idx, ing)) {
                    bottle = bottle == null ? p : bottle;
                } else {
                    ingredient = ingredient == null ? p : ingredient;
                }
            }
            if (bottle == null || ingredient == null) {
                return TransferService.Result.REFUSED;
            }
            if (!doTransfer) {
                return find(menu, ingredient, BREWING_INVENTORY, -1) >= 0 || matchesSafe(brewing.getSlot(INGREDIENT), ingredient)
                        ? TransferService.Result.TRANSFERRED : TransferService.Result.REFUSED;
            }
            return brew(brewing, ingredient, bottle) ? TransferService.Result.TRANSFERRED : TransferService.Result.REFUSED;
        }
        if (menu instanceof SmithingMenu smithing) {
            int from = idx.recipeSlotOffsets[recipe];
            if (idx.recipeSlotOffsets[recipe + 1] - from != SMITHING_INPUTS) {
                return TransferService.Result.REFUSED;
            }
            return smith(smithing, idx, from, doTransfer) ? TransferService.Result.TRANSFERRED : TransferService.Result.REFUSED;
        }
        return TransferService.Result.NO_HANDLER;
    }

    /**
     * Brewing works with one bottle; the ingredient and as many matching bottles as available
     * are moved.
     */
    public static boolean brew(BrewingStandMenu menu, Predicate<ItemStack> ingredient, Predicate<ItemStack> bottle) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || !menu.getCarried().isEmpty()) {
            return false;
        }
        ItemStack inSlot = menu.getSlot(INGREDIENT).getItem();
        if (!inSlot.isEmpty() && !ingredient.test(inSlot)) {
            return false; // another ingredient is in the stand: do not move bottles for this recipe
        }
        int ingredientSource = find(menu, ingredient, BREWING_INVENTORY, -1);
        if (ingredientSource < 0 && inSlot.isEmpty()) {
            return false;
        }
        int bottleSource = find(menu, bottle, BREWING_INVENTORY, -1);
        boolean anyBottle = bottleSource >= 0;
        for (int b = 0; b < BOTTLES; b++) {
            anyBottle |= matchesSafe(menu.getSlot(b), bottle);
        }
        if (!anyBottle) {
            return false;
        }
        int id = menu.containerId;
        if (ingredientSource >= 0 && !menu.getSlot(INGREDIENT).hasItem()) {
            placeOne(menu, ingredientSource, INGREDIENT);
        }
        int used = -1;
        for (int b = 0; b < BOTTLES; b++) {
            if (menu.getSlot(b).hasItem()) {
                continue;
            }
            int source = find(menu, bottle, BREWING_INVENTORY, used);
            if (source < 0) {
                break;
            }
            // potions do not stack: one click picks the bottle up, one puts it down
            mc.gameMode.handleContainerInput(id, source, 0, ContainerInput.PICKUP, mc.player);
            mc.gameMode.handleContainerInput(id, b, 0, ContainerInput.PICKUP, mc.player);
            used = source;
        }
        return true;
    }

    private static boolean smith(SmithingMenu menu, RecipeIndex idx, int firstSlot, boolean doTransfer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || !menu.getCarried().isEmpty()) {
            return false;
        }
        int[] sources = new int[SMITHING_INPUTS];
        for (int k = 0; k < SMITHING_INPUTS; k++) {
            int ing = idx.recipeSlotIng[firstSlot + k];
            Predicate<ItemStack> p = s -> matches(idx, ing, s);
            Slot target = menu.getSlot(k);
            if (target.hasItem()) {
                if (!p.test(target.getItem())) {
                    return false; // something else is in the table
                }
                sources[k] = -1;
                continue;
            }
            sources[k] = find(menu, p, SMITHING_INVENTORY, -1);
            if (sources[k] < 0) {
                return false;
            }
        }
        if (doTransfer) {
            for (int k = 0; k < SMITHING_INPUTS; k++) {
                if (sources[k] >= 0) {
                    placeOne(menu, sources[k], k);
                }
            }
        }
        return true;
    }

    /** Moves one item of the input (the whole stack with {@code max}) into the furnace's input slot. */
    private static boolean cook(AbstractContainerMenu menu, RecipeIndex idx, int recipe, boolean max, boolean doTransfer) {
        Minecraft mc = Minecraft.getInstance();
        int from = idx.recipeSlotOffsets[recipe];
        if (mc.player == null || mc.gameMode == null || !menu.getCarried().isEmpty()
                || idx.recipeSlotOffsets[recipe + 1] == from) {
            return false;
        }
        int ing = idx.recipeSlotIng[from];
        Predicate<ItemStack> p = s -> matches(idx, ing, s);
        Slot input = menu.getSlot(FURNACE_INPUT);
        int source = find(menu, p, FURNACE_INVENTORY, -1);
        if (source < 0) {
            return false;
        }
        if (doTransfer) {
            if (input.hasItem() && !p.test(input.getItem())) {
                // something else is in the input slot: back into the inventory first, as JEI does
                mc.gameMode.handleContainerInput(menu.containerId, FURNACE_INPUT, 0, ContainerInput.QUICK_MOVE, mc.player);
                if (input.hasItem()) {
                    return false; // no room for it
                }
            }
            if (max) {
                int id = menu.containerId;
                mc.gameMode.handleContainerInput(id, source, 0, ContainerInput.PICKUP, mc.player);
                mc.gameMode.handleContainerInput(id, FURNACE_INPUT, 0, ContainerInput.PICKUP, mc.player);
                if (!menu.getCarried().isEmpty()) {
                    mc.gameMode.handleContainerInput(id, source, 0, ContainerInput.PICKUP, mc.player);
                }
            } else {
                placeOne(menu, source, FURNACE_INPUT);
            }
        }
        return true;
    }

    /** Picks up the stack, drops exactly one into the target slot, puts the rest back. */
    private static void placeOne(AbstractContainerMenu menu, int source, int target) {
        Minecraft mc = Minecraft.getInstance();
        int id = menu.containerId;
        mc.gameMode.handleContainerInput(id, source, 0, ContainerInput.PICKUP, mc.player);
        mc.gameMode.handleContainerInput(id, target, 1, ContainerInput.PICKUP, mc.player);
        mc.gameMode.handleContainerInput(id, source, 0, ContainerInput.PICKUP, mc.player);
    }

    /** First inventory slot (from {@code first}, after {@code after}) holding a matching stack, or -1. */
    private static int find(AbstractContainerMenu menu, Predicate<ItemStack> wanted, int first, int after) {
        for (int i = Math.max(first, after + 1); i < menu.slots.size(); i++) {
            Slot slot = menu.getSlot(i);
            if (slot.hasItem() && wanted.test(slot.getItem())) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matchesSafe(Slot slot, Predicate<ItemStack> p) {
        return slot.hasItem() && p.test(slot.getItem());
    }

    /** A stack satisfies an index ingredient by its item id or, for component variants, its variant id. */
    private static boolean matches(RecipeIndex idx, int ingredient, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        int variant = BookRuntime.variants().variantOf(stack);
        if (variant >= 0 && idx.ingredientContainsItem(ingredient, variant)) {
            return true;
        }
        int item = BuiltInRegistries.ITEM.getId(stack.getItem());
        // a recipe slot that asks for a variant (a water bottle) must not accept the plain item
        return idx.ingredientContainsItem(ingredient, item) && (variant < 0 || !hasVariants(idx, ingredient));
    }

    private static boolean hasVariants(RecipeIndex idx, int ingredient) {
        int base = BookRuntime.variants().firstId();
        for (int k = idx.ingItemOffsets[ingredient]; k < idx.ingItemOffsets[ingredient + 1]; k++) {
            if (idx.ingItemValues[k] >= base) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBottleSlot(RecipeIndex idx, int ingredient) {
        int potion = BuiltInRegistries.ITEM.getId(Items.POTION);
        int splash = BuiltInRegistries.ITEM.getId(Items.SPLASH_POTION);
        int lingering = BuiltInRegistries.ITEM.getId(Items.LINGERING_POTION);
        int[] base = BookRuntime.variants().baseItems();
        for (int k = idx.ingItemOffsets[ingredient]; k < idx.ingItemOffsets[ingredient + 1]; k++) {
            int item = idx.ingItemValues[k];
            int plain = item >= BookRuntime.variants().firstId() && item - BookRuntime.variants().firstId() < base.length
                    ? base[item - BookRuntime.variants().firstId()] : item;
            if (plain == potion || plain == splash || plain == lingering) {
                return true;
            }
        }
        return false;
    }
}
