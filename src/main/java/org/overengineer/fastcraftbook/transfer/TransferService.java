package org.overengineer.fastcraftbook.transfer;

import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Optional;

/**
 * Moves the ingredients of a recipe into the open station (plan 6.3).
 *
 * <p>Primary path: the JEI transfer handler registered for this menu and category, called with
 * our own transfer context (V2). This covers every mod GUI with JEI integration, including the
 * AE2 terminal and the brewing stand. Fallback for vanilla recipe-book menus without a usable
 * handler: the vanilla place-recipe packet, which works client-only.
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
        IJeiRuntime jei = BookRuntime.jei();
        RecipeIndex idx = BookRuntime.index();
        if (jei == null || idx == null || !(idx.categoryHandle[category] instanceof IRecipeCategory<?> cat)) {
            return false;
        }
        try {
            return jei.getRecipeTransferManager().getRecipeTransferHandler(menu, cat).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * @param max        transfer as many sets as possible (shift)
     * @param doTransfer false = only check whether the transfer would be accepted
     */
    public static Result transfer(AbstractContainerScreen<?> screen, int recipe, boolean max, boolean doTransfer) {
        IJeiRuntime jei = BookRuntime.jei();
        RecipeIndex idx = BookRuntime.index();
        Minecraft mc = Minecraft.getInstance();
        if (jei == null || idx == null || mc.player == null || mc.gameMode == null) {
            return Result.ERROR;
        }
        Object handle = idx.recipeHandle[recipe];
        Object cat = idx.categoryHandle[idx.recipeCategoryId[recipe]];
        AbstractContainerMenu menu = screen.getMenu();
        Result r = Result.NO_HANDLER;
        if (cat instanceof IRecipeCategory<?> category) {
            r = viaJei(jei, screen, category, handle, max, doTransfer);
            if (r == Result.TRANSFERRED || r == Result.ERROR) {
                return r;
            }
        }
        if (menu instanceof BrewingStandMenu brewing && handle instanceof IJeiBrewingRecipe brewingRecipe) {
            // JEI wants all three bottles; brewing works with one
            if (!doTransfer) {
                return Result.TRANSFERRED;
            }
            return BrewingTransfer.transfer(brewing, brewingRecipe) ? Result.TRANSFERRED : Result.REFUSED;
        }
        if (r == Result.REFUSED) {
            return r;
        }
        if (menu instanceof RecipeBookMenu<?, ?> && handle instanceof RecipeHolder<?> holder) {
            if (doTransfer) {
                mc.gameMode.handlePlaceRecipe(menu.containerId, holder, max);
            }
            return Result.TRANSFERRED;
        }
        return Result.NO_HANDLER;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <C extends AbstractContainerMenu, R> Result viaJei(IJeiRuntime jei, AbstractContainerScreen<?> rawScreen,
                                                                     IRecipeCategory<R> category, Object rawRecipe,
                                                                     boolean max, boolean doTransfer) {
        AbstractContainerScreen<C> screen = (AbstractContainerScreen<C>) rawScreen;
        C menu = screen.getMenu();
        R recipe = (R) rawRecipe;
        Optional<IRecipeTransferHandler<C, R>> handler;
        try {
            handler = jei.getRecipeTransferManager().getRecipeTransferHandler(menu, category);
        } catch (RuntimeException e) {
            return Result.NO_HANDLER;
        }
        if (handler.isEmpty()) {
            return Result.NO_HANDLER;
        }
        try {
            Optional<IRecipeLayoutDrawable<R>> layout = jei.getRecipeManager().createRecipeLayoutDrawable(category, recipe,
                    jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup());
            if (layout.isEmpty()) {
                return Result.ERROR;
            }
            FcbTransferContext<R, C> context = new FcbTransferContext<>(recipe, category.getRecipeType(), screen,
                    layout.get().getRecipeSlotsView(), Minecraft.getInstance().player, max, result -> {
            });
            IRecipeTransferError check = handler.get().transferRecipe(context, false);
            if (check != null && !check.getType().allowsTransfer) {
                return Result.REFUSED;
            }
            if (doTransfer) {
                IRecipeTransferError error = handler.get().transferRecipe(context, true);
                if (error != null && !error.getType().allowsTransfer) {
                    return Result.REFUSED;
                }
            }
            return Result.TRANSFERRED;
        } catch (RuntimeException e) {
            if (Diagnostics.ENABLED) {
                Diagnostics.LOG.warn("[diag] transfer handler {} failed", handler.get().getClass().getName(), e);
            }
            return Result.ERROR;
        }
    }

    /** The JEI category object of a recipe, if any. */
    public static @Nullable IRecipeCategory<?> category(RecipeIndex idx, int recipe) {
        return idx.categoryHandle[idx.recipeCategoryId[recipe]] instanceof IRecipeCategory<?> c ? c : null;
    }
}
