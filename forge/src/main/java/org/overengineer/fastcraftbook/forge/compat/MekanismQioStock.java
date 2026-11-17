package org.overengineer.fastcraftbook.forge.compat;

import org.overengineer.fastcraftbook.compat.NetworkStock;

import mekanism.common.inventory.ISlotClickHandler;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import mekanism.common.inventory.container.slot.VirtualCraftingOutputSlot;
import mekanism.common.inventory.container.slot.VirtualInventoryContainerSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.List;

/**
 * Mekanism QIO: the QIO dashboard and the portable QIO dashboard keep the frequency's items in a
 * client-side list. {@code getQIOItemList()} is the view filtered by the dashboard's search, so the
 * unfiltered list is read from its field; if that is not accessible, the filtered view is used.
 * <p>
 * A dashboard has three crafting windows, all of them slots of the menu, but Mekanism's JEI
 * transfer only fills the selected one (and none while no crafting window is open): only its
 * slots count, and its output slot is the result slot.
 */
public final class MekanismQioStock implements NetworkStock {
    private static final int WINDOW_SLOTS = 10; // 9 inputs, 1 output
    private final @Nullable Field itemList = itemListField();

    private static @Nullable Field itemListField() {
        try {
            Field f = QIOItemViewerContainer.class.getDeclaredField("itemList");
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    @Override
    public boolean appliesTo(AbstractContainerMenu menu) {
        return menu instanceof QIOItemViewerContainer;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void forEach(AbstractContainerMenu menu, Sink sink) {
        if (!(menu instanceof QIOItemViewerContainer qio)) {
            return;
        }
        List<ISlotClickHandler.IScrollableSlot> list = null;
        if (itemList != null) {
            try {
                list = (List<ISlotClickHandler.IScrollableSlot>) itemList.get(qio);
            } catch (ReflectiveOperationException | RuntimeException e) {
                list = null;
            }
        }
        if (list == null) {
            list = qio.getQIOItemList();
        }
        for (ISlotClickHandler.IScrollableSlot entry : list) {
            if (entry.count() > 0) {
                sink.accept(entry.item().getInternalStack(), entry.count());
            }
        }
    }

    @Override
    public int resultSlot(AbstractContainerMenu menu) {
        if (!(menu instanceof QIOItemViewerContainer qio)) {
            return -1;
        }
        byte window = qio.getSelectedCraftingGrid();
        if (window < 0) {
            return -1;
        }
        for (int i = 0; i < WINDOW_SLOTS; i++) {
            VirtualInventoryContainerSlot slot = qio.getCraftingWindowSlot(window, i);
            if (slot instanceof VirtualCraftingOutputSlot) {
                return menu.slots.indexOf(slot);
            }
        }
        return -1;
    }

    @Override
    public boolean countsSlot(AbstractContainerMenu menu, Slot slot) {
        if (!(slot instanceof VirtualInventoryContainerSlot) || !(menu instanceof QIOItemViewerContainer qio)) {
            return true;
        }
        byte window = qio.getSelectedCraftingGrid();
        if (window < 0) {
            return false;
        }
        for (int i = 0; i < WINDOW_SLOTS; i++) {
            if (qio.getCraftingWindowSlot(window, i) == slot) {
                return true;
            }
        }
        return false;
    }
}
