package org.overengineer.fastcraftbook.viewer.rei;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.transfer.TransferHandler;
import me.shedaniel.rei.api.client.registry.transfer.TransferHandlerRegistry;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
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
 * REI as recipe source and transfer/lookup target. Category handles are REI's
 * {@link CategoryRegistry.CategoryConfiguration}s, recipe handles {@link Display}s. Only loaded
 * through {@link ReiIntegration}, i.e. when REI is present.
 */
public final class ReiViewer implements RecipeViewer {
    public static final ReiViewer INSTANCE = new ReiViewer();
    private ReiViewer() {
    }

    @Override
    public String id() {
        return "rei";
    }

    @Override
    public String displayName() {
        return "REI";
    }

    // REI 21 fills its displays in steps (its client plugins, then the displays the server syncs)
    // without a reload in between: ready only once the count has stood still for a while
    private static final long SETTLE_NANOS = 1_000_000_000L;
    private int lastDisplayCount = -1;
    private long lastDisplayChange;

    @Override
    public boolean isReady() {
        try {
            if (Minecraft.getInstance().level == null || PluginManager.areAnyReloading()
                    || CategoryRegistry.getInstance().size() == 0) {
                lastDisplayCount = -1;
                return false;
            }
            int count = DisplayRegistry.getInstance().size();
            long now = System.nanoTime();
            if (count != lastDisplayCount) {
                lastDisplayCount = count;
                lastDisplayChange = now;
            }
            return count > 0 && now - lastDisplayChange >= SETTLE_NANOS;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public boolean announcesReadiness() {
        return false; // polled, see Viewers.tick
    }

    @Override
    public RecipeSnapshot snapshot(RegistryAccess access, boolean includeHidden, Set<String> mainThreadCategories) {
        return new ReiSnapshot(access, includeHidden);
    }

    // ---- categories

    @Override
    public Component categoryTitle(Object categoryHandle) {
        return categoryHandle instanceof CategoryRegistry.CategoryConfiguration<?> c ? c.getCategory().getTitle()
                : Component.empty();
    }

    @Override
    public ItemStack categoryCatalyst(Object categoryHandle) {
        if (categoryHandle instanceof CategoryRegistry.CategoryConfiguration<?> c) {
            return ReiRecipeExtractor.firstItem(c.getWorkstations());
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean drawCategoryIcon(GuiGraphicsExtractor g, Object categoryHandle, int x, int y) {
        if (categoryHandle instanceof CategoryRegistry.CategoryConfiguration<?> c) {
            c.getCategory().getIcon().render(me.shedaniel.rei.api.client.gui.compat.GuiGraphics.of(g), new Rectangle(x, y, 16, 16), 0, 0, 0);
            return true;
        }
        return false;
    }

    // ---- recipes

    @Override
    public @Nullable RecipeHolder<?> vanillaRecipe(Object recipeHandle) {
        if (!(recipeHandle instanceof Display d)) {
            return null;
        }
        try {
            return ReiRecipeExtractor.backing(d, DisplayRegistry.getInstance().getDisplayOrigin(d));
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public ItemStack resultStack(Object categoryHandle, Object recipeHandle) {
        return recipeHandle instanceof Display d ? ReiRecipeExtractor.firstItem(d.getOutputEntries()) : ItemStack.EMPTY;
    }

    // ---- transfer

    private static @Nullable AbstractContainerScreen<?> screenOf(AbstractContainerMenu menu) {
        return Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> s && s.getMenu() == menu ? s : null;
    }

    @Override
    public boolean hasTransferHandler(AbstractContainerMenu menu, Object categoryHandle) {
        AbstractContainerScreen<?> screen = screenOf(menu);
        if (screen == null || !(categoryHandle instanceof CategoryRegistry.CategoryConfiguration<?> c)) {
            return false;
        }
        try {
            List<? extends Display> displays = DisplayRegistry.getInstance().get(c.getCategoryIdentifier());
            for (int i : RecipeViewer.samplePositions(displays.size())) {
                if (applicable(screen, displays.get(i)) != null) {
                    return true;
                }
            }
        } catch (RuntimeException | LinkageError e) {
            if (Diagnostics.debug()) {
                Diagnostics.debug("REI handler lookup failed", e);
            }
        }
        return false;
    }

    /** The first handler (REI's registry is ordered by priority) that applies to this display here. */
    private static @Nullable TransferHandler applicable(AbstractContainerScreen<?> screen, Display display) {
        TransferHandler.Context check = TransferHandler.Context.create(false, false, screen, display);
        for (TransferHandler handler : TransferHandlerRegistry.getInstance()) {
            try {
                if (handler.checkApplicable(check).isApplicable() && handler.handle(check).isApplicable()) {
                    return handler;
                }
            } catch (RuntimeException e) {
                // a broken handler must not hide the others
            }
        }
        return null;
    }

    /** Through REI's transfer handlers, like REI's "+" button (shift: as many as possible). */
    @Override
    public Result transfer(AbstractContainerScreen<?> screen, Object categoryHandle, Object recipeHandle, boolean max,
                           boolean doTransfer) {
        if (!(recipeHandle instanceof Display display)) {
            return Result.NO_HANDLER;
        }
        try {
            TransferHandler.Context check = TransferHandler.Context.create(false, max, screen, display);
            for (TransferHandler handler : TransferHandlerRegistry.getInstance()) {
                if (!handler.checkApplicable(check).isApplicable()) {
                    continue;
                }
                TransferHandler.Result r = handler.handle(check);
                if (!r.isApplicable()) {
                    continue;
                }
                if (!r.isSuccessful()) {
                    return Result.REFUSED;
                }
                if (doTransfer) {
                    TransferHandler.Result done = handler.handle(TransferHandler.Context.create(true, max, screen, display));
                    if (!done.isSuccessful()) {
                        return Result.REFUSED;
                    }
                    if (done.isReturningToScreen() && Minecraft.getInstance().gui.screen() != screen) {
                        Minecraft.getInstance().gui.setScreen(screen);
                    }
                }
                return Result.TRANSFERRED;
            }
            return Result.NO_HANDLER;
        } catch (RuntimeException | LinkageError e) {
            if (Diagnostics.debug()) {
                Diagnostics.debug("REI transfer failed", e);
            }
            return Result.ERROR;
        }
    }

    // ---- lookups

    /** REI opens views by stack, not by display: the result's recipes, in the recipe's category first. */
    @Override
    public boolean showRecipe(RecipeIndex index, int recipe) {
        Object handle = index.recipeHandle[recipe];
        Object category = index.categoryHandle[index.recipeCategoryId[recipe]];
        ItemStack result = handle instanceof Display d ? ReiRecipeExtractor.firstItem(d.getOutputEntries()) : ItemStack.EMPTY;
        if (result.isEmpty() && index.recipeResultItem[recipe] >= 0) {
            result = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(index.recipeResultItem[recipe]));
        }
        if (result.isEmpty()) {
            return false;
        }
        ViewSearchBuilder b = ViewSearchBuilder.builder().addRecipesFor(EntryStacks.of(result));
        if (category instanceof CategoryRegistry.CategoryConfiguration<?> c) {
            b.setPreferredOpenedCategory(c.getCategoryIdentifier());
        }
        return b.open();
    }

    @Override
    public boolean showUsages(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return ViewSearchBuilder.builder().addUsagesFor(EntryStacks.of(stack)).open();
    }

    @Override
    public @Nullable String searchText() {
        var field = me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
        return field == null ? null : field.getText();
    }

    @Override
    public boolean searchFocused() {
        var field = me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
        return field != null && field.isFocused();
    }

    @Override
    public void blurSearch() {
        var field = me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
        if (field != null) {
            field.setFocused(false);
        }
    }

    @Override
    public boolean focusSearch() {
        var field = me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
        if (field == null) {
            return false;
        }
        field.setFocused(true);
        return true;
    }

    @Override
    public void setSearchText(String text) {
        var field = me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
        if (field != null) {
            field.setText(text);
        }
    }

}
