package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Pack-test driver, with the instance's own options and layouts: the button while the recipes load, the panel at the screen
 * sizes a 2560x1440 monitor has at GUI scale 2 to 6, a mod name with a space in the search and Create's item vault.
 */
final class PackLayout {
    private PackLayout() {
    }

    /** {GUI scale on 2560x1440, window width, window height, GUI scale in that window}: the same screen size in GUI pixels. */
    private static final int[][] SIZES = {{3, 1708, 960, 2}, {4, 1280, 720, 2}, {5, 1536, 864, 3}, {6, 1280, 720, 3}, {2, 1280, 720, 1}, {3, 1708, 960, 2}};

    /** Before the index is there. */
    static void loading(Scenario s) {
        s.sleep(40);
        for (boolean table : new boolean[]{true, false}) {
            String n = "loading, " + (table ? "crafting" : "inventory");
            int[] drawn = new int[1];
            s.run(n + ": open", mc -> open(mc, table));
            s.step(n + ": screen", 400, mc -> type(table).isInstance(mc.screen) && Scenarios.panel() != null);
            s.sleep(5);
            s.run(n + ": close the book", mc -> {
                Scenarios.panel().debugSetOpen(false);
                drawn[0] = Scenarios.panel().debugDrawnFrames();
            });
            s.sleep(5);
            s.run(n + ": the button", mc -> {
                BookPanel p = Scenarios.panel();
                if (p.debugHasIndex()) {
                    s.log(n + ": the index was there already, not checked");
                } else {
                    s.check(p.debugDrawnFrames() > drawn[0], n + ": the closed book draws its button");
                    button(s, mc, n);
                    s.screenshot(mc, "pack-loading-" + (table ? "crafting" : "inventory"));
                    int[] b = p.debugToggleCenter();
                    DevTest.click(mc, b[0], b[1], DevTest.LEFT);
                    s.check(p.debugIsActive() && !p.isFullscreenForTest(), n + ": a click opens the side panel");
                }
                p.debugSetOpen(true);
            });
            s.sleep(5);
            s.run(n + ": close", DevTest::closeContainer);
            s.sleep(10);
        }
    }

