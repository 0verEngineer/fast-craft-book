package org.overengineer.fastcraftbook.compat;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Items of a storage network that the open terminal shows on the client (AE2, Refined Storage,
 * Mekanism QIO).
 * The client only knows them while a terminal is open, which is exactly when the book needs them;
 * JEI's transfer handlers of these mods take the ingredients from the network.
 */
public interface NetworkStock {
    /** True if this adapter reads the given menu. */
    boolean appliesTo(AbstractContainerMenu menu);

    /**
     * Reports every stored item stack type with its amount. The stack may be shared: the sink
     * must not keep or modify it.
     */
    void forEach(AbstractContainerMenu menu, Sink sink);

    /**
     * Index of the terminal's crafting result slot if the mod uses its own slot class or keeps it
     * outside {@code menu.slots} (vanilla result slots there are found without help), or -1.
     */
    default int resultSlot(AbstractContainerMenu menu) {
        return -1;
    }

    /**
     * False for a storage that is not a network (its items are slots of the menu): no network
     * counting, no "from the network" marker, only {@link #resultSlot} and {@link #extraSlots}.
     */
    default boolean isNetwork() {
        return true;
    }

    /** Slots the menu reaches by index but does not keep in {@code menu.slots} (counted like station slots). */
    default java.util.List<net.minecraft.world.inventory.Slot> extraSlots(AbstractContainerMenu menu) {
        return java.util.List.of();
    }

    /**
     * Menu indexes of the storage's own slots, for a storage that is not a network (a backpack, a
     * barrel): a crafted result goes into them, onto stacks of the same item first, then into empty
     * slots, and only what does not fit into the player inventory. Empty for networks: their
     * results only ever go to the player inventory.
     */
    default int[] resultStorageSlots(AbstractContainerMenu menu) {
        return new int[0];
    }

    /**
     * False if the storage's own setting sends crafted results to the player inventory first (its
     * storage slots are then used only when the inventory is full), like its own shift click does.
     */
    default boolean resultsToStorageFirst(AbstractContainerMenu menu) {
        return true;
    }

    /**
     * Client thread, right before the book transfers a recipe into the menu: what the mod's own transfer
     * handler would do first but the recipe viewer's current API skips (Traveler's Backpack: open the
     * crafting upgrade's tab; its result can only be taken while the tab is open).
     */
    default void prepareTransfer(AbstractContainerMenu menu) {
    }

    /** False for a slot of the menu whose item the mod's transfer does not use (it then does not count). */
    default boolean countsSlot(AbstractContainerMenu menu, net.minecraft.world.inventory.Slot slot) {
        return true;
    }

    interface Sink {
        void accept(ItemStack stack, long amount);
    }
}
