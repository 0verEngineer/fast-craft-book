package org.overengineer.fastcraftbook.viewer.jei;

import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Brewing stand special path (plan 6.1). JEI's brewing transfer handler insists on all three
 * bottle slots, while brewing works with one. If JEI refuses, the ingredient and as many
 * matching bottles as available are moved by simulated clicks - the same packets a player's
 * clicks would send, so it works client-only.
 */
final class BrewingTransfer {
    private static final int BOTTLES = 3;
    private static final int INGREDIENT = 3;
    private static final int FIRST_INVENTORY = 5;

    private BrewingTransfer() {
    }

    static boolean transfer(BrewingStandMenu menu, IJeiBrewingRecipe recipe) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || !menu.getCarried().isEmpty()) {
            return false;
        }
        ItemStack inSlot = menu.getSlot(INGREDIENT).getItem();
        if (!inSlot.isEmpty() && !matches(inSlot, recipe.getIngredients())) {
            return false; // another ingredient is in the stand: do not move bottles for this recipe
        }
        int ingredientSource = find(menu, recipe.getIngredients(), -1);
        if (ingredientSource < 0 && inSlot.isEmpty()) {
            return false;
        }
        int bottleSource = find(menu, recipe.getPotionInputs(), -1);
        boolean anyBottle = bottleSource >= 0;
        for (int b = 0; b < BOTTLES; b++) {
            anyBottle |= matches(menu.getSlot(b).getItem(), recipe.getPotionInputs());
        }
        if (!anyBottle) {
            return false;
        }
        int id = menu.containerId;
        if (ingredientSource >= 0 && !menu.getSlot(INGREDIENT).hasItem()) {
            // pick up the stack, drop exactly one into the ingredient slot, put the rest back
            mc.gameMode.handleInventoryMouseClick(id, ingredientSource, 0, ClickType.PICKUP, mc.player);
            mc.gameMode.handleInventoryMouseClick(id, INGREDIENT, 1, ClickType.PICKUP, mc.player);
            mc.gameMode.handleInventoryMouseClick(id, ingredientSource, 0, ClickType.PICKUP, mc.player);
        }
        int used = -1;
        for (int b = 0; b < BOTTLES; b++) {
            if (menu.getSlot(b).hasItem()) {
                continue;
            }
            int source = find(menu, recipe.getPotionInputs(), used);
            if (source < 0) {
                break;
            }
            // potions do not stack: one click picks the bottle up, one puts it down
            mc.gameMode.handleInventoryMouseClick(id, source, 0, ClickType.PICKUP, mc.player);
            mc.gameMode.handleInventoryMouseClick(id, b, 0, ClickType.PICKUP, mc.player);
            used = source;
        }
        return true;
    }

    /** First inventory slot (after {@code after}) holding one of the stacks, or -1. */
    private static int find(BrewingStandMenu menu, List<ItemStack> wanted, int after) {
        for (int i = Math.max(FIRST_INVENTORY, after + 1); i < menu.slots.size(); i++) {
            Slot slot = menu.getSlot(i);
            if (slot.hasItem() && matches(slot.getItem(), wanted)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matches(ItemStack stack, List<ItemStack> wanted) {
        if (stack.isEmpty()) {
            return false;
        }
        for (ItemStack w : wanted) {
            if (ItemStack.isSameItemSameComponents(stack, w)) {
                return true;
            }
        }
        return false;
    }
}
