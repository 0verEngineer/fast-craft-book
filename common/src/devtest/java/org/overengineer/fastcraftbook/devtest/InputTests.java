package org.overengineer.fastcraftbook.devtest;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.feature.CycleLock;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.viewer.Viewers;

/**
 * M28 (Mi16): the book's keys, the mouse wheel and the header buttons through the loader's own screen events
 * ({@link DevHooks#key}, {@link DevHooks#scroll}, {@link DevHooks#click}), so a listener that is no longer registered
 * fails a check: the wheel pages, F8 and Shift+F8, Escape, a right click in the search field, Alt and the wheel,
 * Shift+click, R and U, the book button, the fullscreen button and the gear, and the keys that act on the hovered slot.
 * Runs at the crafting table with the book open and no search.
 */
final class InputTests {
    private InputTests() {
    }

    private static final int SHIFT = GLFW.GLFW_MOD_SHIFT;

    private static boolean key(Minecraft mc, int key, int mods) {
        return DevHooks.get().key(mc.gui.screen(), key, GLFW.glfwGetKeyScancode(key), mods);
    }

    private static BookPanel panel() {
        return Scenarios.panel();
    }

    private static boolean wheel(Minecraft mc, int[] at, double deltaY) {
        DevTest.hover(mc, at[0], at[1]);
        return DevHooks.get().scroll(mc.gui.screen(), at[0], at[1], deltaY);
    }

    private static int gridSum(Minecraft mc) {
        AbstractContainerMenu menu = mc.player.containerMenu;
        int n = 0;
        for (int i = 1; i <= 9; i++) {
            n += menu.getSlot(i).getItem().getCount();
        }
        return n;
    }

    static void add(Scenario s) {
        pages(s);
        pagesOverCraftable(s);
        keys(s);
        searchRightClick(s);
        altWheel(s);
        shiftClick(s);
        hostSlotKeys(s);
        headerButtons(s);
        viewerKeys(s);
        // the transfers left a filled grid: the checks after these start with an empty one
        reopenTable(s, "end");
    }

    // ---- the wheel and the pager's arrows

