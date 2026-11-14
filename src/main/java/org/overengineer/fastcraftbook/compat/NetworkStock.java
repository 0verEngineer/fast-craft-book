package org.overengineer.fastcraftbook.compat;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Items of a storage network that the open terminal shows on the client (AE2, Refined Storage).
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
     * Index of the terminal's crafting result slot if the mod uses its own slot class (vanilla
     * result slots are found without help), or -1.
     */
    default int resultSlot(AbstractContainerMenu menu) {
        return -1;
    }

    interface Sink {
        void accept(ItemStack stack, long amount);
    }
}
