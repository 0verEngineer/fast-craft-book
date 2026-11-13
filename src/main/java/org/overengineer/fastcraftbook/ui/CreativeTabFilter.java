package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "Recipe Book Is Pain" categories (plan 7.6): the creative inventory tabs used as book filters.
 * A tab's item set is resolved on first use only; building creative tab contents can be slow
 * in large packs, so it never happens on book open.
 */
public final class CreativeTabFilter {
    private static final Map<CreativeModeTab, long[]> ITEMS = new HashMap<>();

    private CreativeTabFilter() {
    }

    /** Category tabs as shown in the creative inventory (no search, hotbar, inventory tabs). */
    public static List<CreativeModeTab> tabs() {
        List<CreativeModeTab> out = new ArrayList<>();
        for (CreativeModeTab tab : CreativeModeTabs.tabs()) {
            if (tab.getType() == CreativeModeTab.Type.CATEGORY && tab.shouldDisplay()) {
                out.add(tab);
            }
        }
        return out;
    }

    public static ItemStack icon(CreativeModeTab tab) {
        try {
            return tab.getIconItem();
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    /** Bitmap over item ids of the tab's display items; builds the tab contents if needed. */
    public static long[] items(CreativeModeTab tab) {
        long[] cached = ITEMS.get(tab);
        if (cached != null) {
            return cached;
        }
        Minecraft mc = Minecraft.getInstance();
        if (tab.getDisplayItems().isEmpty() && mc.level != null && mc.player != null) {
            CreativeModeTabs.tryRebuildTabContents(mc.player.connection.enabledFeatures(),
                    mc.options.operatorItemsTab().get() && mc.player.canUseGameMasterBlocks(),
                    mc.level.registryAccess());
        }
        return bitmap(tab);
    }

    /**
     * Like {@link #items} but never builds tab contents (slow in large packs); null while the
     * contents are not known yet.
     */
    public static long[] itemsIfBuilt(CreativeModeTab tab) {
        long[] cached = ITEMS.get(tab);
        if (cached != null) {
            return cached;
        }
        return tab.getDisplayItems().isEmpty() ? null : bitmap(tab);
    }

    private static long[] bitmap(CreativeModeTab tab) {
        long[] bits = RecipeIndex.newBitmap(BuiltInRegistries.ITEM.size());
        for (ItemStack stack : tab.getDisplayItems()) {
            RecipeIndex.setBit(bits, BuiltInRegistries.ITEM.getId(stack.getItem()));
        }
        ITEMS.put(tab, bits);
        return bits;
    }

    public static void clear() {
        ITEMS.clear();
    }
}
