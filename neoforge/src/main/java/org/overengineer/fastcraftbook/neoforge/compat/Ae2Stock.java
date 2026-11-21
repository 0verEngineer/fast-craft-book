package org.overengineer.fastcraftbook.neoforge.compat;

import org.overengineer.fastcraftbook.compat.NetworkStock;

import appeng.api.stacks.AEItemKey;
import appeng.client.gui.me.common.Repo;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.slot.AppEngCraftingSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * AE2: every ME terminal menu (crafting terminal, wireless and ExtendedAE variants) holds the
 * client-side repository the terminal screen fills from the server's updates. Only stored items
 * count; entries that are merely craftable by autocrafting (stored amount 0) are skipped.
 */
public final class Ae2Stock implements NetworkStock {
    @Override
    public boolean appliesTo(AbstractContainerMenu menu) {
        return menu instanceof MEStorageMenu m && m.getClientRepo() instanceof Repo;
    }

    @Override
    public int resultSlot(AbstractContainerMenu menu) {
        for (int i = 0; i < menu.slots.size(); i++) {
            if (menu.slots.get(i) instanceof AppEngCraftingSlot) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void forEach(AbstractContainerMenu menu, Sink sink) {
        if (!(menu instanceof MEStorageMenu m) || !(m.getClientRepo() instanceof Repo repo)) {
            return;
        }
        for (GridInventoryEntry e : repo.getAllEntries()) {
            if (e.getStoredAmount() > 0 && e.getWhat() instanceof AEItemKey key) {
                sink.accept(key.getReadOnlyStack(), e.getStoredAmount());
            }
        }
    }
}
