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

    /** False for a slot of the menu whose item the mod's transfer does not use (it then does not count). */
    default boolean countsSlot(AbstractContainerMenu menu, net.minecraft.world.inventory.Slot slot) {
        return true;
    }

    interface Sink {
        void accept(ItemStack stack, long amount);
    }
}
