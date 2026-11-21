package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.recipebook.PlaceRecipeHelper;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ghost recipe in the crafting grid (plan 7.6 autoFillGhostRecipe). Positions come from
 * vanilla's own {@link PlaceRecipeHelper} algorithm - no mixin into GhostRecipe
 * or the vanilla recipe book. Only for vanilla-style recipe-book menus (crafting, furnaces),
 * where the grid layout is known.
 */
public final class GhostRecipeFiller {
    private record Ghost(ItemStack[] items, int slot) {
    }

    private static final List<Ghost> ghosts = new ArrayList<>();
    private static @Nullable Object recipe;
    private static int menuId = -1;
    /** true: shown after a click on an uncraftable recipe, stays until the grid changes. */
    private static boolean sticky;

    private GhostRecipeFiller() {
    }

    public static void clear() {
        ghosts.clear();
        recipe = null;
        menuId = -1;
        sticky = false;
    }

    public static void clearHover() {
        if (!sticky) {
            clear();
        }
    }

    public static boolean show(AbstractContainerMenu menu, Object handle, boolean stick) {
        if (recipe == handle && menuId == menu.containerId) {
            sticky |= stick;
            return true;
        }
        if (!(handle instanceof RecipeHolder<?> holder)) {
            return false;
        }
        // the grid as vanilla's ServerPlaceRecipe sees it
        int width;
        int height;
        List<Slot> grid;
        if (menu instanceof AbstractCraftingMenu crafting) {
            width = crafting.getGridWidth();
            height = crafting.getGridHeight();
            grid = crafting.getInputGridSlots();
        } else if (menu instanceof AbstractFurnaceMenu) {
            width = 1;
            height = 1;
            grid = List.of(menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT));
        } else {
            return false;
        }
        ghosts.clear();
        try {
            var placement = holder.value().placementInfo();
            List<Ingredient> ingredients = placement.ingredients();
            PlaceRecipeHelper.placeRecipe(width, height, holder.value(), placement.slotsToIngredientIndex(),
                    (Integer ingredient, int gridIndex, int x, int y) -> {
                        if (ingredient >= 0 && ingredient < ingredients.size() && gridIndex < grid.size()) {
                            ItemStack[] items = ingredients.get(ingredient).items().map(ItemStack::new)
                                    .toArray(ItemStack[]::new);
                            ghosts.add(new Ghost(items, grid.get(gridIndex).index));
                        }
                    });
        } catch (RuntimeException e) {
            ghosts.clear();
            return false;
        }
        recipe = handle;
        menuId = menu.containerId;
        sticky = stick;
        return true;
    }

    public static void render(GuiGraphicsExtractor g, AbstractContainerScreen<?> screen, int step) {
        if (ghosts.isEmpty()) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu.containerId != menuId) {
            clear();
            return;
        }
        if (sticky) {
            // a sticky ghost disappears once the player puts something into the grid
            for (Ghost gh : ghosts) {
                if (menu.slots.get(gh.slot()).hasItem()) {
                    clear();
                    return;
                }
            }
        }
        int left = org.overengineer.fastcraftbook.platform.Platform.get().guiLeft(screen);
        int top = org.overengineer.fastcraftbook.platform.Platform.get().guiTop(screen);
        for (Ghost gh : ghosts) {
            Slot slot = menu.slots.get(gh.slot());
            if (slot.hasItem()) {
                continue;
            }
            ItemStack[] items = gh.items();
            if (items.length == 0) {
                continue;
            }
            ItemStack stack = items[CycleLock.pick(step, items.length)];
            int x = left + slot.x;
            int y = top + slot.y;
            g.fill(x, y, x + 16, y + 16, 0x30FF0000);
            g.fakeItem(stack, x, y);
            g.fill(x, y, x + 16, y + 16, 0x808B8B8B); // drawn after the item, so it lies above it
        }
    }
}
