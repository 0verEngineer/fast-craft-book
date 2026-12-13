package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.upgrades.crafting.CraftingUpgradeTab;

/** The crafting upgrade's tab on a Sophisticated screen (backpack, storage), for the checks of {@link StorageTests}. */
final class SophisticatedTabs {
    private SophisticatedTabs() {
    }

    /** True if the screen's own open tab is the crafting upgrade's: what a player's click on its icon leads to. */
    static boolean craftingTabOpen(Minecraft mc) {
        return mc.gui.screen() instanceof StorageScreenBase<?> screen && screen.getUpgradeSettingsControl().getOpenTab()
                .filter(tab -> tab instanceof CraftingUpgradeTab).isPresent();
    }

    /** Closes the screen's open tab the way its own close does (the menu is told by the tab's handlers). */
    static void closeOpenTab(Minecraft mc) {
        if (mc.gui.screen() instanceof StorageScreenBase<?> screen) {
            screen.getUpgradeSettingsControl().getOpenTab().ifPresent(tab -> tab.close());
        }
    }
}
