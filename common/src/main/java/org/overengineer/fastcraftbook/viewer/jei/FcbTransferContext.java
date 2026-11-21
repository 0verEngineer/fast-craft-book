package org.overengineer.fastcraftbook.viewer.jei;

import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferContext;
import mezz.jei.api.recipe.transfer.RecipeTransferResult;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

import java.util.function.Consumer;

/**
 * Our own {@link IRecipeTransferContext} (phase 0, V2).
 *
 * <p>The interface is marked {@code @ApiStatus.NonExtendable}, which is a static-analysis hint;
 * JEI's own {@code RecipeTransferService} builds exactly this kind of value object. We do the
 * same so that handlers implementing only the 19.52+ context method keep working.
 */
final class FcbTransferContext<R, C extends AbstractContainerMenu> implements IRecipeTransferContext<R, C> {
    private static int nextId = 1_000_000;

    private final int id = nextId++;
    private final R recipe;
    private final IRecipeType<R> type;
    private final AbstractContainerScreen<C> screen;
    private final IRecipeSlotsView slots;
    private final Player player;
    private final boolean max;
    private final Consumer<RecipeTransferResult> onComplete;

    FcbTransferContext(R recipe, IRecipeType<R> type, AbstractContainerScreen<C> screen, IRecipeSlotsView slots, Player player,
                       boolean max, Consumer<RecipeTransferResult> onComplete) {
        this.recipe = recipe;
        this.type = type;
        this.screen = screen;
        this.slots = slots;
        this.player = player;
        this.max = max;
        this.onComplete = onComplete;
    }

    @Override
    public int getTransferId() {
        return id;
    }

    @Override
    public void completeRecipeTransfer(RecipeTransferResult result) {
        onComplete.accept(result);
    }

    @Override
    public R getRecipe() {
        return recipe;
    }

    @Override
    public IRecipeType<R> getRecipeType() {
        return type;
    }

    @Override
    public C getContainer() {
        return screen.getMenu();
    }

    @Override
    public AbstractContainerScreen<C> getScreen() {
        return screen;
    }

    @Override
    public IRecipeSlotsView getRecipeSlots() {
        return slots;
    }

    @Override
    public Player getPlayer() {
        return player;
    }

    @Override
    public boolean isMaxTransfer() {
        return max;
    }
}
