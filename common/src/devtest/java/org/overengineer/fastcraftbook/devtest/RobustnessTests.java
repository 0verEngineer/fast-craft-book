package org.overengineer.fastcraftbook.devtest;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.FastCraftBookConfig.SearchFocus;
import org.overengineer.fastcraftbook.feature.ChainCrafter;
import org.overengineer.fastcraftbook.feature.FavoriteManager;
import org.overengineer.fastcraftbook.query.IntermediatePlanner;
import org.overengineer.fastcraftbook.query.StationResolver;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.Keys;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.List;

/**
 * M25: robustness of the book at the crafting table: keys while a host text field has the focus (Mi6), a plain click
 * ends a running chain (N5), the search key and its three modes (Ctrl+F, Mi7), the scrolling category row (N12) and
 * a click while the index is gone (H1).
 */
final class RobustnessTests {
    private RobustnessTests() {
    }

    private static final int CTRL = InputConstants.MOD_CONTROL;

    private static boolean key(Minecraft mc, int key, int mods) {
        return DevHooks.get().key(mc.gui.screen(), key, 0, mods);
    }

    private static void type(Minecraft mc, String text) {
        for (char c : text.toCharArray()) {
            DevHooks.get().type(mc.gui.screen(), c);
        }
    }

    private static String viewerText() {
        RecipeViewer v = Viewers.lookup();
        try {
            return v == null ? null : v.searchText();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean viewerFocused() {
        RecipeViewer v = Viewers.lookup();
        try {
            return v != null && v.searchFocused();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void clearSearch(Minecraft mc) {
        Scenarios.panel().debugSearch("");
        RecipeViewer v = Viewers.lookup();
        if (v != null) {
            try {
                v.setSearchText("");
            } catch (RuntimeException e) {
                // no overlay
            }
        }
    }

    static void add(Scenario s) {
        hostTextField(s);
        plainClickEndsChain(s);
        searchKey(s);
        positionFile(s);
        categoryRow(s);
    }

    // ---- Mi6

    private static void hostTextField(Scenario s) {
        int[] hovered = {-1};
        s.run("robust: hover an entry", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSearch("");
            int[] c = p.debugCellCenter(0);
            DevTest.hover(mc, c[0], c[1]);
        });
        s.step("robust: the book sees the hover", 60, mc -> Scenarios.panel().debugHoveredRecipe() >= 0);
        s.run("robust: keys while a host text field is focused", mc -> {
            BookPanel p = Scenarios.panel();
            hovered[0] = p.debugHoveredRecipe();
            int before = FavoriteManager.favoriteItems(BookRuntime.index()).length;
            EditBox box = new EditBox(mc.font, 0, 0, 60, 14, Component.empty());
            box.setFocused(true);
            mc.gui.screen().setFocused(box);
            boolean favKey = key(mc, InputConstants.KEY_A, 0);
            boolean hotbar = key(mc, InputConstants.KEY_1, 0);
            s.check(FavoriteManager.favoriteItems(BookRuntime.index()).length == before && !favKey,
                    "typing A into a host text field does not favorite the hovered entry");
            s.check(!hotbar, "typing 1 into a host text field is not swallowed by the book");
            box.setFocused(false);
            mc.gui.screen().setFocused(null);
            boolean favKey2 = key(mc, InputConstants.KEY_A, 0);
            s.check(favKey2 && FavoriteManager.favoriteItems(BookRuntime.index()).length == before + 1,
                    "without the text field, A favorites the hovered entry (the check above is not vacuous)");
            FavoriteManager.toggle(BookRuntime.index(), hovered[0]);
            s.check(key(mc, InputConstants.KEY_1, 0), "over the book, 1 is swallowed (it would swap the hovered slot)");
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(2);
    }

    // ---- N5

    private static void plainClickEndsChain(Scenario s) {
        s.run("robust: plain click ends a running chain", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh();
            int recipe = p.debugEntryRecipe(0);
            ChainCrafter.start((net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) mc.gui.screen(), List.of(new IntermediatePlanner.Step(recipe, 1)), false, false, new int[0]);
            s.check(ChainCrafter.running(), "a chain is running");
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            s.check(!ChainCrafter.running(), "a plain recipe click ends the running chain");
            ChainCrafter.stop();
        });
        s.sleep(5);
    }

    // ---- Ctrl+F

    private static void searchKey(Scenario s) {
        s.run("robust: search key, prepare", mc -> {
            s.log("search key: viewer=" + (Viewers.lookup() == null ? "none" : Viewers.lookup().id()) + " loader="
                    + org.overengineer.fastcraftbook.platform.Platform.get().loader());
            FastCraftBookConfig.set(FastCraftBookConfig.SYNC_VIEWER_SEARCH, false);
            clearSearch(mc);
        });
        for (SearchFocus mode : new SearchFocus[]{SearchFocus.BOTH, SearchFocus.BOOK, SearchFocus.VIEWER}) {
            String m = mode.name();
            boolean[] consumed = new boolean[1];
            boolean[] focusedAfterKey = new boolean[2];
            s.run("robust: " + m + " mode", mc -> {
                FastCraftBookConfig.setValue(FastCraftBookConfig.SEARCH_FOCUS, mode);
                clearSearch(mc);
            });
            s.sleep(3);
            s.run("robust: " + m + " Ctrl+F", mc -> {
                BookPanel p = Scenarios.panel();
                s.check(!p.debugSearchFocused(), m + ": the book's field starts without focus");
                mc.gui.screen().setFocused(null); // an earlier click into the book left Fabric's forwarder focused
                consumed[0] = key(mc, InputConstants.KEY_F, CTRL); // no click before: Fabric must hand the characters on its own
                focusedAfterKey[0] = p.debugSearchFocused();
                focusedAfterKey[1] = viewerFocused();
                switch (mode) {
                    case BOOK -> s.check(consumed[0] && focusedAfterKey[0],
                            "BOOK: Ctrl+F is consumed and focuses the book's field");
                    case VIEWER -> s.check(!consumed[0] && !focusedAfterKey[0],
                            "VIEWER: the book leaves Ctrl+F alone");
                    case BOTH -> s.check(!consumed[0] && focusedAfterKey[0],
                            "BOTH: the book's field is focused and the key goes on");
                }
            });
            s.sleep(2);
            s.run("robust: " + m + " typing", mc -> {
                BookPanel p = Scenarios.panel();
                s.log("search key " + m + ": after Ctrl+F the viewer's field " + (focusedAfterKey[1] ? "has" : "has no")
                        + " focus");
                type(mc, "abc");
            });
            s.sleep(4); // a viewer that takes the characters first hands its text to the book on the next frames
            s.run("robust: " + m + " typed", mc -> {
                BookPanel p = Scenarios.panel();
                String vt = viewerText();
                boolean viewerNow = viewerFocused();
                s.log("search key " + m + ": typed 'abc' -> book '" + p.debugSearchText() + "', viewer '" + vt
                        + "', viewer field focused " + viewerNow);
                switch (mode) {
                    case BOOK -> {
                        s.check(p.debugSearchText().equals("abc"), "BOOK: typed text reaches the book's field once");
                        s.check(vt == null || vt.isEmpty(), "BOOK: the viewer's field gets nothing (sync is off)");
                    }
                    case BOTH -> {
                        s.check(p.debugSearchText().equals("abc"), "BOTH: typed text reaches the book's field once ("
                                + p.debugSearchText() + ")");
                        if (vt == null) {
                            s.log("SKIP BOTH: the viewer has no search field to read here");
                        } else {
                            s.check(vt.equals("abc"), "BOTH: the viewer's field has the typed text exactly once ('" + vt + "')");
                        }
                    }
                    case VIEWER -> {
                        s.check(p.debugSearchText().isEmpty(), "VIEWER: the book's field gets nothing");
                        boolean viewerGetsChars = org.overengineer.fastcraftbook.platform.Platform.get().loader().equals("neoforge");
                        if (focusedAfterKey[1] && viewerGetsChars) { // Fabric: the viewer's characters do not come through the screen
                            s.check("abc".equals(vt), "VIEWER: the viewer's field has the typed text exactly once ('" + vt + "')");
                        } else {
                            s.log("INFO VIEWER: the viewer did not take the focus in this setup (viewer text '" + vt + "')");
                        }
                    }
                }
                key(mc, InputConstants.KEY_RETURN, 0); // ends the book's field and, with BOTH, the viewer's
            });
            s.sleep(2);
            s.run("robust: " + m + " after Enter", mc -> {
                BookPanel p = Scenarios.panel();
                s.check(!p.debugSearchFocused(), m + ": Enter ends the book's field");
                if (mode == SearchFocus.BOTH) {
                    s.log("search key BOTH: after Enter the viewer's field focused=" + viewerFocused());
                }
                clearSearch(mc);
            });
            s.sleep(2);
        }
        // the key can be rebound: only the new key acts
        s.run("robust: rebound search key", mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.SEARCH_FOCUS, SearchFocus.BOOK);
            Keys.FOCUS_SEARCH.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_G));
            KeyMapping.resetMapping();
        });
        s.sleep(3);
        s.run("robust: rebound search key checks", mc -> {
            BookPanel p = Scenarios.panel();
            boolean oldKey = key(mc, InputConstants.KEY_F, CTRL);
            s.check(!oldKey && !p.debugSearchFocused(), "Ctrl+F does nothing once the key is rebound to G");
            boolean newKey = key(mc, InputConstants.KEY_G, CTRL);
            s.check(newKey && p.debugSearchFocused(), "Ctrl+G (the rebound key) focuses the book's field");
            key(mc, InputConstants.KEY_RETURN, 0);
            Keys.FOCUS_SEARCH.setKey(Keys.FOCUS_SEARCH.getDefaultKey());
            KeyMapping.resetMapping();
            FastCraftBookConfig.setValue(FastCraftBookConfig.SEARCH_FOCUS, SearchFocus.BOTH);
            clearSearch(mc);
        });
        s.sleep(3);
        s.run("robust: Ctrl alone is needed", mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.SEARCH_FOCUS, SearchFocus.BOOK);
        });
        s.sleep(2);
        s.run("robust: plain F is no search key", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(!key(mc, InputConstants.KEY_F, 0) && !p.debugSearchFocused(), "F without Ctrl does not focus the search");
            FastCraftBookConfig.setValue(FastCraftBookConfig.SEARCH_FOCUS, SearchFocus.BOTH);
        });
        s.sleep(2);
    }

    // ---- N11

    private static void positionFile(Scenario s) {
        long[] stamp = new long[1];
        s.run("robust: position is written only on change", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSavePosition(); // whatever changed so far is written
            java.nio.file.Path f = org.overengineer.fastcraftbook.platform.Platform.get().configDir()
                    .resolve("fastcraftbook-state.json");
            try {
                stamp[0] = java.nio.file.Files.getLastModifiedTime(f).toMillis();
                Thread.sleep(30);
                p.debugSavePosition();
                p.debugSavePosition();
                long now = java.nio.file.Files.getLastModifiedTime(f).toMillis();
                s.check(now == stamp[0], "closing without a change does not write the state file again");
            } catch (java.io.IOException | InterruptedException e) {
                s.check(false, "state file readable: " + e);
            }
        });
    }

    // ---- N12, H1

    private static void categoryRow(Scenario s) {
        int[] n = new int[1];
        int[] last = new int[2];
        s.run("robust: station with many categories", mc -> {
            var idx = BookRuntime.index();
            int[] cats = new int[Math.min(12, idx.categoryCount())];
            int k = 0;
            for (int c = 0; c < idx.categoryCount() && k < cats.length; c++) {
                if (idx.categoryOrder[c].length > 0) cats[k++] = c;
            }
            n[0] = k;
            StationResolver.debugCategories = java.util.Arrays.copyOf(cats, k);
            DevTest.closeContainer(mc);
        });
        s.run("robust: open the crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("robust: crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
        s.run("robust: the row overflows, nothing hidden is clickable", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(n[0] >= 8, "the dev world has enough categories for the test (" + n[0] + ")");
            s.check(p.debugCategoryOverflow() && p.debugCategoryVisible() < n[0] + 1,
                    "the row does not fit all " + (n[0] + 1) + " cells: " + p.debugCategoryVisible() + " shown");
            s.check(p.debugCategoryCell(n[0] - 1) == null, "the last category is out of view at first");
            s.screenshot(mc, "category-row");
            int[] gap = p.debugCategoryGap();
            DevTest.click(mc, gap[0], gap[1], DevTest.LEFT);
            s.check(p.debugSelectedCategory() == -1 && p.debugCategoryScroll() == 0,
                    "a click between two cells does nothing");
            int[] right = p.debugCategoryArrow(1);
            s.check(right != null, "the row has a right arrow");
            if (right != null) {
                DevTest.click(mc, right[0], right[1], DevTest.LEFT);
                s.check(p.debugCategoryScroll() > 0 && p.debugSelectedCategory() == -1,
                        "the right arrow scrolls the row and selects nothing (scroll " + p.debugCategoryScroll() + ")");
                int[] left = p.debugCategoryArrow(-1);
                DevTest.click(mc, left[0], left[1], DevTest.LEFT);
                s.check(p.debugCategoryScroll() == 0, "the left arrow scrolls back");
            }
            int[] c0 = p.debugCategoryCell(-1);
            for (int i = 0; i < n[0] + 3; i++) {
                BookController.onScroll(mc.gui.screen(), c0[0], c0[1], -1.0); // the mouse wheel over the row
            }
            s.check(p.debugCategoryCell(n[0] - 1) != null, "the wheel scrolls the last category into view (scroll "
                    + p.debugCategoryScroll() + ")");
            s.check(p.debugPage() == 0, "the wheel over the row does not turn the page");
            s.screenshot(mc, "category-row-scrolled");
            int[] cl = p.debugCategoryCell(n[0] - 1);
            last[0] = cl[0];
            last[1] = cl[1];
            DevTest.click(mc, cl[0], cl[1], DevTest.LEFT);
            s.check(p.debugSelectedCategory() == n[0] - 1, "the last category can be selected (" + p.debugSelectedCategory() + ")");
        });
        s.sleep(3);
        s.run("robust: close with the last category selected", mc -> DevTest.closeContainer(mc));
        s.run("robust: reopen", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("robust: crafting screen again", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() >= 0);
        s.sleep(5);
        s.run("robust: the selected category is in view on open", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.debugSelectedCategory() == n[0] - 1, "the selected category is restored (" + p.debugSelectedCategory() + ")");
            s.check(p.debugCategoryCell(n[0] - 1) != null, "and scrolled into view (scroll " + p.debugCategoryScroll() + ")");
            // H1: the index is gone while the screen is open; a click into the row must not throw
            BookRuntime.reset();
        });
        s.sleep(4);
        s.run("robust: click into the category row without an index", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(!p.debugHasIndex(), "the panel dropped the index");
            DevTest.click(mc, last[0], last[1], DevTest.LEFT); // threw (NPE) before the fix
            int[] c = p.debugCategoryCell(0);
            s.check(c == null, "the category row is gone with the index");
            BookRuntime.scheduleRebuild();
        });
        s.step("robust: index built again", 20 * 120, mc -> BookRuntime.index() != null && BookRuntime.state() != null);
        s.sleep(10);
        s.run("robust: category row cleanup", mc -> {
            StationResolver.debugCategories = null;
            DevTest.closeContainer(mc);
        });
        s.run("robust: reopen the crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("robust: crafting screen at the end", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
        s.run("robust: back to the real station", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.debugStationCategories().length == 1 && p.debugSelectedCategory() == -1,
                    "the real crafting station is back with one category");
        });
    }
}
