package org.overengineer.fastcraftbook.forge.compat;

import com.refinedmods.refinedstorage.container.GridContainerMenu;
import com.refinedmods.refinedstorage.container.slot.grid.ResultCraftingGridSlot;
import com.refinedmods.refinedstorage.screen.grid.GridScreen;
import com.refinedmods.refinedstorage.screen.grid.stack.IGridStack;
import com.refinedmods.refinedstorage.screen.grid.stack.ItemGridStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.overengineer.fastcraftbook.compat.NetworkStock;

/**
 * Refined Storage 1.12 (1.20.1): unlike Refined Storage 2, the grid's client-side contents live in
 * the grid screen's view, not in the menu. {@code getAllStacks} is the unfiltered map (the
 * search only filters {@code getStacks}). Entries with quantity 0 (only autocraftable) are skipped.
 */
public final class RefinedStorageStock implements NetworkStock {
    @Override
    public boolean appliesTo(AbstractContainerMenu menu) {
        return menu instanceof GridContainerMenu;
    }

    @Override
    public int resultSlot(AbstractContainerMenu menu) {
        for (int i = 0; i < menu.slots.size(); i++) {
            if (menu.slots.get(i) instanceof ResultCraftingGridSlot) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void forEach(AbstractContainerMenu menu, Sink sink) {
        if (!(Minecraft.getInstance().screen instanceof GridScreen screen) || screen.getMenu() != menu
                || screen.getView() == null) {
            return;
        }
        for (IGridStack stack : screen.getView().getAllStacks()) {
            if (stack instanceof ItemGridStack item && item.getQuantity() > 0) {
                sink.accept(item.getStack(), item.getQuantity());
            }
        }
    }
}
