package org.overengineer.fastcraftbook.viewer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.transfer.TransferService;

import java.util.Set;

/**
 * A recipe viewer mod (JEI, later EMI and REI) as a source of recipes and as the target of
 * transfers and lookups. Implementations live in their own package and are only created when
 * their mod is loaded; nothing outside that package references the mod's classes.
 *
 * <p>An index is built from exactly one viewer (the source, {@link Viewers#source()}). Its
 * {@code categoryHandle} and {@code recipeHandle} entries are that viewer's own objects and are
 * only ever passed back to it.
 */
public interface RecipeViewer {
    /** Short stable id ("jei"), part of the cache key and the config value. */
    String id();

    /** Name for log lines ("JEI"). */
    String displayName();

    /** True while the viewer's runtime is up and its recipe lists can be read. */
    boolean isReady();

    /**
     * True if the backend reports readiness changes itself ({@code BookRuntime.onViewerAvailable}
     * and {@code onViewerUnavailable}, like JEI's runtime callbacks); false to have
     * {@link Viewers#tick} poll {@link #isReady()} once per client tick.
     */
    default boolean announcesReadiness() {
        return true;
    }

    /**
     * False while the viewer is ready but still adding recipes in the background (JEI with "JEI/EMI
     * Optimizations", which publishes JEI's runtime before slow plugins' recipes are in). The index
     * waits for true; polled once per client tick while it waits.
     */
    default boolean recipesComplete() {
        return true;
    }

    /**
     * Client thread: a cheap snapshot of all categories and recipes (no per-recipe work), from
     * which an index is built in the background.
     */
    RecipeSnapshot snapshot(RegistryAccess access, boolean includeHidden, Set<String> mainThreadCategories);

    // ---- categories

    Component categoryTitle(Object categoryHandle);

    /** The first catalyst (workstation) of a category, or empty. */
    ItemStack categoryCatalyst(Object categoryHandle);

    /** Draws the category's own icon at 16x16; false if it has none. */
    boolean drawCategoryIcon(GuiGraphicsExtractor g, Object categoryHandle, int x, int y);

    // ---- recipes

    /** The vanilla recipe behind a recipe handle, if it is one (place-recipe packet, results). */
    @Nullable RecipeHolder<?> vanillaRecipe(Object recipeHandle);

    /** The first output stack of a recipe as the viewer shows it, or empty. */
    ItemStack resultStack(Object categoryHandle, Object recipeHandle);

    // ---- transfer

    /** True if the viewer can move a recipe of this category into the menu (defines stations). */
    boolean hasTransferHandler(AbstractContainerMenu menu, Object categoryHandle);

    /**
     * Moves a recipe's ingredients into the open screen through the viewer's transfer handler.
     * {@link TransferService.Result#NO_HANDLER} lets the caller try its generic fallbacks.
     */
    TransferService.Result transfer(AbstractContainerScreen<?> screen, Object categoryHandle, Object recipeHandle,
                                    boolean max, boolean doTransfer);

    /**
     * Positions to ask a per-recipe handler about when deciding whether a category belongs to a
     * station: the first few and the rest spread over the whole list (the first recipes of a big
     * category can all be special ones a handler refuses).
     */
    static int[] samplePositions(int size) {
        int first = Math.min(size, 16);
        int spread = Math.min(Math.max(0, size - first), 48);
        int[] out = new int[first + spread];
        for (int i = 0; i < first; i++) {
            out[i] = i;
        }
        for (int k = 0; k < spread; k++) {
            out[first + k] = first + (int) ((long) (size - first) * k / spread);
        }
        return out;
    }

    // ---- lookups

    /**
     * Opens the viewer on one recipe of the index. The index may come from another viewer: then
     * the recipe is found by its key ({@code RecipeIndex.recipeKey}), or the call returns false.
     */
    boolean showRecipe(RecipeIndex index, int recipe);

    /** Opens the viewer on the usages of a stack. */
    boolean showUsages(ItemStack stack);

    // ---- search field (option syncViewerSearch)

    /** The text of the viewer's own search field, or null if it has none or it cannot be read. */
    default @Nullable String searchText() {
        return null;
    }

    /** Sets the viewer's own search field. */
    default void setSearchText(String text) {
    }

    /** Whether the viewer's own search field has the keyboard focus (false if it has none or it cannot be read). */
    default boolean searchFocused() {
        return false;
    }

    /**
     * Gives the viewer's search field the focus, if the viewer has an API for it (REI; JEI and EMI have none: they focus
     * their field on their own key, which the book lets through, see {@code searchFocus}). True if it was done.
     */
    default boolean focusSearch() {
        return false;
    }

    /** Takes the focus from the viewer's search field again (REI); the counterpart of {@link #focusSearch}. */
    default void blurSearch() {
    }
}
