package org.overengineer.fastcraftbook.devtest;

import net.minecraft.world.item.CreativeModeTab;
import org.lwjgl.glfw.GLFW;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.FavoriteManager;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.BookList;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.CreativeTabFilter;

/** M18: favorites per result item at the crafting table (key A, middle click, tab, star). */
final class FavoriteTests {
    private FavoriteTests() {
    }

    private static int item(int recipe) {
        return BookRuntime.index().recipeResultItem[recipe];
    }

    /** Entries holding a recipe of the item, and whether all of them are at position 0. */
    private static String placesOf(BookPanel p, int item) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < p.debugListSize(); i++) {
            int len = p.debugEntryLength(i);
            for (int k = 0; k < len; k++) {
                if (item(p.debugEntryMember(i, k)) == item) {
                    sb.append(i).append(' ');
                    break;
                }
            }
        }
        return sb.toString().trim();
    }

    static void add(Scenario s) {
        int[] fav = new int[1];
        s.run("favorite: hover the last entry", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSelectTab(null);
            int[] c = p.debugCellCenter(Math.min(p.debugListSize(), p.debugPageSize()) - 1);
            DevTest.hover(mc, c[0], c[1]);
        });
        // the hovered entry is found while the book renders; with few frames per tick (a busy machine, the
        // inactivity fps limit) two ticks could pass without a frame, and key A then had nothing to act on
        s.step("favorite: wait until the book sees the hover", 60, mc -> {
            return Scenarios.panel().debugHoveredRecipe() >= 0;
        });
        s.run("favorite: key A", mc -> {
            BookPanel p = Scenarios.panel();
            int slot = Math.min(p.debugListSize(), p.debugPageSize()) - 1;
            fav[0] = item(p.debugDisplayedRecipe(p.debugPage() * p.debugPageSize() + slot));
            int a = GLFW.GLFW_KEY_A;
            BookController.onKey(mc.gui.screen(), a, GLFW.glfwGetKeyScancode(a), 0);
        });
        s.sleep(2);
        s.run("favorite: checks", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh(); // a config reload may have dropped the list since the last frame
            RecipeIndex idx = BookRuntime.index();
            int[] items = FavoriteManager.favoriteItems(idx);
            s.check(items.length == 1 && items[0] == fav[0], "key A makes the hovered entry's item a favorite");
            s.check((p.debugEntryFlags(0) & BookList.FLAG_FAVORITE) != 0 && item(p.debugEntryRecipe(0)) == fav[0],
                    "the favorite is listed first");
            s.check(placesOf(p, fav[0]).equals("0"), "its recipes are not listed a second time (" + placesOf(p, fav[0]) + ")");
            s.screenshot(mc, "favorite-star");
            int[] c = p.debugTabCenter(-2);
            s.check(c != null, "the tab strip starts with the favorites tab");
            if (c != null) {
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.sleep(2);
        s.run("favorite: favorites tab", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh();
            s.check(p.debugFavoritesTab() && p.debugListSize() == 1 && item(p.debugEntryRecipe(0)) == fav[0],
                    "the favorites tab lists only the favorite (" + p.debugListSize() + ")");
            s.screenshot(mc, "favorites-tab");
            // a creative tab without the item: the favorite is not on top there
            CreativeModeTab without = null;
            CreativeModeTab with = null;
            for (CreativeModeTab tab : CreativeTabFilter.tabs()) {
                boolean has = RecipeIndex.bit(CreativeTabFilter.items(tab), fav[0]);
                if (has && with == null) with = tab;
                if (!has && without == null) without = tab;
            }
            p.debugSelectTab(without);
            s.check(p.debugFavoriteCount() == 0, "a creative tab without the item has no favorite on top");
            if (with != null) {
                p.debugSelectTab(with);
                s.check(p.debugFavoriteCount() == 1 && item(p.debugEntryRecipe(0)) == fav[0],
                        "a creative tab with the item has it on top");
            }
            p.debugSelectTab(null);
            p.debugSearch("zzzz-nothing");
            s.check(p.debugFavoriteCount() == 0, "a search the favorite does not match hides it");
            p.debugSearch("");
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE);
        });
        s.sleep(2);
        s.run("favorite: middle click removes", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh();
            s.check(FavoriteManager.favoriteItems(BookRuntime.index()).length == 0, "a middle click removes the favorite");
            s.check(p.debugFavoriteCount() == 0, "and it is no longer on top");
            fav[0] = item(p.debugDisplayedRecipe(1));
            int[] c = p.debugCellCenter(1);
            DevTest.click(mc, c[0], c[1], com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE);
        });
        s.sleep(2);
        s.run("favorite: middle click adds", mc -> {
            int[] items = FavoriteManager.favoriteItems(BookRuntime.index());
            s.check(items.length == 1 && items[0] == fav[0], "a middle click adds a favorite");
            FavoriteManager.toggle(BookRuntime.index(), Scenarios.panel().debugEntryRecipe(0));
            FastCraftBookConfig.set(FastCraftBookConfig.FAVORITE_STAR, true);
        });
        s.sleep(3);
        s.run("favorite: star hover", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh();
            int[] c = p.debugCellCenter(2);
            DevTest.hover(mc, c[0], c[1]);
        });
        s.sleep(2);
        s.run("favorite: star click", mc -> {
            BookPanel p = Scenarios.panel();
            s.screenshot(mc, "favorite-star-button");
            fav[0] = item(p.debugDisplayedRecipe(2));
            int[] c = p.debugStarPoint(2);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(2);
        s.run("favorite: star checks", mc -> {
            int[] items = FavoriteManager.favoriteItems(BookRuntime.index());
            s.check(items.length == 1 && items[0] == fav[0], "with favoriteStar the star in the cell corner adds a favorite");
            if (items.length > 0) {
                FavoriteManager.toggle(BookRuntime.index(), Scenarios.panel().debugEntryRecipe(0));
            }
            FastCraftBookConfig.set(FastCraftBookConfig.FAVORITE_STAR, false);
            DevTest.hover(mc, -100, -100); // the hover is pinned: off the book again for the next tests
        });
        s.sleep(3);
        s.run("favorite: old pins", mc -> {
            // a pin of an earlier version ("category|recipe id") becomes a favorite of the recipe's item
            RecipeIndex idx = BookRuntime.index();
            int recipe = Scenarios.panel().debugEntryRecipe(0);
            String key = idx.recipeKey[recipe];
            var pins = org.overengineer.fastcraftbook.PersistentState.get().pins;
            pins.add(key);
            FavoriteManager.onIndexChanged();
            int[] items = FavoriteManager.favoriteItems(idx);
            s.check(key != null && items.length == 1 && items[0] == item(recipe) && !pins.contains(key),
                    "an old recipe pin becomes a favorite of its item (" + pins + ")");
            pins.clear();
            org.overengineer.fastcraftbook.PersistentState.save();
            FavoriteManager.onIndexChanged();
        });
    }
}
