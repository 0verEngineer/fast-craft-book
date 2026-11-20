package org.overengineer.fastcraftbook.viewer.jei;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.transfer.ClickTransfer;
import org.overengineer.fastcraftbook.transfer.TransferService.Result;
import org.overengineer.fastcraftbook.viewer.RecipeSnapshot;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * JEI as recipe source and transfer/lookup target. Category handles are {@link IRecipeCategory}s,
 * recipe handles JEI's recipe objects. Only loaded through {@link JeiIntegration}, i.e. when JEI
 * is present.
 */
public final class JeiViewer implements RecipeViewer {
    public static final JeiViewer INSTANCE = new JeiViewer();

    private volatile @Nullable IJeiRuntime runtime;

    private JeiViewer() {
    }

    /** The JEI runtime while it is up (also used by the in-game test). */
    public static @Nullable IJeiRuntime runtime() {
        return INSTANCE.runtime;
    }

    void setRuntime(@Nullable IJeiRuntime runtime) {
        this.runtime = runtime;
    }

    @Override
    public String id() {
        return "jei";
    }

    @Override
    public String displayName() {
        return "JEI";
    }

    @Override
    public boolean isReady() {
        return runtime != null;
    }

    @Override
    public boolean recipesComplete() {
        return !JeiDeferredRecipes.loading();
    }

    /** In-game test: report recipes as still coming in (like JEI/EMI Optimizations) until released. */
    public static void debugHoldRecipes(boolean hold) {
        JeiDeferredRecipes.debugHold = hold;
    }

    @Override
    public RecipeSnapshot snapshot(RegistryAccess access, boolean includeHidden, Set<String> mainThreadCategories) {
        IJeiRuntime jei = runtime;
        if (jei == null) {
            throw new IllegalStateException("JEI runtime not available");
        }
        JeiRecipeExtractor extractor = new JeiRecipeExtractor(jei.getRecipeManager(),
                jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup(), access, includeHidden, mainThreadCategories);
        return new JeiSnapshot(extractor, access);
    }

    // ---- categories

    @Override
    public Component categoryTitle(Object categoryHandle) {
        return categoryHandle instanceof IRecipeCategory<?> c ? c.getTitle() : Component.empty();
    }

    @Override
    public ItemStack categoryCatalyst(Object categoryHandle) {
        IJeiRuntime jei = runtime;
        if (jei == null || !(categoryHandle instanceof IRecipeCategory<?> c)) {
            return ItemStack.EMPTY;
        }
        return jei.getRecipeManager().createRecipeCatalystLookup(c.getRecipeType()).getItemStack().findFirst()
                .orElse(ItemStack.EMPTY);
    }

    @Override
    public boolean drawCategoryIcon(GuiGraphics g, Object categoryHandle, int x, int y) {
        if (categoryHandle instanceof IRecipeCategory<?> c && c.getIcon() != null) {
            c.getIcon().draw(g, x, y);
            return true;
        }
        return false;
    }

    // ---- recipes

    @Override
    public @Nullable Recipe<?> vanillaRecipe(Object recipeHandle) {
        return recipeHandle instanceof Recipe<?> h ? h : null;
    }

    @Override
    public ItemStack resultStack(Object categoryHandle, Object recipeHandle) {
        return firstOutput(categoryHandle, recipeHandle);
    }

