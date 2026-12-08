package org.overengineer.fastcraftbook.query;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.transfer.TransferService;

import java.util.HashMap;
import java.util.Map;

/**
 * Which recipes belong to the open screen (plan 6.1). No hard-coded screen list: a category is
 * craftable at a station when the recipe viewer (JEI, EMI or REI) has a transfer handler for
 * (menu, category); a storage terminal without any handler still lists crafting, without
 * transfer. This picks up the AE2 terminal and every other mod GUI with a viewer integration
 * automatically.
 *
 * <p>The answer is cached per menu class and menu type (a few hundred handler lookups, once). The cache is
 * dropped whenever the index changes.
 */
public final class StationResolver {
    public enum Grid {
        /** 2x2 crafting (player inventory or any 2x2 recipe-book menu). */
        SMALL,
        /** No grid restriction known. */
        ANY
    }

    /**
     * @param transfer false: the recipe viewer cannot move recipes into this screen (a storage
     *                 terminal without a handler for it); the book only shows and counts
     */
    public record Station(int[] categories, Grid grid, boolean transfer) {
        public Station(int[] categories, Grid grid) {
            this(categories, grid, true);
        }

        public boolean isEmpty() {
            return categories.length == 0;
        }
    }

    /** A menu class can serve several machines with different menu types (and handlers per type). */
    private record MenuKey(Class<?> menuClass, @org.jetbrains.annotations.Nullable Object type) {
    }

    private static final Map<MenuKey, Station> CACHE = new HashMap<>();
    private static RecipeIndex cachedFor;

    private StationResolver() {
    }

    /** In-game test: every screen gets a station with exactly these categories (more than the dev world has). */
    public static volatile int[] debugCategories;

    public static Station resolve(AbstractContainerMenu menu, RecipeIndex idx) {
        int[] forced = debugCategories;
        if (forced != null) {
            return new Station(forced, Grid.ANY);
        }
        if (cachedFor != idx) {
            CACHE.clear();
            cachedFor = idx;
        }
        MenuKey cacheKey = new MenuKey(menu.getClass(), menuType(menu));
        Station cached = CACHE.get(cacheKey);
        if (cached != null) {
            if (org.overengineer.fastcraftbook.Diagnostics.trace()) {
                org.overengineer.fastcraftbook.Diagnostics.traceThrottled("station " + menu.getClass().getName(),
                        "station {} (cached): {} categories{}", menu.getClass().getSimpleName(), cached.categories().length,
                        cached.transfer() ? "" : " (no transfer)");
            }
            return cached;
        }
        int[] cats = new int[idx.categoryCount()];
        int n = 0;
        for (int c = 0; c < idx.categoryCount(); c++) {
            if (idx.categoryOrder[c].length > 0 && TransferService.hasHandler(menu, c)) {
                cats[n++] = c;
            }
        }
        Grid grid = Grid.ANY;
        if (menu instanceof InventoryMenu) {
            grid = Grid.SMALL;
        } else if (menu instanceof AbstractCraftingMenu book && book.getGridWidth() == 2 && book.getGridHeight() == 2) {
            grid = Grid.SMALL;
        }
        boolean transfer = true;
        if (n == 0 && org.overengineer.fastcraftbook.compat.StorageNetworks.isTerminal(menu)) {
            // a storage terminal the recipe viewer has no handler for (Mekanism's QIO under REI):
            // still list crafting and count the storage, but clicks cannot fill the grid
            for (int c = 0; c < idx.categoryCount(); c++) {
                if (idx.categoryUid[c].equals("minecraft:crafting")) {
                    cats[n++] = c;
                    transfer = false;
                }
            }
        }
        Station s = new Station(java.util.Arrays.copyOf(cats, n), grid, transfer);
        CACHE.put(cacheKey, s);
        if (org.overengineer.fastcraftbook.Diagnostics.debug()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < n; i++) {
                sb.append(i == 0 ? "" : " ").append(idx.categoryUid[cats[i]]);
            }
            org.overengineer.fastcraftbook.Diagnostics.debug("station {} ({}): {} categories [{}]{}, grid {}",
                    menu.getClass().getSimpleName(), menu.getClass().getName(), n, sb, transfer ? "" : " (no transfer)", grid);
        }
        return s;
    }

    /** The kind of screen as the state file keys it: the menu's class and its menu type's registry name (stable between starts). */
    public static String screenKey(AbstractContainerMenu menu) {
        Object type = menuType(menu);
        net.minecraft.resources.Identifier id = type instanceof net.minecraft.world.inventory.MenuType<?> t
                ? net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(t) : null;
        return menu.getClass().getName() + "|" + (id == null ? "" : id.toString());
    }

    /** The menu's type, or null for a menu without one (the player's inventory menu throws). */
    private static Object menuType(AbstractContainerMenu menu) {
        try {
            return menu.getType();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void clear() {
        CACHE.clear();
        cachedFor = null;
    }
}
