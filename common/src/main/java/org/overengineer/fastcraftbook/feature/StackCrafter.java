package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.compat.StorageNetworks;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.CraftAmount;
import org.overengineer.fastcraftbook.state.ExactMatcher;
import org.overengineer.fastcraftbook.transfer.TransferService;

/**
 * Shift + click with instant craft and a limit ({@code instantCraft.shiftAmount}): takes the result a given number of
 * times. A shift click on the result slot cannot be limited (it crafts until the grid is empty, in terminals that refill
 * it until the storage is), so the result is picked up once per craft, up to one stack on the cursor, and put down when
 * the server's answer shows what is really there. A crafting grid that ran empty is filled again while the ingredients
 * last; what is left in it at the end goes back into the inventory.
 *
 * <p>Every click on the result is at most one craft, whatever the client believes about the grid, so the limit is never
 * exceeded. Client thread only.
 */
public final class StackCrafter {
    /** For the first result after a transfer. */
    private static final int RESULT_TICKS = 40;
    /** For a terminal (or the server's grid) to show the next result before the grid is filled again. */
    private static final int REFILL_TICKS = 5;
    /** The cursor holds less than was asked for: how long it must stay the same to count as the server's answer. */
    private static final int SETTLE_TICKS = 10;

    private static @Nullable AbstractContainerScreen<?> screen;
    private static @Nullable RecipeIndex index; // the recipe id belongs to this index
    private static ItemStack expected = ItemStack.EMPTY;
    private static int recipe;
    private static int remaining;
    private static int perCraft;
    private static boolean onCursor;
    private static int requested;
    private static int seen;
    private static int stable;
    private static int wait;
    private static boolean crafted;
    private static boolean fruitless; // the grid was filled again and nothing came of it yet

    private StackCrafter() {
    }

    /** The recipe was just transferred into the screen's grid: take its result {@code crafts} times. */
    public static void start(AbstractContainerScreen<?> host, RecipeIndex idx, int recipeId, int crafts) {
        InstantCraftManager.disarm();
        InstantCraftManager.endCursorCheck(); // it would put down the stack this class collects on the cursor
        screen = host;
        index = idx;
        recipe = recipeId;
        expected = ResultCheck.expected(idx, recipeId);
        remaining = crafts;
        perCraft = 1;
        onCursor = false;
        crafted = false;
        fruitless = false;
        wait = RESULT_TICKS;
        CraftProgress.begin(crafts, System.nanoTime());
    }

    public static boolean running() {
        return screen != null;
    }

    /** True while crafted items are on the cursor: a transfer must wait. */
    public static boolean holding() {
        return screen != null && onCursor;
    }

    /** Another Shift + click on the same recipe while it runs: that many more. False if something else runs. */
    public static boolean more(RecipeIndex idx, int recipeId, int crafts) {
        if (screen == null || idx != index || recipeId != recipe) {
            return false;
        }
        remaining += crafts;
        CraftProgress.extend(crafts);
        return true;
    }

    public static void stop() {
        screen = null;
        CraftProgress.end();
        index = null;
        expected = ItemStack.EMPTY;
        onCursor = false;
    }

    private static void stop(String why) {
        if (Diagnostics.debug()) {
            Diagnostics.debug("shift craft stopped, {} crafts not made: {}", remaining, why);
        }
        stop();
    }

    /** A mouse press that went to the host screen: slots and cursor are the player's again. */
    public static void hostPressed() {
        if (screen != null) {
            stop("the player clicked in the screen");
        }
    }

