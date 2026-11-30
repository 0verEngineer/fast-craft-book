package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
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
    /** What the result slot held when instant craft was armed: the grid before the transfer arrived. */
    private static int staleItem = -1;
    private static int ticksLeft;
    private static boolean max;

    private InstantCraftManager() {
    }

    /**
     * Arms instant craft for the recipe just transferred into the given menu.
     *
     * @param craftMax shift was held: craft as many as possible
     */
    public static void arm(AbstractContainerMenu menu, int resultItem, boolean craftMax) {
        if (resultItem < 0 || findResultSlot(menu) < 0) {
            return;
        }
        containerId = menu.containerId;
        expectedItem = resultItem;
        ItemStack before = menu.getSlot(findResultSlot(menu)).getItem();
        staleItem = before.isEmpty() ? -1 : BuiltInRegistries.ITEM.getId(before.getItem());
        ticksLeft = TIMEOUT_TICKS;
        max = craftMax;
    }

    public static void disarm() {
        containerId = -1;
        expectedItem = -1;
    }

    /** Disarms and writes why into the debug log. */
    private static void stopped(String why) {
        disarm();
        if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
            org.overengineer.fastcraftbook.Diagnostics.debug("instant craft stopped: {}", why);
        }
    }

    public static boolean armed() {
        return containerId >= 0;
    }

    public static void tick(Minecraft mc) {
        if (containerId < 0) {
            return;
        }
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu.containerId != containerId) {
            stopped("the screen closed or changed");
            return;
        }
        if (--ticksLeft < 0) {
            stopped("no result appeared within " + TIMEOUT_TICKS + " ticks");
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        int slot = findResultSlot(menu);
        if (slot < 0) {
            stopped("no result slot in " + menu.getClass().getSimpleName());
            return;
        }
        ItemStack result = menu.getSlot(slot).getItem(); // getSlot: some menus keep slots outside menu.slots
        if (result.isEmpty()) {
            return; // server has not updated the result yet
        }
        int item = BuiltInRegistries.ITEM.getId(result.getItem());
        if (item == expectedItem) {
            takeResult(mc, menu, slot, max);
        } else if (item == staleItem) {
            return; // still the grid from before the transfer (a terminal that refilled it): wait for the server
        } else {
            stopped("the result slot holds " + BuiltInRegistries.ITEM.getKey(result.getItem()) + ", not the recipe's result");
            return;
        }
        disarm();
    }

    /**
     * Moves the crafted result into the inventory like a shift click; in storage terminals
     * without {@code max} exactly one craft (they refill the grid from the network).
     */
    public static void takeResult(Minecraft mc, AbstractContainerMenu menu, int slot, boolean max) {
        if (!max && org.overengineer.fastcraftbook.compat.StorageNetworks.isTerminal(menu)) {
            craftOnce(mc, menu, slot);
        } else {
            click(mc, menu, slot, ContainerInput.QUICK_MOVE);
        }
    }

    /**
     * Storage terminals refill their crafting grid from the network, so a shift click keeps
     * crafting (Refined Storage crafts until the network runs out). Without shift the result is
     * taken once onto the cursor and put into the inventory instead, the way a shift click would
     * ({@link #targetSlots}). Nothing is picked up unless all of it fits, so nothing stays on the cursor.
     */
    private static void craftOnce(Minecraft mc, AbstractContainerMenu menu, int resultSlot) {
        if (!menu.getCarried().isEmpty()) {
            if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
                org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: result left in the grid, the cursor holds an item");
            }
            return; // the cursor is busy: do nothing rather than mix stacks
        }
        int[] targets = targetSlots(menu, menu.getSlot(resultSlot).getItem());
        if (targets.length == 0) {
            if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
                org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: result left in the grid, no room for it in the inventory");
            }
            return; // no room: leave the result in the grid
        }
        click(mc, menu, resultSlot, ContainerInput.PICKUP);
        for (int target : targets) {
            click(mc, menu, target, ContainerInput.PICKUP); // a left click puts down as much as the stack takes
        }
    }

    /**
     * The main inventory and hotbar slots the result is put into, in click order, like vanilla's
     * shift click out of a result slot: first every stack of the same item that is not full, as
     * much as each takes (vanilla's order: the hotbar from the right, then the main inventory from
     * the bottom right), then the first empty slot for the rest. Empty if the result does not fit.
     */
    static int[] targetSlots(AbstractContainerMenu menu, ItemStack result) {
        if (result.isEmpty()) {
            return new int[0];
        }
        java.util.List<Integer> stacks = new java.util.ArrayList<>();
        int empty = -1;
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            if (!(s.container instanceof net.minecraft.world.entity.player.Inventory) || s.getContainerSlot() >= 36) {
                continue;
            }
            ItemStack in = s.getItem();
            if (in.isEmpty()) {
                if (empty < 0) {
                    empty = i;
                }
            } else if (ItemStack.isSameItemSameComponents(in, result) && s.mayPlace(result)
                    && in.getCount() < s.getMaxStackSize(in)) {
                stacks.add(i);
            }
        }
        stacks.sort(java.util.Comparator.comparingInt(i -> quickMoveRank(menu.slots.get(i).getContainerSlot())));
        int left = result.getCount();
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int i : stacks) {
            if (left <= 0) {
                break;
            }
            Slot s = menu.slots.get(i);
            out.add(i);
            left -= s.getMaxStackSize(s.getItem()) - s.getItem().getCount();
        }
        if (left > 0) {
            if (empty < 0) {
                return new int[0];
            }
            out.add(empty);
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Position of a player inventory slot in vanilla's shift click order out of a result slot (hotbar 8..0, then 35..9). */
    private static int quickMoveRank(int inventorySlot) {
        return inventorySlot < 9 ? 8 - inventorySlot : 9 + 35 - inventorySlot;
    }

    private static java.lang.reflect.Method slotClicked;
    private static boolean slotClickedLooked;

    /**
     * A click on a slot, sent the way the open screen sends it. Some screens handle clicks on
     * their output themselves (AE2's crafting terminal crafts through its own packet and ignores a
     * plain click packet there), so the screen's own slotClicked is used when possible.
     */
    public static void click(Minecraft mc, AbstractContainerMenu menu, int slot, ContainerInput type) {
        if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen
                && screen.getMenu() == menu) {
            if (!slotClickedLooked) {
                slotClickedLooked = true;
                // by signature, not by name: release jars on Forge and Fabric run with other method names
                for (java.lang.reflect.Method m : net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class
                        .getDeclaredMethods()) {
                    if (m.getReturnType() == void.class && java.util.Arrays.equals(m.getParameterTypes(),
                            new Class<?>[]{Slot.class, int.class, int.class, ContainerInput.class})) {
                        try {
                            m.setAccessible(true);
                            slotClicked = m;
                        } catch (RuntimeException e) {
                            slotClicked = null;
                        }
                        break;
                    }
                }
            }
            if (slotClicked != null) {
                try {
                    slotClicked.invoke(screen, menu.getSlot(slot), slot, 0, type);
                    return;
                } catch (java.lang.reflect.InvocationTargetException e) {
                    clickFailed(e.getCause());
                    return; // the screen's own handling failed: a plain click would fail the same way
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // fall back to the plain click packet
                }
            }
        }
        try {
            mc.gameMode.handleContainerInput(menu.containerId, slot, 0, type, mc.player);
        } catch (RuntimeException e) {
            clickFailed(e); // a mod's menu that cannot take this click (e.g. a slot outside menu.slots)
        }
    }

    private static boolean clickFailureLogged;

    private static void clickFailed(Throwable t) {
        disarm();
        if (!clickFailureLogged) {
            clickFailureLogged = true;
            org.overengineer.fastcraftbook.Diagnostics.warn("Instant craft: the screen did not take a click, stopped", t);
        }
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
        // storage terminals with their own crafting slot class (AE2)
        return org.overengineer.fastcraftbook.compat.StorageNetworks.resultSlot(menu);
    }
}
