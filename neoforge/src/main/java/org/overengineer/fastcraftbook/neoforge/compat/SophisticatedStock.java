package org.overengineer.fastcraftbook.neoforge.compat;

import org.overengineer.fastcraftbook.compat.NetworkStock;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerBase;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Sophisticated Storage and Backpacks: not a network. The storage slots are ordinary slots of the
 * menu and count like a station's, Sophisticated's JEI transfer takes ingredients from them. The
 * crafting upgrade's grid and result slot are not in {@code menu.slots} though (the menu maps
 * their indexes in {@code getSlot}), so they are reported here.
 */
public final class SophisticatedStock implements NetworkStock {
    @Override
    public boolean appliesTo(AbstractContainerMenu menu) {
        return menu instanceof StorageContainerMenuBase<?>;
    }

    @Override
    public boolean isNetwork() {
        return false;
    }

    @Override
    public void forEach(AbstractContainerMenu menu, Sink sink) {
        // the storage slots are menu slots and already counted
    }

    /** The open crafting upgrade, else the first one (JEI's transfer opens it). */
    private static @Nullable CraftingUpgradeContainer crafting(AbstractContainerMenu menu) {
        if (!(menu instanceof StorageContainerMenuBase<?> m)) {
            return null;
        }
        if (m.getOpenContainer().orElse(null) instanceof CraftingUpgradeContainer open) {
            return open;
        }
        for (UpgradeContainerBase<?, ?> c : m.getUpgradeContainers().values()) {
            if (c instanceof CraftingUpgradeContainer crafting) {
                return crafting;
            }
        }
        return null;
    }

    @Override
    public int resultSlot(AbstractContainerMenu menu) {
        CraftingUpgradeContainer c = crafting(menu);
        if (c != null) {
            for (Slot slot : c.getSlots()) {
                if (slot instanceof ResultSlot) {
                    return slot.index;
                }
            }
        }
        return -1;
    }

    /** The storage slots (menu indexes 0 to the storage size): results land in the backpack or barrel first. */
    @Override
    public int[] resultStorageSlots(AbstractContainerMenu menu) {
        if (!(menu instanceof StorageContainerMenuBase<?> m)) {
            return new int[0];
        }
        int n = Math.min(m.getNumberOfStorageInventorySlots(), menu.slots.size());
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = i;
        }
        return out;
    }

    /** The crafting upgrade's "shift click into storage" setting (on by default), as its own shift click uses it. */
    @Override
    public boolean resultsToStorageFirst(AbstractContainerMenu menu) {
        CraftingUpgradeContainer c = crafting(menu);
        return c == null || c.shouldShiftClickIntoStorage();
    }

    @Override
    public List<Slot> extraSlots(AbstractContainerMenu menu) {
        CraftingUpgradeContainer c = crafting(menu);
        if (c == null) {
            return List.of();
        }
        List<Slot> out = new ArrayList<>(9);
        for (Slot slot : c.getSlots()) {
            if (!(slot instanceof ResultSlot)) {
                out.add(slot);
            }
        }
        return out;
    }
}
