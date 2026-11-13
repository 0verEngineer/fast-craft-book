package org.overengineer.fastcraftbook.query;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.transfer.TransferService;

import java.util.HashMap;
import java.util.Map;

/**
 * Which recipes belong to the open screen (plan 6.1). No hard-coded screen list: a category is
 * craftable at a station exactly when JEI has a transfer handler for (menu, category). This
 * picks up the AE2 terminal and every other mod GUI with JEI integration automatically.
 *
 * <p>The answer is cached per menu class (a few hundred handler lookups, once). The cache is
 * dropped whenever the index changes.
 */
public final class StationResolver {
    public enum Grid {
        /** 2x2 crafting (player inventory or any 2x2 recipe-book menu). */
        SMALL,
        /** No grid restriction known. */
        ANY
    }

    public record Station(int[] categories, Grid grid) {
        public boolean isEmpty() {
            return categories.length == 0;
        }
    }

    private static final Map<Class<?>, Station> CACHE = new HashMap<>();
    private static RecipeIndex cachedFor;

    private StationResolver() {
    }

    public static Station resolve(AbstractContainerMenu menu, RecipeIndex idx) {
        if (cachedFor != idx) {
            CACHE.clear();
            cachedFor = idx;
        }
        Station cached = CACHE.get(menu.getClass());
        if (cached != null) {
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
        } else if (menu instanceof RecipeBookMenu<?, ?> book && book.getGridWidth() == 2 && book.getGridHeight() == 2) {
            grid = Grid.SMALL;
        }
        Station s = new Station(java.util.Arrays.copyOf(cats, n), grid);
        CACHE.put(menu.getClass(), s);
        return s;
    }

    public static void clear() {
        CACHE.clear();
        cachedFor = null;
    }
}