    @SuppressWarnings("unchecked")
    private <T> ItemStack firstOutput(Object categoryHandle, Object recipeHandle) {
        IJeiRuntime jei = runtime;
        if (jei == null || !(categoryHandle instanceof IRecipeCategory<?> cat)) {
            return ItemStack.EMPTY;
        }
        // through the layout: getRecipeIngredients only exists in later JEI 15 versions than ATM9's 15.20
        try {
            return jei.getRecipeManager()
                    .createRecipeLayoutDrawable((IRecipeCategory<T>) cat, (T) recipeHandle,
                            jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup())
                    .map(layout -> layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.OUTPUT).stream()
                            .flatMap(slot -> slot.getItemStacks())
                            .filter(s -> !s.isEmpty())
                            .findFirst().orElse(ItemStack.EMPTY))
                    .orElse(ItemStack.EMPTY);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    // ---- transfer

    @Override
    public boolean hasTransferHandler(AbstractContainerMenu menu, Object categoryHandle) {
        IJeiRuntime jei = runtime;
        if (jei == null || !(categoryHandle instanceof IRecipeCategory<?> cat)) {
            return false;
        }
        try {
            return jei.getRecipeTransferManager().getRecipeTransferHandler(menu, cat).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The JEI transfer handler registered for this menu and category, called with our own
     * transfer context (V2). This covers every mod GUI with JEI integration, including the AE2
     * terminal. The brewing stand gets a special path: JEI wants all three bottles.
     */
    @Override
    public Result transfer(AbstractContainerScreen<?> screen, Object categoryHandle, Object recipeHandle, boolean max,
                           boolean doTransfer) {
        IJeiRuntime jei = runtime;
        if (jei == null) {
            return Result.ERROR;
        }
        Result r = Result.NO_HANDLER;
        if (categoryHandle instanceof IRecipeCategory<?> category) {
            r = viaJei(jei, screen, category, recipeHandle, max, doTransfer);
            if (r == Result.TRANSFERRED || r == Result.ERROR) {
                return r;
            }
        }
        if (screen.getMenu() instanceof BrewingStandMenu brewing && recipeHandle instanceof IJeiBrewingRecipe brewingRecipe) {
            // JEI wants all three bottles; brewing works with one
            if (!doTransfer) {
                return Result.TRANSFERRED;
            }
            return ClickTransfer.brew(brewing, s -> matches(s, brewingRecipe.getIngredients()),
                    s -> matches(s, brewingRecipe.getPotionInputs())) ? Result.TRANSFERRED : Result.REFUSED;
        }
        return r;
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
            // JEI 15: the six-argument method is the one every handler implements (the context variant
            // came with 15.57 and delegates to it; packs like ATM9 run older JEI 15 versions)
            var slots = layout.get().getRecipeSlotsView();
            var player = Minecraft.getInstance().player;
            IRecipeTransferError check = handler.get().transferRecipe(menu, recipe, slots, player, max, false);
            if (check != null && !check.getType().allowsTransfer) {
                return Result.REFUSED;
            }
            if (doTransfer) {
                IRecipeTransferError error = handler.get().transferRecipe(menu, recipe, slots, player, max, true);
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

    private static boolean matches(ItemStack stack, List<ItemStack> wanted) {
        for (ItemStack w : wanted) {
            if (org.overengineer.fastcraftbook.viewer.ItemStacks.sameItemSameTag(stack, w)) {
                return true;
            }
        }
        return false;
    }

    // ---- lookups

    @Override
    public boolean showRecipe(RecipeIndex index, int recipe) {
        return show(index, recipe);
    }

    @SuppressWarnings("unchecked")
    private <T> boolean show(RecipeIndex index, int recipe) {
        IJeiRuntime jei = runtime;
        if (jei == null) {
            return false;
        }
        Object handle = index.recipeHandle[recipe];
        IRecipeCategory<T> category;
        if (index.categoryHandle[index.recipeCategoryId[recipe]] instanceof IRecipeCategory<?> cat) {
            category = (IRecipeCategory<T>) cat;
        } else {
            // the index comes from another viewer: find the recipe by its key "category|id"
            String key = index.recipeKey[recipe];
            int bar = key == null ? -1 : key.indexOf('|');
            if (bar < 0) {
                return false;
            }
            IRecipeManager rm = jei.getRecipeManager();
            Optional<RecipeType<?>> type = rm.getRecipeType(new ResourceLocation(key.substring(0, bar)));
            if (type.isEmpty()) {
                return false;
            }
            category = (IRecipeCategory<T>) rm.getRecipeCategory(type.get());
            ResourceLocation id = ResourceLocation.tryParse(key.substring(bar + 1));
            IRecipeCategory<T> c = category;
            handle = rm.createRecipeLookup(c.getRecipeType()).includeHidden().get()
                    .filter(r -> id != null && id.equals(safeName(c, r)))
                    .findFirst().orElse(null);
            if (handle == null) {
                return false;
            }
        }
        jei.getRecipesGui().showRecipes(category, List.of((T) handle), List.of());
        return true;
    }

    private static <T> @Nullable ResourceLocation safeName(IRecipeCategory<T> category, T recipe) {
        try {
            return category.getRegistryName(recipe);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public boolean showUsages(ItemStack stack) {
        IJeiRuntime jei = runtime;
        if (jei == null || stack.isEmpty()) {
            return false;
        }
        jei.getRecipesGui().show(jei.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, stack));
        return true;
    }

    @Override
    public @Nullable String searchText() {
        IJeiRuntime jei = runtime;
        return jei == null ? null : jei.getIngredientFilter().getFilterText();
    }

    @Override
    public void setSearchText(String text) {
        IJeiRuntime jei = runtime;
        if (jei != null) {
            jei.getIngredientFilter().setFilterText(text);
        }
    }
}
