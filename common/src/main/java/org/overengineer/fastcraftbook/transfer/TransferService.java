package org.overengineer.fastcraftbook.transfer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import org.overengineer.fastcraftbook.feature.VanillaRecipeBook;

import java.util.List;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;

/**
 * Moves the ingredients of a recipe into the open station (plan 6.3).
 *
 * <p>Primary path: the transfer handler of the recipe viewer the index was read from (JEI: the
 * handler registered for this menu and category, which covers every mod GUI with JEI
 * integration, including the AE2 terminal and the brewing stand). Fallbacks without a usable
 * handler: simulated clicks for the brewing stand and the smithing table ({@link ClickTransfer})
 * and the vanilla place-recipe packet for recipe-book menus; both work client-only.
 */
public final class TransferService {
    public enum Result {
        TRANSFERRED,
        /** The handler refused: ingredients missing or not enough space. */
        REFUSED,
        NO_HANDLER,
        ERROR
    }

    private TransferService() {
    }

    public static boolean hasHandler(AbstractContainerMenu menu, int category) {
        RecipeViewer viewer = BookRuntime.viewer();
        RecipeIndex idx = BookRuntime.index();
        if (viewer == null || idx == null || idx.categoryHandle[category] == null) {
            return false;
        }
        return viewer.hasTransferHandler(menu, idx.categoryHandle[category])
                || ClickTransfer.supports(menu, idx.categoryUid[category]);
    }

    /**
     * @param max        transfer as many sets as possible (shift)
     * @param doTransfer false = only check whether the transfer would be accepted
     */
    public static Result transfer(AbstractContainerScreen<?> screen, int recipe, boolean max, boolean doTransfer) {
        if (!doTransfer || !Diagnostics.debug()) {
            return attempt(screen, recipe, max, doTransfer);
        }
        Result r = attempt(screen, recipe, max, true);
        RecipeIndex idx = BookRuntime.index();
        String key = idx == null || recipe < 0 || recipe >= idx.recipeCount ? String.valueOf(recipe) : idx.recipeKey[recipe];
        RecipeViewer viewer = BookRuntime.viewer();
        if (r != Result.TRANSFERRED) {
            // aborts are rare (the book only offers what it found craftable), so each one is a line
            Diagnostics.debug("transfer of {} into {} {}: {} (viewer {}, max={})", key, screen.getClass().getSimpleName(),
                    r == Result.REFUSED ? "refused" : "failed", r, viewer == null ? "none" : viewer.id(), max);
        } else if (Diagnostics.trace()) {
            Diagnostics.traceThrottled("transfer " + key, "transfer of {} into {}: {} (viewer {}, max={})", key,
                    screen.getClass().getSimpleName(), r, viewer == null ? "none" : viewer.id(), max);
        }
        return r;
    }

    private static Result attempt(AbstractContainerScreen<?> screen, int recipe, boolean max, boolean doTransfer) {
        RecipeViewer viewer = BookRuntime.viewer();
        RecipeIndex idx = BookRuntime.index();
        Minecraft mc = Minecraft.getInstance();
        if (viewer == null || idx == null || mc.player == null || mc.gameMode == null) {
            return Result.ERROR;
        }
        Object handle = idx.recipeHandle[recipe];
        Object cat = idx.categoryHandle[idx.recipeCategoryId[recipe]];
        AbstractContainerMenu menu = screen.getMenu();
        if (ClickTransfer.prefers(menu, idx.categoryUid[idx.recipeCategoryId[recipe]])) {
            return ClickTransfer.transfer(menu, idx, recipe, max, doTransfer);
        }
        if (doTransfer && cat != null) {
            org.overengineer.fastcraftbook.compat.StorageNetworks.prepareTransfer(menu);
        }
        Result r = cat == null ? Result.NO_HANDLER : viewer.transfer(screen, cat, handle, max, doTransfer);
        if (r != Result.NO_HANDLER) {
            return r;
        }
        if (ClickTransfer.supports(menu, idx.categoryUid[idx.recipeCategoryId[recipe]])) {
            return ClickTransfer.transfer(menu, idx, recipe, max, doTransfer);
        }
        RecipeHolder<?> holder = handle == null ? null : viewer.vanillaRecipe(handle);
        // vanilla's own placement needs the recipe's display id, known only in singleplayer (VanillaRecipeBook)
        var displayIds = menu instanceof RecipeBookMenu && holder != null ? VanillaRecipeBook.displayIds(holder) : List.<RecipeDisplayId>of();
        if (!displayIds.isEmpty()) {
            if (doTransfer) {
                mc.gameMode.handlePlaceRecipe(menu.containerId, displayIds.getFirst(), max);
            }
            return Result.TRANSFERRED;
        }
        return Result.NO_HANDLER;
    }
}
