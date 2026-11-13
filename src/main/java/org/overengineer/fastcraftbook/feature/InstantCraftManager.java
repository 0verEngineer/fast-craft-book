package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Instant craft (plan 7.2), modelled on brbe's InstantCraftingManager: after a recipe click the
 * next update of the result slot is answered with a QUICK_MOVE (shift click) on that slot, which
 * moves the result into the inventory.
 *
 * <p>Aborts without doing anything if the result does not match the clicked recipe or the
 * container changed meanwhile. Never touches the index or the candidate set; the resulting
 * inventory change flows through the normal watcher path.
 */
public final class InstantCraftManager {
    private static final int TIMEOUT_TICKS = 40;

    private static int containerId = -1;
    private static int expectedItem = -1;
    private static int ticksLeft;

    private InstantCraftManager() {
    }

    /** Arms instant craft for the recipe just transferred into the given menu. */
    public static void arm(AbstractContainerMenu menu, int resultItem) {
        if (resultItem < 0 || findResultSlot(menu) < 0) {
            return;
        }
        containerId = menu.containerId;
        expectedItem = resultItem;
        ticksLeft = TIMEOUT_TICKS;
    }

    public static void disarm() {
        containerId = -1;
        expectedItem = -1;
    }

    public static boolean armed() {
        return containerId >= 0;
    }

    public static void tick(Minecraft mc) {
        if (containerId < 0) {
            return;
        }
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu.containerId != containerId || --ticksLeft < 0) {
            disarm();
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        int slot = findResultSlot(menu);
        if (slot < 0) {
            disarm();
            return;
        }
        ItemStack result = menu.slots.get(slot).getItem();
        if (result.isEmpty()) {
            return; // server has not updated the result yet
        }
        if (BuiltInRegistries.ITEM.getId(result.getItem()) == expectedItem) {
            mc.gameMode.handleInventoryMouseClick(containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
        }
        disarm();
    }

    /** Index of the crafting result slot of a menu, or -1. */
    public static int findResultSlot(AbstractContainerMenu menu) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            Container c = s.container;
            if (s instanceof ResultSlot || c instanceof ResultContainer) {
                return i;
            }
        }
        return -1;
    }
}
