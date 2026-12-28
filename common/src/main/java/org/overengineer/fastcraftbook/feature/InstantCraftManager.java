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
 * next update of the result slot is answered by taking the result: a QUICK_MOVE (shift click)
 * on that slot, or in storage terminals and storages without Shift one craft that is picked up
 * and put down slot by slot ({@link #takeResult}). Shift with a limit is {@link StackCrafter}'s part.
 *
 * <p>Aborts without doing anything if the result does not match the clicked recipe or the
 * container changed meanwhile. Never touches the index or the candidate set; the resulting
 * inventory change flows through the normal watcher path.
 */
public final class InstantCraftManager {
    private static final int TIMEOUT_TICKS = 40;

    private static int containerId = -1;
    private static int expectedItem = -1;
    /** The stack the clicked recipe promises: the result must carry its components ({@link ResultCheck}). */
    private static ItemStack expectedStack = ItemStack.EMPTY;
    private static ItemStack staleStack = ItemStack.EMPTY;
    /** What the result slot held when instant craft was armed: the grid before the transfer arrived. */
    private static int staleItem = -1;
    private static int ticksLeft;
    private static boolean max;

    /** After the clicks of {@link #craftOnce}: the container to watch for a stack they left on the cursor, or -1. */
    private static int recoverContainerId = -1;
    private static int recoverWait;
    private static int recoverLeft;
    private static int recoverSeen;
    /** The result the clicks picked up and the stacks their target slots held on the client before them (for the log). */
    private static ItemStack recoverResult = ItemStack.EMPTY;
    private static final java.util.List<ItemStack> recoverTargetItems = new java.util.ArrayList<>();

    private InstantCraftManager() {
    }

    /**
     * Arms instant craft for the recipe just transferred into the given menu.
     *
     * @param craftMax shift was held: craft as many as possible
     */
    public static void arm(AbstractContainerMenu menu, int resultItem, ItemStack expected, boolean craftMax) {
        if (resultItem < 0 || findResultSlot(menu) < 0) {
            return;
        }
        containerId = menu.containerId;
        expectedItem = resultItem;
        expectedStack = expected;
        ItemStack before = menu.getSlot(findResultSlot(menu)).getItem();
        staleItem = before.isEmpty() ? -1 : BuiltInRegistries.ITEM.getId(before.getItem());
        staleStack = before.copy();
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
        recoverCursor(mc);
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
        if (item == expectedItem && ResultCheck.matches(expectedStack, result)) {
            takeResult(mc, menu, slot, max);
        } else if (item == expectedItem && !ItemStack.isSameItemSameComponents(staleStack, result)) {
            stopped("the result slot holds another variant of " + BuiltInRegistries.ITEM.getKey(result.getItem())
                    + " than the recipe's result (components: " + result.getComponentsPatch() + ")");
            return;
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
     * taken once onto the cursor and put down instead: into a backpack's or barrel's own slots
     * first, else into the player inventory ({@link #targetSlots}). Nothing is picked up unless all of
     * it fits, so nothing stays on the cursor.
     */
    private static void craftOnce(Minecraft mc, AbstractContainerMenu menu, int resultSlot) {
        if (!menu.getCarried().isEmpty()) {
            if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
                org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: result left in the grid, the cursor holds an item");
            }
            return; // the cursor is busy: do nothing rather than mix stacks
        }
        // a vanilla-type result slot that does not give its result out (Traveler's Backpack with its crafting tab
        // closed): the clicks below would pick up the target stacks instead. Result slots of their own class
        // (AE2) refuse vanilla pickups and handle the click themselves.
        Slot result = menu.getSlot(resultSlot);
        if (result instanceof ResultSlot && !result.mayPickup(mc.player)) {
            if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
                org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: result left in the grid, its slot does not give it out");
            }
            return;
        }
        int[] targets = targetSlots(menu, menu.getSlot(resultSlot).getItem());
        if (targets.length == 0) {
            if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
                org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: result left in the grid, no room for it in the inventory");
            }
            return; // no room: leave the result in the grid
        }
        recoverResult = menu.getSlot(resultSlot).getItem().copy();
        recoverTargetItems.clear();
        for (int target : targets) {
            recoverTargetItems.add(menu.getSlot(target).getItem().copy());
        }
        click(mc, menu, resultSlot, ContainerInput.PICKUP);
        for (int target : targets) {
            click(mc, menu, target, ContainerInput.PICKUP); // a left click puts down as much as the stack takes
        }
        recoverContainerId = menu.containerId;
        recoverWait = RECOVER_WAIT_TICKS;
        recoverLeft = RECOVER_WINDOW_TICKS;
        recoverSeen = 0;
    }

    /**
     * The player pressed a mouse button or a key on a screen (a real event, not one of {@link #click}'s packets): whatever
     * is on the cursor from now on may be theirs, so the cursor check of {@link #craftOnce} ends for good.
     */
    public static void playerInput() {
        if (recoverContainerId >= 0) {
            recoverContainerId = -1;
            if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
                org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: cursor check ended, the player gave input");
            }
        }
    }

    /** {@link StackCrafter} takes over the cursor. */
    static void endCursorCheck() {
        recoverContainerId = -1;
    }

    /** A plain left click on a slot. */
    static void pickup(Minecraft mc, AbstractContainerMenu menu, int slot) {
        click(mc, menu, slot, ContainerInput.PICKUP);
    }

    /** A shift click on a slot. */
    static void quickMove(Minecraft mc, AbstractContainerMenu menu, int slot) {
        click(mc, menu, slot, ContainerInput.QUICK_MOVE);
    }

    private static final int RECOVER_WAIT_TICKS = 4;
    private static final int RECOVER_WINDOW_TICKS = 40;

    /**
     * The target slots are chosen from the client's copy of the menu. When the server's packets of a transfer have only
     * partly been applied (a loaded machine), a slot that looks empty can hold an item on the server: the click then
     * swaps, the server's correction arrives and an item the clicks never meant to touch is on the cursor (glass in
     * Traveler's Backpack's beacon craft, once in a while). A few ticks after the clicks, once the server has answered,
     * that stack is put down like a result would be ({@link #targetSlots}); a stack that stays for two ticks is a
     * leftover, not something the player is carrying on purpose just after an instant craft.
     *
     * <p>Only for what the clicks themselves left: the cursor was empty before them, and any mouse press or key press of
     * the player ends the check at once ({@link #playerInput}), so a stack the player picks up afterwards is never touched.
     * (The leftover of a stale slot is an item the client never saw, so its origin cannot be compared with the slots.)
     */
    private static void recoverCursor(Minecraft mc) {
        if (recoverContainerId < 0) {
            return;
        }
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu.containerId != recoverContainerId
                || --recoverLeft < 0) {
            recoverContainerId = -1;
            return;
        }
        if (--recoverWait >= 0) {
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        ItemStack carried = menu.getCarried();
        if (carried.isEmpty()) {
            if (recoverSeen == 0) {
                return; // keep watching for the rest of the window: the server's correction can be late
            }
            recoverContainerId = -1;
            return;
        }
        if (++recoverSeen < 2) {
            return;
        }
        int[] targets = targetSlots(menu, carried);
        if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
            boolean known = ItemStack.isSameItem(carried, recoverResult)
                    || recoverTargetItems.stream().anyMatch(t -> ItemStack.isSameItem(carried, t));
            org.overengineer.fastcraftbook.Diagnostics.debug("instant craft: {} was left on the cursor, put down into {} ({})",
                    BuiltInRegistries.ITEM.getKey(carried.getItem()), java.util.Arrays.toString(targets),
                    known ? "the result or what a target slot held" : "an item the client never saw in a target slot");
        }
        recoverContainerId = -1;
        for (int target : targets) {
            click(mc, menu, target, ContainerInput.PICKUP);
        }
    }

    /**
     * The slots the result is put into, in click order. In a storage that is not a network (a
     * backpack, a barrel: {@link org.overengineer.fastcraftbook.compat.StorageNetworks#resultStorageSlots})
     * its own slots come first, like its own shift click: every stack of the same item that is not
     * full, as much as each takes, then empty slots. Then the player's
     * main inventory and hotbar, like vanilla's shift click out of a result slot: stacks of the same
     * item first (the hotbar from the right, then the main inventory from the bottom right), then the
     * first empty slot. A storage whose own setting sends results to the player first gets its slots
     * after the inventory. Empty if the result does not fit.
     */
    static int[] targetSlots(AbstractContainerMenu menu, ItemStack result) {
        if (result.isEmpty()) {
            return new int[0];
        }
        java.util.List<Integer> inventory = new java.util.ArrayList<>();
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot s = menu.slots.get(i);
            if (s.container instanceof net.minecraft.world.entity.player.Inventory && s.getContainerSlot() < 36) {
                inventory.add(i);
            }
        }
        java.util.List<Integer> inventoryStacks = new java.util.ArrayList<>(inventory);
        inventoryStacks.sort(java.util.Comparator.comparingInt(i -> quickMoveRank(menu.slots.get(i).getContainerSlot())));
        java.util.List<Integer> storage = new java.util.ArrayList<>();
        for (int i : org.overengineer.fastcraftbook.compat.StorageNetworks.resultStorageSlots(menu)) {
            if (i >= 0 && i < menu.slots.size() && !inventory.contains(i)) {
                storage.add(i);
            }
        }
        int[] left = {result.getCount()};
        java.util.List<Integer> out = new java.util.ArrayList<>();
        if (org.overengineer.fastcraftbook.compat.StorageNetworks.resultsToStorageFirst(menu)) {
            place(menu, storage, storage, result, left, out);
            place(menu, inventoryStacks, inventory, result, left, out);
        } else {
            place(menu, inventoryStacks, inventory, result, left, out);
            place(menu, storage, storage, result, left, out);
        }
        return left[0] > 0 ? new int[0] : out.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Adds to {@code out} the slots among {@code stacks} that hold the same item and have room,
     * then empty slots among {@code empties}, until {@code left[0]} items are placed.
     */
    private static void place(AbstractContainerMenu menu, java.util.List<Integer> stacks, java.util.List<Integer> empties,
                              ItemStack result, int[] left, java.util.List<Integer> out) {
        for (int i : stacks) {
            if (left[0] <= 0) {
                return;
            }
            Slot s = menu.slots.get(i);
            ItemStack in = s.getItem();
            if (!in.isEmpty() && sameItem(in, result) && s.mayPlace(result) && in.getCount() < s.getMaxStackSize(in)) {
                out.add(i);
                left[0] -= s.getMaxStackSize(in) - in.getCount();
            }
        }
        for (int i : empties) {
            if (left[0] <= 0) {
                return;
            }
            Slot s = menu.slots.get(i);
            if (!s.hasItem() && s.mayPlace(result) && !out.contains(i)) {
                out.add(i);
                left[0] -= s.getMaxStackSize(result);
            }
        }
    }

    private static boolean sameItem(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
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
        // a storage adapter knows its crafting result among several result slots (Traveler's Backpack's stonecutter
        // upgrade) or a result slot of its own class (AE2)
        int own = org.overengineer.fastcraftbook.compat.StorageNetworks.resultSlot(menu);
        if (own >= 0) {
            return own;
        }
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
