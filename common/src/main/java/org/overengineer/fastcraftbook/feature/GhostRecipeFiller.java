package org.overengineer.fastcraftbook.feature;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.recipebook.PlaceRecipe;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ghost recipe in the crafting grid (plan 7.6 autoFillGhostRecipe). Positions come from
 * vanilla's own {@link PlaceRecipe} algorithm, which we implement - no mixin into GhostRecipe
 * or the vanilla recipe book. Only for vanilla-style recipe-book menus (crafting, furnaces),
 * where the grid layout is known.
 */
public final class GhostRecipeFiller {
    private record Ghost(Ingredient ingredient, int slot) {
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
        if (!(menu instanceof RecipeBookMenu<?> book) || !(handle instanceof Recipe<?> holder)) {
            return false;
        }
        ghosts.clear();
        try {
            new PlaceRecipe<Ingredient>() {
                @Override
                public void addItemToSlot(java.util.Iterator<Ingredient> items, int slot, int maxAmount, int y, int x) {
                    Ingredient item = items.next();
                    if (!item.isEmpty() && slot >= 0 && slot < menu.slots.size()) {
                        ghosts.add(new Ghost(item, slot));
                    }
                }
            }.placeRecipe(book.getGridWidth(), book.getGridHeight(), book.getResultSlotIndex(), holder,
                    holder.getIngredients().iterator(), 0);
        } catch (RuntimeException e) {
            ghosts.clear();
            return false;
        }
        recipe = handle;
        menuId = menu.containerId;
        sticky = stick;
        return true;
    }

    public static void render(GuiGraphics g, AbstractContainerScreen<?> screen, int step) {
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
            ItemStack[] items = gh.ingredient().getItems();
            if (items.length == 0) {
                continue;
            }
            ItemStack stack = items[CycleLock.pick(step, items.length)];
            int x = left + slot.x;
            int y = top + slot.y;
            g.fill(x, y, x + 16, y + 16, 0x30FF0000);
            g.renderFakeItem(stack, x, y);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.fill(x, y, x + 16, y + 16, 0x808B8B8B);
            g.pose().popPose();
        }
    }
}