    static void sizes(Scenario s) {
        for (boolean table : new boolean[]{true, false}) {
            String kind = table ? "crafting" : "inventory";
            int[][] first = new int[1][];
            s.run(kind + " sizes: open", mc -> open(mc, table));
            s.step(kind + " sizes: list", 20 * 120, mc -> type(table).isInstance(mc.screen) && Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0);
            for (int k = 0; k < SIZES.length; k++) {
                int[] z = SIZES[k];
                boolean last = k == SIZES.length - 1;
                String n = kind + " as at scale " + z[0] + (last ? " again" : "");
                s.run(n + ": window", mc -> GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), z[1], z[2]));
                s.sleep(10);
                s.run(n + ": scale", mc -> DevTest.setGuiScale(mc, z[3]));
                s.sleep(20);
                s.run(n, mc -> {
                    BookPanel p = Scenarios.panel();
                    int[] r = p.debugPanelRect().clone();
                    int left = Platform.get().guiLeft((AbstractContainerScreen<?>) mc.screen);
                    s.log(n + ": screen " + mc.screen.width + "x" + mc.screen.height + " container at " + left + " panel " + Arrays.toString(r)
                            + " list=" + p.debugListSize());
                    s.check(Math.abs(mc.screen.width - 2560 / z[0]) <= 2 && Math.abs(mc.screen.height - 1440 / z[0]) <= 2,
                            n + ": the screen has the size meant (the check's own setup)");
                    s.check(p.debugIsActive() && !p.isFullscreenForTest(), n + ": the side panel is there");
                    s.check(r[0] >= 0 && r[1] >= 0 && r[0] + r[2] <= mc.screen.width && r[1] + r[3] <= mc.screen.height
                                    && (r[0] + r[2] <= left || r[0] >= left + Platform.get().guiWidth((AbstractContainerScreen<?>) mc.screen)) && r[4] >= 2,
                            n + ": on the screen and beside the container");
                    s.check(p.debugListSize() > 0 && p.debugFooterOverlaps().isEmpty(), n + ": with recipes, the footer does not overlap");
                    if (first[0] == null) {
                        first[0] = r;
                    } else if (last) {
                        s.check(Arrays.equals(first[0], r), n + ": exactly where it was before");
                    }
                    s.screenshot(mc, "pack-" + kind + "-scale" + z[0] + (last ? "-again" : ""));
                    p.debugSetOpen(false);
                });
                s.sleep(5);
                s.run(n + ": closed", mc -> {
                    BookPanel p = Scenarios.panel();
                    button(s, mc, n);
                    int[] b = p.debugToggleCenter();
                    DevTest.click(mc, b[0], b[1], DevTest.LEFT);
                    s.check(p.debugIsActive() && !p.isFullscreenForTest(), n + ": a click on the button opens the side panel");
                });
                s.sleep(5);
            }
            s.run(kind + " sizes: close", DevTest::closeContainer);
            s.sleep(10);
        }
    }

    /** The search with a space in the mod name, and the item vault (Create Connected turns it into a silo and back). */
    static void searchAndVault(Scenario s) {
        table(s, "search");
        s.run("search: @storage delight", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            char mod = org.overengineer.fastcraftbook.search.ItemSearch.syntax().mod();
            p.debugSearch(mod + "\"storage delight\"");
            int quoted = p.debugListSize();
            p.debugSearch(mod + "storage delight");
            int plain = p.debugListSize();
            java.util.Set<String> mods = new java.util.TreeSet<>();
            for (int i = 0; i < plain; i++) {
                mods.add(idx.recipeModId[p.debugEntryRecipe(i)]);
            }
            s.log("search: with quotes " + quoted + ", without " + plain + " from " + mods);
            s.check(quoted > 0 && plain >= quoted && mods.contains("storagedelight"), "search: a mod name with a space finds the mod without quotes");
        });
        s.sleep(5);
        s.run("search: shot", mc -> {
            s.screenshot(mc, "pack-storage-delight");
            Scenarios.panel().debugSearch("");
            DevTest.closeContainer(mc);
        });
        s.sleep(10);
        vault(s, "vault from materials", "give @p create:iron_sheet 16;give @p minecraft:barrel 4;give @p create_connected:item_silo 1", true);
        vault(s, "only a vault", "give @p create:item_vault 1", false);
        s.run("vault: clear", mc -> DevTest.cmd(mc, "clear @p"));
        s.sleep(10);
    }

    private static void vault(Scenario s, String n, String commands, boolean own) {
        s.run(n + ": items", mc -> {
            DevTest.cmd(mc, "clear @p");
            for (String c : commands.split(";")) {
                DevTest.cmd(mc, c);
            }
        });
        s.sleep(20);
        table(s, n);
        s.run(n + ": search", mc -> Scenarios.panel().debugSearch("vault"));
        s.sleep(20);
        s.run(n, mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            int found = 0;
            for (int i = 0; i < p.debugListSize(); i++) {
                int shown = p.debugDisplayedRecipe(i);
                String item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(idx.recipeResultItem[shown])).toString();
                if (!item.equals("create:item_vault")) {
                    continue;
                }
                found++;
                String key = idx.recipeKey[shown];
                s.log(n + ": item vault shows " + key + " craftable=" + p.debugEntryCraftable(i) + " via=" + p.debugEntryViaIntermediates(i));
                if (own) {
                    s.check(p.debugEntryCraftable(i) && !key.contains("create_connected"), n + ": the item vault is craftable with its own recipe");
                } else {
                    s.check(!p.debugEntryCraftable(i) && !p.debugEntryViaIntermediates(i), n + ": an item vault is not offered from an item vault");
                }
            }
            s.check(found == 1, n + ": the book has one entry for the item vault (" + found + ")");
            s.screenshot(mc, own ? "pack-vault-materials" : "pack-vault-only");
            p.debugSearch("");
            DevTest.closeContainer(mc);
        });
        s.sleep(10);
    }

    private static void table(Scenario s, String n) {
        s.run(n + ": table", mc -> open(mc, true));
        s.step(n + ": list", 20 * 60, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0);
        s.sleep(10);
    }

    private static void button(Scenario s, Minecraft mc, String n) {
        int[] b = Scenarios.panel().debugToggleCenter();
        s.check(!Scenarios.panel().debugIsActive() && b[0] >= 10 && b[0] <= mc.screen.width - 10 && b[1] >= 9 && b[1] <= mc.screen.height - 9,
                n + ": the closed book's button is on the screen (" + b[0] + "," + b[1] + ")");
    }

    private static void open(Minecraft mc, boolean table) {
        Consumer<Minecraft> c = table ? m -> DevTest.openBlock(m, Blocks.CRAFTING_TABLE, 2) : m -> m.setScreen(new InventoryScreen(m.player));
        c.accept(mc);
    }

    private static Class<? extends Screen> type(boolean table) {
        return table ? CraftingScreen.class : InventoryScreen.class;
    }
}