    public static void tick(Minecraft mc) {
        AbstractContainerScreen<?> host = screen;
        if (host == null) {
            return;
        }
        AbstractContainerMenu menu = host.getMenu();
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu != menu) {
            stop("the screen closed or changed");
            return;
        }
        int slot = InstantCraftManager.findResultSlot(menu);
        if (slot < 0) {
            stop("no result slot");
            return;
        }
        ItemStack carried = menu.getCarried();
        if (onCursor) {
            putDown(mc, menu, carried);
        } else if (!carried.isEmpty()) {
            if (crafted && ResultCheck.matches(expected, carried)) {
                collect(0); // more arrived after the last stack was put down
            } else {
                stop("the cursor holds an item");
            }
        } else {
            pickUp(mc, host, menu, slot);
        }
    }

    private static void pickUp(Minecraft mc, AbstractContainerScreen<?> host, AbstractContainerMenu menu, int slot) {
        Slot s = menu.getSlot(slot);
        ItemStack result = s.getItem();
        if (result.isEmpty() || !ResultCheck.matches(expected, result)) {
            if (--wait < 0) {
                fillAgain(mc, host, menu, slot);
            }
            return;
        }
        // a vanilla-type result slot that does not give its result out, as in InstantCraftManager.craftOnce
        if (s instanceof ResultSlot && !s.mayPickup(mc.player)) {
            stop("the result slot does not give its result out");
            return;
        }
        perCraft = result.getCount();
        int batch = CraftAmount.batch(remaining, perCraft, result.getMaxStackSize(), gridSets(menu));
        while (batch > 0 && InstantCraftManager.targetSlots(menu, result.copyWithCount(batch * perCraft)).length == 0) {
            batch--;
        }
        if (batch == 0) {
            stop("no room for the result");
            return;
        }
        int items = batch * perCraft;
        for (int i = 0; i < batch; i++) {
            InstantCraftManager.pickup(mc, menu, slot);
        }
        collect(items);
    }

    private static void collect(int items) {
        onCursor = true;
        requested = items;
        seen = -1;
        stable = 0;
    }

    private static void putDown(Minecraft mc, AbstractContainerMenu menu, ItemStack carried) {
        if (!carried.isEmpty() && !ResultCheck.matches(expected, carried)) {
            stop("the cursor holds another item");
            return;
        }
        int count = carried.getCount();
        stable = count == seen ? stable + 1 : 0;
        seen = count;
        if (count < requested && stable < SETTLE_TICKS) {
            return; // the server has not answered all clicks yet
        }
        onCursor = false;
        wait = REFILL_TICKS;
        if (count == 0) {
            return; // the result was gone on the server
        }
        int[] targets = InstantCraftManager.targetSlots(menu, carried);
        if (targets.length == 0) {
            stop("no room for the crafted items");
            return;
        }
        for (int target : targets) {
            InstantCraftManager.pickup(mc, menu, target); // a left click puts down as much as the stack takes
        }
        int made = Math.max(1, count / perCraft);
        remaining -= made;
        CraftProgress.advance(made);
        crafted = true;
        fruitless = false;
        if (remaining <= 0) {
            finish(mc, menu);
        }
    }

    /** The result did not come back: fill a crafting grid again while the ingredients last. */
    private static void fillAgain(Minecraft mc, AbstractContainerScreen<?> host, AbstractContainerMenu menu, int slot) {
        if (!crafted) {
            stop("no result appeared");
            return;
        }
        ExactMatcher matcher = BookRuntime.matcher();
        // only crafting grids: a smithing table or a similar station makes one per transfer, as without a limit
        boolean grid = menu.getSlot(slot) instanceof ResultSlot || StorageNetworks.isTerminal(menu);
        if (!grid || fruitless || matcher == null || BookRuntime.index() != index || !matcher.canCraft(recipe)
                || TransferService.transfer(host, recipe, true, true) != TransferService.Result.TRANSFERRED) {
            finish(mc, menu); // all that could be made is made
            return;
        }
        fruitless = true;
        wait = RESULT_TICKS;
    }

    /** Puts what is left in a plain crafting grid back into the inventory (a terminal keeps its grid filled). */
    private static void finish(Minecraft mc, AbstractContainerMenu menu) {
        if (!StorageNetworks.isTerminal(menu)) {
            for (int i = 0; i < menu.slots.size(); i++) {
                if (inGrid(menu.slots.get(i))) {
                    InstantCraftManager.quickMove(mc, menu, i);
                }
            }
        }
        stop();
    }

    /** Crafts the grid holds right now; no limit where it is refilled or cannot be read. */
    private static int gridSets(AbstractContainerMenu menu) {
        int sets = Integer.MAX_VALUE;
        if (!StorageNetworks.isTerminal(menu)) {
            for (Slot s : menu.slots) {
                if (inGrid(s)) {
                    sets = Math.min(sets, s.getItem().getCount());
                }
            }
        }
        return sets;
    }

    /** A filled slot of a crafting grid. */
    private static boolean inGrid(Slot s) {
        return s.container instanceof CraftingContainer && !(s instanceof ResultSlot) && s.hasItem();
    }
}
