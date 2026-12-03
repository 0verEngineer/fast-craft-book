package org.overengineer.fastcraftbook.viewer.emi;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.registry.EmiRecipeFiller;
import dev.emi.emi.runtime.EmiReloadManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.transfer.TransferService.Result;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;

import java.util.List;
import java.util.Set;

/**
 * EMI as recipe source and transfer/lookup target. Category handles are {@link EmiRecipeCategory}s,
 * recipe handles {@link EmiRecipe}s. Only loaded through {@link EmiIntegration}, i.e. when EMI is
 * present.
 *
 * <p>EMI has no public API to fill a recipe into a screen or to ask whether its reload is done;
 * {@code EmiRecipeFiller} (what EMI's own fill button calls) and {@code EmiReloadManager} are
 * used for that. If they change, transfers and readiness fail quietly (no handler, not ready).
 */
public final class EmiViewer implements RecipeViewer {
    public static final EmiViewer INSTANCE = new EmiViewer();
    private EmiViewer() {
    }

    @Override
    public String id() {
        return "emi";
    }

    @Override
    public String displayName() {
        return "EMI";
    }

    @Override
    public boolean isReady() {
        try {
            return EmiReloadManager.isLoaded() && Minecraft.getInstance().level != null;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public boolean announcesReadiness() {
        return false; // polled, see Viewers.tick
    }

    @Override
    public boolean recipesComplete() {
        // JEI/EMI Optimizations reloads EMI once JEI's deferred recipes are in
        return !org.overengineer.fastcraftbook.viewer.DeferredJeiRecipes.loading();
    }

    @Override
    public RecipeSnapshot snapshot(RegistryAccess access, boolean includeHidden, Set<String> mainThreadCategories) {
        return new EmiSnapshot(access);
    }

    // ---- categories

    @Override
    public Component categoryTitle(Object categoryHandle) {
        return categoryHandle instanceof EmiRecipeCategory c ? c.getName() : Component.empty();
    }

    @Override
    public ItemStack categoryCatalyst(Object categoryHandle) {
        if (!(categoryHandle instanceof EmiRecipeCategory c)) {
            return ItemStack.EMPTY;
        }
        for (EmiIngredient ws : EmiApi.getRecipeManager().getWorkstations(c)) {
            for (EmiStack st : ws.getEmiStacks()) {
                ItemStack is = st.getItemStack();
                if (!is.isEmpty()) {
                    return is;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean drawCategoryIcon(GuiGraphics g, Object categoryHandle, int x, int y) {
        if (categoryHandle instanceof EmiRecipeCategory c) {
            c.render(g, x, y, 0);
            return true;
        }
        return false;
    }

    // ---- recipes

    @Override
    public @Nullable RecipeHolder<?> vanillaRecipe(Object recipeHandle) {
        try {
            return recipeHandle instanceof EmiRecipe r ? r.getBackingRecipe() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public ItemStack resultStack(Object categoryHandle, Object recipeHandle) {
        if (recipeHandle instanceof EmiRecipe r) {
            for (EmiStack out : r.getOutputs()) {
                ItemStack is = out.getItemStack();
                if (!is.isEmpty()) {
                    return is;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    // ---- transfer

    private static @Nullable AbstractContainerScreen<?> screenOf(AbstractContainerMenu menu) {
        return Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> s && s.getMenu() == menu ? s : null;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public boolean hasTransferHandler(AbstractContainerMenu menu, Object categoryHandle) {
        AbstractContainerScreen screen = screenOf(menu);
        if (screen == null || !(categoryHandle instanceof EmiRecipeCategory c)) {
            return false;
        }
        try {
            List<EmiRecipeHandler> handlers = (List) EmiRecipeFiller.getAllHandlers(screen);
            if (handlers.isEmpty()) {
                return false;
            }
            List<EmiRecipe> recipes = EmiApi.getRecipeManager().getRecipes(c);
            for (int i : RecipeViewer.samplePositions(recipes.size())) {
                if (EmiRecipeFiller.getFirstValidHandler(recipes.get(i), screen) != null) {
                    return true;
                }
            }
        } catch (RuntimeException | LinkageError e) {
            if (Diagnostics.debug()) {
                Diagnostics.debug("EMI handler lookup failed", e);
            }
        }
        return false;
    }

    /** Through EMI's recipe handler for the screen, like EMI's own fill button (shift: as many as possible). */
    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Result transfer(AbstractContainerScreen<?> rawScreen, Object categoryHandle, Object recipeHandle, boolean max,
                           boolean doTransfer) {
        if (!(recipeHandle instanceof EmiRecipe recipe)) {
            return Result.NO_HANDLER;
        }
        AbstractContainerScreen screen = rawScreen;
        try {
            EmiRecipeHandler handler = EmiRecipeFiller.getFirstValidHandler(recipe, screen);
            if (handler == null) {
                return Result.NO_HANDLER;
            }
            int amount = max ? Integer.MAX_VALUE : 1;
            EmiCraftContext context = new EmiCraftContext(screen, handler.getInventory(screen), EmiCraftContext.Type.FILL_BUTTON,
                    EmiCraftContext.Destination.NONE, amount);
            if (!handler.canCraft(recipe, context)) {
                return Result.REFUSED;
            }
            if (doTransfer && !EmiRecipeFiller.performFill(recipe, screen, EmiCraftContext.Type.FILL_BUTTON,
                    EmiCraftContext.Destination.NONE, amount)) {
                return Result.REFUSED;
            }
            return Result.TRANSFERRED;
        } catch (RuntimeException | LinkageError e) {
            if (Diagnostics.debug()) {
                Diagnostics.debug("EMI transfer failed", e);
            }
            return Result.ERROR;
        }
    }

    // ---- lookups

    @Override
    public boolean showRecipe(RecipeIndex index, int recipe) {
        Object handle = index.recipeHandle[recipe];
        EmiRecipe r = handle instanceof EmiRecipe e ? e : null;
        if (r == null) {
            // the index comes from another viewer: find the recipe by its key "category|id"
            String key = index.recipeKey[recipe];
            int bar = key == null ? -1 : key.indexOf('|');
            ResourceLocation id = bar < 0 ? null : ResourceLocation.tryParse(key.substring(bar + 1));
            r = id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
        }
        if (r == null) {
            return false;
        }
        EmiApi.displayRecipe(r);
        return true;
    }

    @Override
    public boolean showUsages(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        EmiApi.displayUses(EmiStack.of(stack));
        return true;
    }

    @Override
    public @Nullable String searchText() {
        return EmiApi.getSearchText();
    }

    @Override
    public boolean searchFocused() {
        var field = dev.emi.emi.screen.EmiScreenManager.search;
        return field != null && field.isFocused();
    }

    @Override
    public void setSearchText(String text) {
        EmiApi.setSearchText(text);
    }
}
