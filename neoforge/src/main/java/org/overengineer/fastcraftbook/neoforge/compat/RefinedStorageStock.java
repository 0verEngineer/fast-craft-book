package org.overengineer.fastcraftbook.neoforge.compat;

import org.overengineer.fastcraftbook.compat.NetworkStock;

import com.refinedmods.refinedstorage.api.resource.ResourceKey;
import com.refinedmods.refinedstorage.api.resource.list.ResourceList;
import com.refinedmods.refinedstorage.common.grid.AbstractGridContainerMenu;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * Refined Storage 2: every grid menu (grid, crafting grid, wireless and portable grids) keeps the
 * network contents in a client-side repository. Its backing list is unfiltered (the grid's search
 * only filters the view). Entries with amount 0 (only autocraftable) are skipped.
 */
public final class RefinedStorageStock implements NetworkStock {
    @Override
    public boolean appliesTo(AbstractContainerMenu menu) {
        return menu instanceof AbstractGridContainerMenu;
    }

    @Override
    public void forEach(AbstractContainerMenu menu, Sink sink) {
        if (!(menu instanceof AbstractGridContainerMenu grid)) {
            return;
        }
        ResourceList list = grid.getRepository().copyBackingList();
        for (ResourceKey key : list.getAll()) {
            if (key instanceof ItemResource item) {
                long amount = list.get(key);
                if (amount > 0) {
                    sink.accept(item.toItemStack(), amount);
                }
            }
        }
    }
}