    private static void pages(Scenario s) {
        s.run("input: page by wheel", mc -> {
            BookPanel p = panel();
            p.debugSearch("");
            p.debugSetPage(0);
            s.check(p.debugListSize() > p.debugPageSize(), "input: the list has more than one page (" + p.debugListSize() + ")");
            int[] cell = p.debugCellCenter(0);
            boolean down = wheel(mc, cell, -1);
            s.check(down && p.debugPage() == 1, "input: the wheel down over the grid turns to page 2 (cancelled " + down + ", page "
                    + p.debugPage() + ")");
            boolean up = wheel(mc, cell, 1);
            s.check(up && p.debugPage() == 0, "input: the wheel up turns back (page " + p.debugPage() + ")");
            // a wheel step away from the book is not the book's
            int[] away = {mc.gui.screen().width / 2, mc.gui.screen().height / 2};
            boolean elsewhere = wheel(mc, away, -1);
            s.check(!elsewhere && p.debugPage() == 0, "input: the wheel over the host screen does not turn the book's page");
            DevTest.click(mc, p.debugPagerArrow(1)[0], p.debugPagerArrow(1)[1], DevTest.LEFT);
            s.check(p.debugPage() == 1, "input: the pager's right arrow turns to page 2 (" + p.debugPage() + ")");
            DevTest.click(mc, p.debugPagerArrow(-1)[0], p.debugPagerArrow(-1)[1], DevTest.LEFT);
            s.check(p.debugPage() == 0, "input: the pager's left arrow turns back (" + p.debugPage() + ")");
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(2);
    }

    /** The wheel without a key turns the pages also over a recipe that can be crafted (M40). */
    private static void pagesOverCraftable(Scenario s) {
        int[] at = new int[2];
        s.run("input: hover a craftable recipe", mc -> {
            BookPanel p = panel();
            p.debugSetPage(0);
            s.check(p.debugEntryCraftable(0), "input: the first recipe can be crafted");
            at[0] = p.debugCellCenter(0)[0];
            at[1] = p.debugCellCenter(0)[1];
            DevTest.hover(mc, at[0], at[1]);
        });
        s.step("input: the book sees the craftable recipe", 60, mc -> panel().debugHoveredRecipe() >= 0);
        s.run("input: wheel over a craftable recipe", mc -> {
            BookPanel p = panel();
            DevHooks.get().scroll(mc.gui.screen(), at[0], at[1], -1);
            int down = p.debugPage();
            DevHooks.get().scroll(mc.gui.screen(), at[0], at[1], 1);
            s.check(down == 1 && p.debugPage() == 0 && p.debugAmount() == 0,
                    "input: the wheel without a key turns the pages there in both directions (" + down + ", " + p.debugPage() + ")");
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(2);
    }

    // ---- F8, Shift+F8, Escape

    private static void keys(Scenario s) {
        s.run("input: F8 and Shift+F8", mc -> {
            BookPanel p = panel();
            s.check(p.debugIsActive() && !p.isFullscreenForTest(), "input: the book starts open and not fullscreen");
            boolean c1 = key(mc, GLFW.GLFW_KEY_F8, 0);
            s.check(c1 && !p.debugIsActive(), "input: F8 closes the book (cancelled " + c1 + ")");
            boolean c2 = key(mc, GLFW.GLFW_KEY_F8, 0);
            s.check(c2 && p.debugIsActive() && !p.isFullscreenForTest(), "input: F8 opens it again");
            boolean c3 = key(mc, GLFW.GLFW_KEY_F8, SHIFT);
            s.check(c3 && p.isFullscreenForTest(), "input: Shift+F8 goes fullscreen (not just the plain toggle)");
            boolean c4 = key(mc, GLFW.GLFW_KEY_ESCAPE, 0);
            s.check(c4 && !p.isFullscreenForTest() && mc.gui.screen() instanceof CraftingScreen,
                    "input: Escape leaves fullscreen and does not close the screen");
            key(mc, GLFW.GLFW_KEY_F8, SHIFT);
            boolean c5 = key(mc, GLFW.GLFW_KEY_F8, SHIFT);
            s.check(c5 && !p.isFullscreenForTest(), "input: Shift+F8 leaves fullscreen again");
        });
        s.sleep(2);
    }

    // ---- right click in the search field

    private static void searchRightClick(Scenario s) {
        s.run("input: right click clears the search", mc -> {
            BookPanel p = panel();
            p.debugSearch("abc");
            int[] box = p.debugSearchBoxPoint();
            DevTest.click(mc, box[0], box[1], InputConstants.MOUSE_BUTTON_RIGHT);
            s.check(p.debugSearchText().isEmpty() && p.debugSearchFocused(),
                    "input: a right click into the search field clears it and focuses it ('" + p.debugSearchText() + "')");
            key(mc, GLFW.GLFW_KEY_ESCAPE, 0);
            s.check(!p.debugSearchFocused(), "input: Escape leaves the search field");
        });
        s.sleep(2);
    }

    // ---- Alt and the wheel (the alternatives of a group)

    private static void altWheel(Scenario s) {
        int[] pos = {-1};
        s.run("input: search sticks", mc -> panel().debugSearch("stick"));
        s.step("input: stick group listed", 60, mc -> {
            BookPanel p = panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 20); i++) {
                if (idx.recipeResultItem[p.debugEntryRecipe(i)] == Scenarios.id(Items.STICK) && p.debugEntryLength(i) > 1
                        && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    return true;
                }
            }
            return false;
        });
        s.run("input: hover the stick group", mc -> {
            int[] c = panel().debugCellCenter(pos[0]);
            DevTest.hover(mc, c[0], c[1]);
        });
        s.step("input: the book sees the hover", 60, mc -> panel().debugHoveredRecipe() >= 0);
        int[] shown = {-1};
        s.run("input: Alt and the wheel", mc -> {
            BookPanel p = panel();
            int[] c = p.debugCellCenter(pos[0]);
            int page = p.debugPage();
            CycleLock.debugLocked = true;
            try {
                shown[0] = p.debugDisplayedRecipe(pos[0]); // the first read while locked freezes the rotation
                boolean consumed = DevHooks.get().scroll(mc.gui.screen(), c[0], c[1], -1);
                int after = p.debugDisplayedRecipe(pos[0]);
                s.check(consumed && after != shown[0] && p.debugPage() == page,
                        "input: with the lock key held the wheel steps through the alternatives, not the pages (" + shown[0]
                                + " -> " + after + ")");
                DevHooks.get().scroll(mc.gui.screen(), c[0], c[1], 1);
                s.check(p.debugDisplayedRecipe(pos[0]) == shown[0], "input: the wheel back returns to the first alternative");
            } finally {
                CycleLock.debugLocked = null;
            }
            DevTest.hover(mc, -100, -100);
            p.debugSearch("");
        });
        s.sleep(2);
    }

    // ---- Shift+click: as many as possible

    private static void shiftClick(Scenario s) {
        int[] max = {0};
        int[] one = {0};
        chestTransfer(s, "shift", true, max);
        chestTransfer(s, "plain", false, one);
        s.run("input: shift click checks", mc -> {
            s.checkReal(one[0] == 8 && max[0] > one[0],
                    "input: Shift+click transfers more than one set of chests, a plain click one (" + max[0] + " vs " + one[0] + ")");
            DevTest.hover(mc, -100, -100);
            panel().debugSearch("");
        });
        s.sleep(2);
    }

    /**
     * A fresh table (a transfer into a grid that is filled already behaves differently in each recipe viewer), the chest
     * entry clicked with or without Shift; {@code sum} gets the item count of the grid once it stopped changing.
     */
    private static void chestTransfer(Scenario s, String label, boolean shift, int[] sum) {
        int[] pos = {-1};
        reopenTable(s, label);
        s.run("input: search chest (" + label + ")", mc -> panel().debugSearch("chest"));
        s.step("input: chest listed (" + label + ")", 60, mc -> {
            BookPanel p = panel();
            RecipeIndex idx = BookRuntime.index();
            pos[0] = -1;
            for (int i = 0; i < p.debugListSize(); i++) {
                if (idx.recipeResultItem[p.debugEntryRecipe(i)] == Scenarios.id(Items.CHEST) && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            return pos[0] >= 0 && pos[0] < p.debugPageSize();
        });
        s.run("input: " + label + " click", mc -> {
            BookPanel p = panel();
            BookPanel.debugShift = shift;
            int[] c = p.debugCellCenter(pos[0]);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            BookPanel.debugShift = null;
        });
        int[] last = {-1, 0};
        s.step("input: the grid is filled (" + label + ")", 100, mc -> {
            int now = gridSum(mc);
            if (now > 0 && now == last[0]) {
                if (++last[1] >= 4) { // the same for four ticks: the transfer has arrived completely
                    sum[0] = now;
                    return true;
                }
            } else {
                last[0] = now;
                last[1] = 0;
            }
            return false;
        });
    }

    /** Closes the crafting table and opens it again: an empty grid, no search, the same list. */
    private static void reopenTable(Scenario s, String what) {
        s.run("input: close the table (" + what + ")", mc -> mc.player.closeContainer());
        s.step("input: table closed (" + what + ")", 40, mc -> mc.gui.screen() == null);
        s.run("input: reopen the table (" + what + ")", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("input: crafting screen again (" + what + ")", 100, mc -> mc.gui.screen() instanceof CraftingScreen && panel() != null
                && panel().debugListSize() > 0);
        s.sleep(5);
    }


    // ---- keys that act on the slot under the mouse

    private static void hostSlotKeys(Scenario s) {
        s.run("input: hover an entry", mc -> {
            BookPanel p = panel();
            int[] c = p.debugCellCenter(0);
            DevTest.hover(mc, c[0], c[1]);
        });
        s.step("input: the hover is seen", 60, mc -> panel().debugHoveredRecipe() >= 0);
        s.run("input: slot keys over the book", mc -> {
            boolean drop = key(mc, mc.options.keyDrop.getDefaultKey().getValue(), 0);
            boolean swap = key(mc, mc.options.keySwapOffhand.getDefaultKey().getValue(), 0);
            s.check(drop && swap, "input: drop and offhand swap are swallowed over the book (" + drop + ", " + swap + ")");
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(2);
    }

    // ---- the book button, the fullscreen button and the gear

    private static void headerButtons(Scenario s) {
        s.run("input: fullscreen button", mc -> {
            BookPanel p = panel();
            int[] b = p.debugFullscreenButton();
            DevTest.click(mc, b[0], b[1], DevTest.LEFT);
            s.check(p.isFullscreenForTest(), "input: the fullscreen button opens the fullscreen book");
        });
        s.sleep(3);
        s.run("input: fullscreen button again", mc -> {
            BookPanel p = panel();
            int[] b = p.debugFullscreenButton();
            DevTest.click(mc, b[0], b[1], DevTest.LEFT);
            s.check(!p.isFullscreenForTest(), "input: and closes it again");
        });
        s.sleep(3);
        s.run("input: book button", mc -> {
            BookPanel p = panel();
            int[] b = p.debugToggleCenter();
            DevTest.click(mc, b[0], b[1], DevTest.LEFT);
            s.check(!p.debugIsActive(), "input: the book button closes the book");
        });
        s.sleep(3);
        s.run("input: book button again", mc -> {
            BookPanel p = panel();
            int[] b = p.debugToggleCenter();
            DevTest.click(mc, b[0], b[1], DevTest.LEFT);
            s.check(p.debugIsActive(), "input: and opens it again");
        });
        s.sleep(3);
        Screen[] host = {null};
        s.run("input: gear", mc -> {
            BookPanel p = panel();
            host[0] = mc.gui.screen();
            int[] g = p.debugSettingsButton();
            s.check(g != null, "input: the settings button is shown");
            if (g != null) {
                DevTest.click(mc, g[0], g[1], DevTest.LEFT);
            }
        });
        s.step("input: the settings screen opens", 60, mc -> mc.gui.screen() != null && mc.gui.screen() != host[0]);
        s.run("input: back to the crafting table", mc -> {
            s.check(!(mc.gui.screen() instanceof CraftingScreen), "input: the gear opens the settings screen (" + mc.gui.screen() + ")");
            mc.gui.setScreen(host[0]);
        });
        s.step("input: the book is back", 100, mc -> mc.gui.screen() == host[0] && panel() != null && panel().debugListSize() > 0);
        s.sleep(3);
    }

    // ---- R and U over an entry

    private static void viewerKeys(Scenario s) {
        Screen[] host = {null};
        boolean viewer = Viewers.anyInstalled();
        if (!viewer) {
            return;
        }
        for (int k = 0; k < 2; k++) {
            int key = k == 0 ? GLFW.GLFW_KEY_R : GLFW.GLFW_KEY_U;
            String name = k == 0 ? "R (recipe)" : "U (usages)";
            s.run("input: hover an entry for " + name, mc -> {
                host[0] = mc.gui.screen();
                int[] c = panel().debugCellCenter(0);
                DevTest.hover(mc, c[0], c[1]);
            });
            s.step("input: the hover is seen for " + name, 60, mc -> panel().debugHoveredRecipe() >= 0);
            s.run("input: " + name, mc -> {
                boolean consumed = key(mc, key, 0);
                s.log("  [input] " + name + " consumed=" + consumed + " screen=" + mc.gui.screen());
            });
            s.step("input: the viewer opens its screen for " + name, 60, mc -> mc.gui.screen() != host[0]);
            s.run("input: back from " + name, mc -> {
                s.check(mc.gui.screen() != null && !(mc.gui.screen() instanceof CraftingScreen),
                        "input: " + name + " over an entry opens the viewer's screen (" + (mc.gui.screen() == null ? null : mc.gui.screen().getClass().getSimpleName()) + ")");
                DevTest.hover(mc, -100, -100);
                mc.gui.setScreen(host[0]);
            });
            s.step("input: the book is back after " + name, 100,
                    mc -> mc.gui.screen() == host[0] && panel() != null && panel().debugListSize() > 0);
            s.sleep(3);
        }
    }

    /** The scenario {@code -PdevtestScenario=input}: only these checks, at the crafting table. */
    static void scenario(Scenario s) {
        s.run("open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(10);
        add(s);
    }
}
