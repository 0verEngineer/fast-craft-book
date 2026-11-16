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
 * Building creative tab contents can be slow in large packs, so after an index is ready the
 * contents are prebuilt one tab per client tick ({@link #tick}). A book opened before that is done
 * with a remembered tab still builds what it needs (all tabs at once, like vanilla).
 */
public final class CreativeTabFilter {
    private static final Map<CreativeModeTab, long[]> ITEMS = new HashMap<>();
    private static final java.util.Set<CreativeModeTab> SKIPPED = new java.util.HashSet<>();
    private static boolean prebuild;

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
        SKIPPED.clear();
        prebuild = false;
    }

    /** A new index is ready (or the world changed): prebuild the tab contents in the background. */
    public static void schedulePrebuild() {
        prebuild = true;
    }

    /** Client tick: builds the contents of one tab that is not known yet. */
    public static void tick(Minecraft mc) {
        if (!prebuild || mc.level == null || mc.player == null
                || !org.overengineer.fastcraftbook.FastCraftBookConfig.bool(org.overengineer.fastcraftbook.FastCraftBookConfig.RBIP_ENABLE)) {
            return;
        }
        // all category tabs, not tabs(): that one only lists tabs whose contents are built already
        // (shouldDisplay), which is what this builds. JEI and EMI build all tabs when they start,
        // REI does not.
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            if (tab.getType() != CreativeModeTab.Type.CATEGORY || ITEMS.containsKey(tab) || SKIPPED.contains(tab)) {
                continue;
            }
            if (tab.getDisplayItems().isEmpty()) {
                try {
                    tab.buildContents(new CreativeModeTab.ItemDisplayParameters(mc.player.connection.enabledFeatures(),
                            mc.options.operatorItemsTab().get() && mc.player.canUseGameMasterBlocks(),
                            mc.level.registryAccess()));
                } catch (RuntimeException e) {
                    // a mod's tab that cannot be built this way: it is built on first use instead
                    SKIPPED.add(tab);
                    return;
                }
            }
            bitmap(tab);
            return; // one tab per tick
        }
        prebuild = false;
    }
}
