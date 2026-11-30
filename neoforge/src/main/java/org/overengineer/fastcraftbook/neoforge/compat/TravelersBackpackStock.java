package org.overengineer.fastcraftbook.neoforge.compat;

import com.tiviacz.travelersbackpack.inventory.menu.BackpackBaseMenu;
import com.tiviacz.travelersbackpack.inventory.upgrades.crafting.CraftingUpgrade;
import com.tiviacz.travelersbackpack.network.ServerboundActionTagPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.overengineer.fastcraftbook.compat.NetworkStock;

import java.util.Optional;

/**
 * Traveler's Backpack (10.x and newer, its crafting upgrade): not a network. Only the access to the
 * backpack's menu; what the book does with it (counting, where a result goes) is common code.
 * The storage, the crafting grid and the result are slots of the menu; the slot ranges are the
 * menu's own fields.
 */
public final class TravelersBackpackStock implements NetworkStock {
    @Override
    public boolean appliesTo(AbstractContainerMenu menu) {
        return menu instanceof BackpackBaseMenu;
    }

    @Override
    public boolean isNetwork() {
        return false;
    }

    @Override
    public void forEach(AbstractContainerMenu menu, Sink sink) {
        // the backpack's slots are menu slots and already counted
    }

    private static Optional<CraftingUpgrade> crafting(AbstractContainerMenu menu) {
        return menu instanceof BackpackBaseMenu m ? m.getWrapper().getUpgrade(CraftingUpgrade.class) : Optional.empty();
    }

    /**
     * Opens the crafting upgrade's tab, as Traveler's own JEI transfer handler does in the method JEI's
     * current API no longer calls: the result can only be taken while the tab is open.
     */
    @Override
    public void prepareTransfer(AbstractContainerMenu menu) {
        crafting(menu).filter(c -> !c.isTabOpened()).ifPresent(c ->
                ServerboundActionTagPacket.create(ServerboundActionTagPacket.UPGRADE_TAB, c.getDataHolderSlot(), true, 0));
    }

    /** The crafting upgrade's result slot (other upgrades, e.g. the stonecutter, have result slots too). */
    @Override
    public int resultSlot(AbstractContainerMenu menu) {
        if (!(menu instanceof BackpackBaseMenu m) || crafting(menu).isEmpty()) {
            return -1;
        }
        int i = m.CRAFTING_RESULT;
        return i >= 0 && i < menu.slots.size() && menu.slots.get(i) instanceof ResultSlot ? i : -1;
    }

    /** The backpack's storage slots: results land in the backpack (see {@link #resultsToStorageFirst}). */
    @Override
    public int[] resultStorageSlots(AbstractContainerMenu menu) {
        if (!(menu instanceof BackpackBaseMenu m)) {
            return new int[0];
        }
        int start = Math.max(0, m.BACKPACK_INV_START);
        int end = Math.min(m.BACKPACK_INV_END, menu.slots.size());
        int[] out = new int[Math.max(0, end - start)];
        for (int i = start; i < end; i++) {
            out[i - start] = i;
        }
        return out;
    }

    /** The crafting upgrade's "shift click into backpack" switch (off by default), as its own shift click uses it. */
    @Override
    public boolean resultsToStorageFirst(AbstractContainerMenu menu) {
        return crafting(menu).map(c -> c.shiftClickToBackpack(c.getDataHolderStack())).orElse(true);
    }

    /**
     * What the backpack's recipe transfer takes from: its storage, the player inventory and the
     * crafting grid; not the tool slots, upgrade slots or other upgrades' slots.
     */
    @Override
    public boolean countsSlot(AbstractContainerMenu menu, Slot slot) {
        if (!(menu instanceof BackpackBaseMenu m)) {
            return true;
        }
        int i = slot.index;
        if (i < m.BACKPACK_INV_END || (i >= m.PLAYER_INV_START && i < m.PLAYER_HOT_END)) {
            return true;
        }
        return crafting(menu).isPresent() && i >= m.CRAFTING_GRID_START && i < m.CRAFTING_GRID_START + 9;
    }
}
