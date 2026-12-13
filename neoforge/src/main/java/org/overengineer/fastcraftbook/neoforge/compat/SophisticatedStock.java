package org.overengineer.fastcraftbook.neoforge.compat;

import org.overengineer.fastcraftbook.compat.NetworkStock;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.UpgradeSettingsTabControl;
import net.p3pp3rf1y.sophisticatedcore.client.gui.controls.WidgetBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.common.gui.UpgradeContainerBase;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeContainer;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeTab;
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

    /**
     * Opens the crafting upgrade's tab on the screen the way a click on its icon does: the tab shows its grid, the menu
     * and the server learn the open tab, and a different open tab is closed. Sophisticated's own JEI transfer only sets
     * the menu's state when the tab is closed (the screen's tab, and so its slots, stay as they were), which left the grid
     * and the result slot half open and the next click on the tab closing instead of opening it.
     */
    @Override
    public void prepareTransfer(AbstractContainerMenu menu) {
        if (!(menu instanceof StorageContainerMenuBase<?> m) || !(Minecraft.getInstance().gui.screen() instanceof StorageScreenBase<?> screen)
                || screen.getMenu() != menu) {
            return;
        }
        UpgradeSettingsTabControl control = screen.getUpgradeSettingsControl();
        CraftingUpgradeContainer target = crafting(menu);
        if (control == null || target == null) {
            return;
        }
        // the tabs come in the order of the menu's upgrade containers (after the storage's own settings tab)
        int nth = 0;
        for (UpgradeContainerBase<?, ?> c : m.getUpgradeContainers().values()) {
            if (c == target) {
                break;
            }
            if (c instanceof CraftingUpgradeContainer) {
                nth++;
            }
        }
        CraftingUpgradeTab tab = null;
        for (var child : control.children()) {
            if (child instanceof CraftingUpgradeTab t && nth-- == 0) {
                tab = t;
                break;
            }
        }
        if (tab == null || control.getOpenTab().orElse(null) == tab) {
            return;
        }
        // the first child of a tab is its icon button
        if (!tab.children().isEmpty() && tab.children().get(0) instanceof WidgetBase icon) {
            icon.mouseClicked(new MouseButtonEvent(icon.getX() + 1, icon.getY() + 1, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
        }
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
