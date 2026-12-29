package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.SmithingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.HashSet;
import java.util.Set;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/** The in-game test scenarios. */
final class Scenarios {
    private Scenarios() {
    }

    /** The values of -PdevtestScenario: anything else is a typo and fails instead of running the default. */
    private static final java.util.List<String> NAMES = java.util.List.of("default", "fps", "robust", "language", "input", "index", "order", "layout", "components");

    static Scenario create(String name) {
        if (!NAMES.contains(name)) {
            Scenario bad = new Scenario();
            bad.log("scenario=" + name);
            bad.run("scenario name", mc -> bad.check(false, "unknown -PdevtestScenario '" + name + "' (one of " + NAMES + ")"));
            return bad;
        }
        if (!org.overengineer.fastcraftbook.viewer.Viewers.anyInstalled()) {
            return NoViewerTests.create(); // -Pviewer=none
        }
        Scenario s = new Scenario();
        s.log("scenario=" + name);
        s.step("wait for index", 20 * 180, mc -> BookRuntime.state() != null);
        s.sleep(40);
        UpdateCheckTests.add(s);
        s.run("reset", mc -> {
            cmd(mc, "gamerule advance_time false");
            cmd(mc, "gamerule spawn_mobs false");
            cmd(mc, "gamerule send_command_feedback false"); // barrier commands, see DevTest.onServer
            cmd(mc, "clear @p");
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, false);
            // the 854x480 test window leaves no room for a side panel at the default side offset
            FastCraftBookConfig.PANEL_OFFSET_SIDE.set(2);
            FastCraftBookConfig.SPEC.save();
        });
        s.sleep(5);
        if (name.equals("fps")) { // -PdevtestScenario=fps: only the frame time measurement
            phase0(s);
            FpsTests.add(s);
            return s;
        }
        if (name.equals("language")) { // -PdevtestScenario=language: only the language switch checks
            LanguageTests.add(s);
            return s;
        }
        if (name.equals("index")) { // -PdevtestScenario=index: only the index build checks (broken recipes, disk cache)
            IndexTests.add(s);
            return s;
        }
        if (name.equals("order")) { // -PdevtestScenario=order: only the order and craftable only checks (M20, M32)
            OrderTests.add(s);
            return s;
        }
        if (name.equals("components")) { // -PdevtestScenario=components: only the M35 component ingredient and result checks
            phase0(s);
            ComponentTests.add(s);
            return s;
        }
        if (name.equals("layout")) { // -PdevtestScenario=layout: only the M34 move and size buttons at the crafting table
            phase0(s);
            LayoutTests.add(s);
            GuiScaleTests.add(s);
            return s;
        }
        if (name.equals("input")) { // -PdevtestScenario=input: only the M28 input checks at the crafting table
            phase0(s);
            InputTests.scenario(s);
            return s;
        }
        if (name.equals("robust")) { // -PdevtestScenario=robust: only the M25 checks at the crafting table
            phase0(s);
            s.run("open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
            s.step("crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && panel() != null && panel().debugListSize() > 0);
            s.sleep(10);
            RobustnessTests.add(s);
            return s;
        }
        s.run("empty inventory", mc -> DevTest.logCandidates(s, "V3 empty inventory"));
        ViewerTests.source(s);
        ViewerTests.deferredRecipes(s);
        IndexTests.add(s);
        LanguageTests.add(s);
        SettingsTests.add(s);
        LoggingTests.add(s);
        s.run("render-thread-only category", mc -> {
            // M05: a JEI category whose setRecipe fails off the render thread is read on the client thread
            if (!DevTest.jeiSource()) {
                s.log("SKIP render-thread-only category (JEI plugin category, the index comes from "
                        + BookRuntime.viewer().id() + ")");
                return;
            }
            RecipeIndex idx = BookRuntime.index();
            int cat = -1;
            for (int c = 0; c < idx.categoryCount(); c++) {
                if (idx.categoryUid[c].equals("fcbtest:render_only")) cat = c;
            }
            int exact = 0;
            int diamond = id(Items.DIAMOND);
            int[] order = cat < 0 ? new int[0] : idx.categoryOrder[cat];
            for (int r : order) {
                boolean hasDiamondOrOther = false;
                for (int sl = idx.recipeSlotOffsets[r]; sl < idx.recipeSlotOffsets[r + 1]; sl++) {
                    hasDiamondOrOther |= idx.ingItemOffsets[idx.recipeSlotIng[sl]] < idx.ingItemOffsets[idx.recipeSlotIng[sl] + 1];
                }
                if (!RecipeIndex.bit(idx.approximated, r) && hasDiamondOrOther) exact++;
            }
            s.check(order.length == 3 && exact == 3, "recipes of a render-thread-only JEI category are read exactly ("
                    + exact + "/" + order.length + ")");
            boolean diamondRecipe = false;
            for (int r : order) {
                for (int sl = idx.recipeSlotOffsets[r]; sl < idx.recipeSlotOffsets[r + 1]; sl++) {
                    diamondRecipe |= idx.ingredientContainsItem(idx.recipeSlotIng[sl], diamond);
                }
            }
            s.check(diamondRecipe, "its diamond ingredient is in the index");
        });
        s.run("creative tabs prebuilt", mc -> {
            // M05: the creative tab contents are prebuilt one per tick after the index is ready (also
            // with REI, which does not build them itself)
            int built = 0;
            var tabs = org.overengineer.fastcraftbook.ui.CreativeTabFilter.tabs();
            for (var tab : tabs) {
                if (org.overengineer.fastcraftbook.ui.CreativeTabFilter.itemsIfBuilt(tab) != null) built++;
            }
            s.check(built == tabs.size(), "creative tab contents prebuilt before the book opens (" + built + "/" + tabs.size() + ")");
        });
        phase0(s);
        ui(s);
        UnsupportedScreenTests.add(s);
        FpsTests.add(s);
        StorageTests.add(s); // only with -Pstorage (AE2 / Refined Storage in the dev runtime)
        IntermediatesTests.add(s); // from here on the inventory is replaced
        MachineSlotTests.add(s);
        OrderTests.add(s);
        AssembleTests.add(s);
        ComponentTests.add(s);
        ViewerTests.switchSource(s); // with JEI and EMI both loaded: rebuild from EMI and back
        return s;
    }

    /** Phase 0: V1 and V3 numbers in the dev client. */
    static void phase0(Scenario s) {
        s.run("V1", mc -> {
            if (DevTest.jeiSource()) {
                JeiChecks.measureLayoutDrawables(s, 2000);
            } else {
                s.log("SKIP V1 (JEI layouts, the index comes from " + BookRuntime.viewer().id() + ")");
            }
        });
        s.run("give realistic inventory", mc -> {
            String[] items = {"oak_log 32", "oak_planks 64", "stick 32", "cobblestone 64", "iron_ingot 20", "coal 16",
                    "redstone 30", "string 10", "gold_ingot 8", "diamond 3", "glass 16", "sand 32", "leather 6",
                    "wheat 12", "white_wool 8", "copper_ingot 14", "stone 64", "quartz 9", "slime_ball 4",
                    "torch 32", "bread 10", "flint 5", "feather 7", "gunpowder 6", "paper 12", "sugar_cane 9",
                    "bone_meal 20", "clay_ball 16", "spruce_planks 20", "raw_iron 10", "nether_wart 4",
                    "potion[potion_contents={potion:\"minecraft:water\"}] 1"};
            for (String it : items) {
                cmd(mc, "give @p minecraft:" + it);
            }
        });
        s.step("realistic inventory arrived", 100, mc -> BookRuntime.state() != null && countInInventory(mc, id(Items.POTION)) >= 1
                && BookRuntime.state().count(id(Items.POTION)) >= 1);
        s.run("V3 realistic", mc -> DevTest.logCandidates(s, "V3 realistic inventory"));
        s.run("V3 cascade timing", mc -> DevTest.measureCascade(s, mc));
        s.run("delta", mc -> cmd(mc, "give @p minecraft:blaze_rod 1"));
        s.step("delta counted", 60, mc -> BookRuntime.state() != null && BookRuntime.state().count(id(Items.BLAZE_ROD)) == 1);
        s.run("V3 delta", mc -> {
            CraftabilityState st = BookRuntime.state();
            s.check(st != null && st.count(id(Items.BLAZE_ROD)) == 1, "watcher picked up delta");
            DevTest.logCandidates(s, "V3 after delta");
        });
    }

    static void ui(Scenario s) {
        // ---- crafting table
        s.run("open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(10);
        s.run("crafting checks", mc -> {
            BookPanel p = panel();
            s.check(p.debugIsActive(), "side panel active next to crafting table");
            s.check(categories(p).contains("minecraft:crafting"), "crafting table shows crafting category");
            s.check(!categories(p).contains("minecraft:smelting"), "crafting table shows no smelting");
            int craftableFront = 0;
            while (craftableFront < 5 && p.debugEntryCraftable(craftableFront)) craftableFront++;
            s.check(craftableFront == 5, "the first five entries are craftable (" + craftableFront + ")");
            s.log("crafting list size=" + p.debugListSize());
            s.screenshot(mc, "crafting");
        });
        int[] fullSize = {-1};
        s.run("craftable only on", mc -> {
            BookPanel p = panel();
            fullSize[0] = p.debugListSize();
            int[] c = p.debugCraftableOnlyButtonCenter();
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(3);
        s.run("craftable only checks", mc -> {
            BookPanel p = panel();
            int n = p.debugListSize();
            boolean all = n > 0;
            for (int i = 0; i < n; i++) all &= p.debugEntryCraftable(i) || p.debugEntryViaIntermediates(i);
            s.check(FastCraftBookConfig.bool(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED), "craftable only switch turned on by click");
            s.check(all && n < fullSize[0], "craftable only lists only craftable entries, intermediates included (" + n + " of " + fullSize[0] + ")");
            s.screenshot(mc, "crafting-craftable-only");
            int[] c = p.debugCraftableOnlyButtonCenter();
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(3);
        s.run("craftable only off", mc -> s.check(panel().debugListSize() == fullSize[0], "switch off restores the full list"));
        int[] shown = new int[20];
        int[] craftableBefore = {0};
        s.run("new item types", mc -> {
            BookPanel p = panel();
            for (int i = 0; i < shown.length; i++) shown[i] = p.debugEntryRecipe(i);
            craftableBefore[0] = craftableAmongFirst(p, 200);
            // the inventory has only two free slots
            cmd(mc, "give @p minecraft:bamboo 32");
            cmd(mc, "give @p minecraft:iron_nugget 9");
        });
        // the items arrived, and the book lists what they make craftable (scaffolding, bamboo blocks, an iron ingot)
        s.step("new item types counted", 100, mc -> {
            CraftabilityState st = BookRuntime.state();
            return st != null && st.count(id(Items.BAMBOO)) == 32 && st.count(id(Items.IRON_NUGGET)) == 9
                    && (Scenario.SYNTHETIC || craftableAmongFirst(panel(), 200) > craftableBefore[0]); // synthetic recipes fill the front with craftable entries
        });
        s.run("craftable order stays", mc -> {
            BookPanel p = panel();
            int same = 0;
            for (int i = 0; i < shown.length; i++) if (p.debugEntryRecipe(i) == shown[i]) same++;
            s.check(same == shown.length, "entries shown before keep their positions when new items make more craftable ("
                    + same + "/" + shown.length + ", list " + fullSize[0] + " -> " + p.debugListSize() + ")");
            s.checkCleanList(craftableAmongFirst(p, 200) > craftableBefore[0], "and newly craftable entries stand behind them ("
                    + craftableBefore[0] + " -> " + craftableAmongFirst(p, 200) + " craftable among the first 200)");
            cmd(mc, "clear @p minecraft:bamboo");
            cmd(mc, "clear @p minecraft:iron_nugget");
        });
        s.sleep(5);
        alternatives(s);
        int[] clicked = {-1};
        s.run("click first craftable", mc -> {
            BookPanel p = panel();
            clicked[0] = p.debugEntryRecipe(0);
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.waitUpTo("transfer done", 60, mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            for (int i = 1; i <= 9; i++) if (menu.getSlot(i).hasItem()) return true;
            return false;
        });
        s.run("transfer filled grid", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            boolean any = false;
            for (int i = 1; i <= 9; i++) any |= menu.getSlot(i).hasItem();
            RecipeIndex idx = BookRuntime.index();
            int expected = idx.recipeResultItem[clicked[0]];
            s.check(any, "transfer put ingredients into the crafting grid");
            s.checkReal(menu.getSlot(0).hasItem() && id(menu.getSlot(0).getItem().getItem()) == expected,
                    "result slot shows the clicked recipe's result");
            s.screenshot(mc, "crafting-transfer");
        });
        int[] before = {0};
        s.run("instant craft on", mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT);
            mc.player.closeContainer();
        });
        s.run("reopen crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("crafting screen again", 100, mc -> mc.gui.screen() instanceof CraftingScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(5);
        s.run("instant craft click", mc -> {
            BookPanel p = panel();
            clicked[0] = p.debugEntryRecipe(0);
            before[0] = countInInventory(mc, BookRuntime.index().recipeResultItem[clicked[0]]);
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.waitUpTo("instant craft done", 80, mc -> countInInventory(mc, BookRuntime.index().recipeResultItem[clicked[0]]) > before[0]
                && !mc.player.containerMenu.getSlot(0).hasItem());
        s.run("instant craft result", mc -> {
            int after = countInInventory(mc, BookRuntime.index().recipeResultItem[clicked[0]]);
            s.log("instant craft: result count " + before[0] + " -> " + after + " recipe=" + clicked[0] + " '"
                    + BookRuntime.index().recipeSearchName[clicked[0]] + "' slot0=" + mc.player.containerMenu.getSlot(0).getItem());
            s.checkReal(after > before[0], "instant craft moved the result into the inventory");
            s.checkReal(!mc.player.containerMenu.getSlot(0).hasItem(), "result slot empty after instant craft");
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
        });
        s.run("perf", mc -> {
            BookPanel p = panel();
            long open = Long.MAX_VALUE, page = Long.MAX_VALUE, search = Long.MAX_VALUE, search1 = Long.MAX_VALUE;
            for (int round = 0; round < 5; round++) {
                open = Math.min(open, p.debugMeasureOpen());
                page = Math.min(page, p.debugMeasurePage());
                search1 = Math.min(search1, p.debugMeasureSearch("i"));
                search = Math.min(search, p.debugMeasureSearch("ir")); // prefix reuse
                p.debugSearch("");
            }
            s.log("perf: list=" + p.debugListSize() + " open=" + org.overengineer.fastcraftbook.Diagnostics.ms(open)
                    + "ms page=" + org.overengineer.fastcraftbook.Diagnostics.ms(page)
                    + "ms search(first key)=" + org.overengineer.fastcraftbook.Diagnostics.ms(search1)
                    + "ms search(next key)=" + org.overengineer.fastcraftbook.Diagnostics.ms(search) + "ms candidates="
                    + BookRuntime.state().candidateCount());
            s.check(open < 5_000_000L, "open < 5ms");
            s.check(page < 2_000_000L, "page < 2ms");
            s.check(search1 < 20_000_000L && search < 20_000_000L, "search < 20ms");
        });
        s.run("search", mc -> {
            BookPanel p = panel();
            p.debugSearch("torch");
            RecipeIndex idx = BookRuntime.index();
            boolean allTorch = p.debugListSize() > 0;
            for (int i = 0; i < p.debugListSize(); i++) {
                allTorch &= idx.recipeSearchName[p.debugEntryRecipe(i)].contains("torch");
            }
            s.check(allTorch, "search 'torch' lists only torch recipes (" + p.debugListSize() + ")");
            char tag = org.overengineer.fastcraftbook.search.ItemSearch.syntax().tag(); // REI: $
            p.debugSearch("@minecraft " + tag + "planks");
            s.check(p.debugListSize() > 0, "search '@minecraft " + tag + "planks' finds plank recipes (" + p.debugListSize() + ")");
            p.debugSearch("");
        });
        SearchTests.add(s);
        FavoriteTests.add(s);
        SwitchTests.add(s);
        RobustnessTests.add(s);
        InputTests.add(s);
        LayoutTests.add(s);
        GuiScaleTests.add(s);
        int[] fullscreenFrom = {0};
        s.run("fullscreen", mc -> {
            fullscreenFrom[0] = panel().debugPanelWidth();
            panel().debugSetFullscreen(true);
        });
        s.sleep(5);
        s.run("fullscreen shot", mc -> {
            BookPanel p = panel();
            s.check(p.isFullscreenForTest() && p.debugPanelWidth() > fullscreenFrom[0] && p.debugCellCenter(0) != null,
                    "fullscreen: the book is wider than the side panel (" + fullscreenFrom[0] + " -> " + p.debugPanelWidth() + ")");
            s.screenshot(mc, "crafting-fullscreen");
        });
        s.run("fullscreen click", mc -> {
            BookPanel p = panel();
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(5);
        s.run("fullscreen closes after transfer", mc -> {
            s.check(!panel().isFullscreenForTest(), "fullscreen closed after a transfer");
            mc.player.closeContainer();
        });

        // ---- player inventory (2x2)
        s.run("open inventory", mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
        s.step("inventory screen", 100, mc -> mc.gui.screen() instanceof InventoryScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(5);
        s.run("inventory checks", mc -> {
            BookPanel p = panel();
            RecipeIndex idx = BookRuntime.index();
            boolean all2x2 = true;
            for (int i = 0; i < p.debugListSize(); i++) {
                all2x2 &= RecipeIndex.bit(idx.fits2x2, p.debugEntryRecipe(i));
            }
            s.check(all2x2, "inventory lists only 2x2 recipes (" + p.debugListSize() + ")");
            if (!all2x2) {
                int listed = p.debugListSize();
                p.debugRefresh();
                s.log("  2x2 diag: showAll=" + FastCraftBookConfig.bool(FastCraftBookConfig.SHOW_ALL_RECIPES_IN_SURVIVAL)
                        + " menu=" + mc.player.containerMenu.getClass().getSimpleName() + " list=" + listed
                        + " after refresh=" + p.debugListSize());
            }
            s.log("inventory panel active=" + p.debugIsActive());
            s.screenshot(mc, "inventory");
            // the anvil only has a 3x3 recipe: empty page with a hint instead of a blank page
            org.overengineer.fastcraftbook.ui.CreativeTabFilter.items(org.overengineer.fastcraftbook.ui.CreativeTabFilter.tabs().get(0)); // build tab contents (greyed tabs)
            p.debugSearch("anvil");
        });
        s.step("list rebuilt after the search", 100, mc -> panel() != null && panel().debugSearchText().equals("anvil")
                && !panel().debugSearchPending());
        s.sleep(2);
        s.run("empty 2x2 hint", mc -> {
            BookPanel p = panel();
            // synthetic recipes have random results, some of them anvils in 2x2: real recipes only
            s.checkReal(p.debugListSize() == 0, "search for a 3x3-only recipe is empty in the inventory");
            int[] c = p.debugEmptyButtonCenter();
            s.checkReal(c != null, "empty page explains the 2x2 filter and offers 'show all recipes'");
            s.check(p.debugTabState(0).endsWith("empty=true"), "creative tabs without recipes here are greyed out");
            s.screenshot(mc, "inventory-empty-hint");
            if (c != null) {
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.step("list rebuilt after the hint button", 100, mc -> panel() != null && panel().debugListSize() > 0);
        s.run("show all via hint", mc -> {
            BookPanel p = panel();
            p.debugRefresh(); // a config reload may have invalidated the list since the last frame
            s.checkReal(FastCraftBookConfig.bool(FastCraftBookConfig.SHOW_ALL_RECIPES_IN_SURVIVAL),
                    "the hint button turns on showAllRecipesInSurvival");
            s.check(p.debugListSize() > 0, "the anvil recipe is listed after the hint button (" + p.debugListSize() + ")");
            p.debugSearch("");
            if (!FastCraftBookConfig.bool(FastCraftBookConfig.SHOW_ALL_RECIPES_IN_SURVIVAL)) {
                FastCraftBookConfig.set(FastCraftBookConfig.SHOW_ALL_RECIPES_IN_SURVIVAL, true); // synthetic run: no button
            }
            mc.player.closeContainer();
        });
        s.run("open inventory (show all)", mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
        s.step("inventory screen (show all)", 100, mc -> mc.gui.screen() instanceof InventoryScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(5);
        s.run("show all checks", mc -> {
            BookPanel p = panel();
            RecipeIndex idx = BookRuntime.index();
            boolean any3x3 = false;
            for (int i = 0; i < p.debugListSize(); i++) {
                any3x3 |= !RecipeIndex.bit(idx.fits2x2, p.debugEntryRecipe(i));
            }
            s.check(any3x3, "showAllRecipesInSurvival lists 3x3 recipes in the inventory (" + p.debugListSize() + ")");
            s.check(!p.debugEntryCraftable(0) || RecipeIndex.bit(idx.fits2x2, p.debugEntryRecipe(0)),
                    "3x3 recipes are not sorted in front as craftable in the inventory");
            s.screenshot(mc, "inventory-showall");
            FastCraftBookConfig.set(FastCraftBookConfig.SHOW_ALL_RECIPES_IN_SURVIVAL, false);
            mc.player.closeContainer();
        });

        // ---- furnace
        s.run("open furnace", mc -> DevTest.openBlock(mc, Blocks.FURNACE, -2));
        s.step("furnace screen", 100, mc -> mc.gui.screen() instanceof FurnaceScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(5);
        s.run("furnace checks", mc -> {
            BookPanel p = panel();
            Set<String> cats = categories(p);
            s.check(cats.contains("minecraft:smelting") && !cats.contains("minecraft:crafting"),
                    "furnace shows smelting, not crafting " + cats);
            int smeltable = 0;
            while (smeltable < 3 && p.debugEntryCraftable(smeltable)) smeltable++;
            s.check(smeltable == 3, "something smeltable is listed first, three entries deep (" + smeltable + ")");
            s.screenshot(mc, "furnace");
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.waitUpTo("furnace transfer done", 60, mc -> mc.player.containerMenu.getSlot(0).hasItem());
        s.run("furnace transfer", mc -> {
            s.check(mc.player.containerMenu.getSlot(0).hasItem(), "furnace input slot filled by transfer");
            mc.player.closeContainer();
        });

        // ---- brewing stand
        s.run("open brewing stand", mc -> DevTest.openBlock(mc, Blocks.BREWING_STAND, 4));
        s.step("brewing screen", 100, mc -> mc.gui.screen() instanceof BrewingStandScreen && panel() != null && panel().debugListSize() > 0);
        s.sleep(5);
        s.run("brewing checks", mc -> {
            BookPanel p = panel();
            s.check(categories(p).contains("minecraft:brewing"), "brewing stand shows brewing " + categories(p));
            s.check(p.debugEntryCraftable(0), "awkward potion (water + wart) craftable");
            s.screenshot(mc, "brewing");
            int[] c = p.debugCellCenter(0);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.waitUpTo("brewing transfer done", 60, mc -> mc.player.containerMenu.getSlot(3).hasItem()
                && mc.player.containerMenu.getSlot(0).hasItem());
        s.run("brewing transfer", mc -> {
            AbstractContainerMenu m = mc.player.containerMenu;
            s.check(m.getSlot(3).hasItem() && m.getSlot(0).hasItem(), "brewing stand: the ingredient slot and a bottle slot are filled by the transfer");
            mc.player.closeContainer();
        });

        // ---- client command
        s.run("pagesound command", mc -> mc.player.connection.sendCommand("fastcraftbook set pagesound minecraft:block.note_block.bell"));
        s.sleep(2);
        s.run("pagesound checks", mc -> {
            s.check(FastCraftBookConfig.string(FastCraftBookConfig.PAGE_FLIP_SOUND).equals("minecraft:block.note_block.bell"),
                    "/fastcraftbook set pagesound stores a valid sound");
            mc.player.connection.sendCommand("fastcraftbook set pagesound minecraft:no.such.sound");
        });
        s.sleep(2);
        s.run("pagesound invalid", mc -> {
            s.check(FastCraftBookConfig.string(FastCraftBookConfig.PAGE_FLIP_SOUND).equals("minecraft:block.note_block.bell"),
                    "an unknown sound id is rejected");
            mc.player.connection.sendCommand("fastcraftbook set pagesound default");
        });

        // ---- smithing table
        s.run("open smithing", mc -> DevTest.openBlock(mc, Blocks.SMITHING_TABLE, -4));
        s.step("smithing screen", 100, mc -> mc.gui.screen() instanceof SmithingScreen && panel() != null);
        s.sleep(5);
        s.run("smithing checks", mc -> {
            BookPanel p = panel();
            s.check(categories(p).contains("minecraft:smithing"), "smithing table shows smithing " + categories(p));
            s.log("smithing list size=" + p.debugListSize());
            s.screenshot(mc, "smithing");
            mc.player.closeContainer();
        });
        s.sleep(5);
    }

    /**
     * Groups of alternatives, with a pack-style extra recipe (devtest data: 2 oak logs -> 16
     * sticks) next to vanilla's planks -> 4 sticks; the test inventory has both.
     */
    static void alternatives(Scenario s) {
        int[] pos = {-1};
        int[] shown = {-1};
        int[] open = {0};
        s.run("search sticks", mc -> panel().debugSearch("stick"));
        s.sleep(2);
        s.run("hover stick group", mc -> {
            BookPanel p = panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 20); i++) {
                if (idx.recipeResultItem[p.debugEntryRecipe(i)] == id(Items.STICK) && p.debugEntryLength(i) > 1
                        && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, "a craftable stick entry with alternatives is listed");
            if (pos[0] < 0) return;
            shown[0] = p.debugDisplayedRecipe(pos[0]);
            String key = idx.recipeKey[shown[0]];
            s.check(key != null && key.endsWith("|minecraft:stick"),
                    "stick entry shows the item's own recipe, not the pack's extra one (" + key + ")");
            int[] c = p.debugCellCenter(pos[0]);
            DevTest.hover(mc, c[0], c[1]);
        });
        for (int k = 0; k < 8; k++) {
            s.sleep(1);
            s.run("sample popup", mc -> {
                if (pos[0] >= 0 && panel().debugPopupOpenFor(pos[0])) open[0]++;
            });
        }
        s.sleep(35); // longer than one rotation period
        s.run("popup and alternative checks", mc -> {
            BookPanel p = panel();
            s.check(open[0] == 8, "hover popup stays open while the entry is hovered (" + open[0] + "/8 ticks)");
            if (pos[0] < 0) return;
            s.check(p.debugDisplayedRecipe(pos[0]) == shown[0], "craftable entry keeps showing the same alternative");
            s.check(p.debugPopupOpenFor(pos[0]), "the alternatives popup is still open when the screenshot is taken");
            s.screenshot(mc, "crafting-alternatives-popup");
            int[] c = p.debugCellCenter(pos[0]);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.waitUpTo("stick transfer done", 60, mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            for (int i = 1; i <= 9; i++) if (menu.getSlot(i).hasItem()) return true;
            return false;
        });
        s.run("stick transfer", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            boolean logs = false;
            boolean planks = false;
            for (int i = 1; i <= 9; i++) {
                Item it = menu.getSlot(i).getItem().getItem();
                logs |= it == Items.OAK_LOG;
                planks |= menu.getSlot(i).getItem().is(net.minecraft.tags.ItemTags.PLANKS);
            }
            s.check(planks && !logs, "clicking the stick entry puts planks into the grid, not logs");
            DevTest.hover(mc, -100, -100);
            int[] c = panel().debugSearchClearCenter();
            DevTest.hover(mc, c[0], c[1]);
        });
        s.sleep(2);
        s.run("search clear button", mc -> {
            s.screenshot(mc, "search-clear");
            int[] c = panel().debugSearchClearCenter();
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            s.check(panel().debugSearchText().isEmpty(), "the x in the search field clears the search");
            DevTest.hover(mc, -100, -100);
            panel().debugSearch("");
        });
        s.sleep(2);
        // a recipe tooltip lies over the neighbouring cells: their icons and counts must stay below it
        s.run("tooltip over the grid: hover", mc -> {
            BookPanel p = panel();
            for (int i = 0; i < Math.min(p.debugListSize(), 8); i++) {
                int[] c = p.debugCellCenter(i);
                if (c != null && p.debugEntryLength(i) == 1) {
                    DevTest.hover(mc, c[0], c[1]);
                    return;
                }
            }
        });
        s.sleep(2);
        s.run("tooltip over the grid", mc -> {
            s.screenshot(mc, "crafting-tooltip");
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(2);
        // things the screen draws at its own depth over the side panel (the item on the cursor at +232,
        // vanilla's and JEI's tooltips at +400) must cover the book's icons; they did not while the panel
        // sat at +300 (icons at about +450)
        final int[] probe = {-1, -1};
        s.run("cursor item over the book: hover", mc -> {
            int[] c = panel().debugCellCenter(0);
            if (c == null) return;
            probe[0] = c[0];
            probe[1] = c[1];
            mc.player.containerMenu.setCarried(new net.minecraft.world.item.ItemStack(Items.WOOL.red()));
            DevTest.hover(mc, c[0], c[1]);
        });
        s.sleep(3);
        long[] pixel = {-1};
        s.run("cursor item over the book: read the pixel", mc -> {
            if (probe[0] < 0) {
                return;
            }
            double scale = mc.getWindow().getGuiScale();
            int px = (int) ((probe[0] + 2) * scale);
            int py = (int) ((probe[1] + 2) * scale);
            // since 1.21.5 the frame is read back asynchronously
            net.minecraft.client.Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
                try (img) {
                    pixel[0] = img.getPixel(px, py) & 0xFFFFFFFFL; // ARGB
                }
            });
        });
        s.step("cursor item over the book: pixel read", 40, mc -> probe[0] < 0 || pixel[0] >= 0);
        s.run("cursor item over the book", mc -> {
            if (probe[0] < 0 || pixel[0] < 0) {
                s.check(false, "a book cell to put the cursor item over");
                return;
            }
            int argb = (int) pixel[0];
            int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
            // red wool (shaded side: about 66/16/14) instead of the grey diorite icon under it
            s.check(r > 40 && r > 2 * gr && r > 2 * b,
                    "the item on the cursor is drawn over the book's icons (pixel r=" + r + " g=" + gr + " b=" + b + ")");
            s.screenshot(mc, "cursor-item-over-book");
            mc.player.containerMenu.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(2);
        // typing into the book's search field the way the keyboard does (on Fabric through the book's
        // invisible character forwarder, there is no event for typed characters)
        s.run("search field: click", mc -> {
            int[] c = panel().debugSearchBoxPoint();
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(2);
        s.run("search field: type", mc -> {
            s.check(panel().debugSearchFocused(), "a click focuses the search field");
            for (char ch : "torch".toCharArray()) {
                DevHooks.get().type(mc.gui.screen(), ch);
            }
        });
        s.sleep(3);
        s.run("search field: typed", mc -> {
            s.check(panel().debugSearchText().equals("torch"), "typed characters reach the search field ("
                    + panel().debugSearchText() + ")");
            panel().debugSearch("");
            int[] c = panel().debugSearchClearCenter();
            DevTest.click(mc, c[0] + 40, c[1] + 60, DevTest.LEFT); // somewhere in the book, away from the field
        });
        s.sleep(3);
    }

    /** Number of craftable entries among the first {@code n} of the list. */
    static int craftableAmongFirst(BookPanel p, int n) {
        int count = 0;
        for (int i = 0; i < Math.min(n, p.debugListSize()); i++) {
            if (p.debugEntryCraftable(i)) count++;
        }
        return count;
    }

    static BookPanel panel() {
        return BookController.panel();
    }

    static Set<String> categories(BookPanel p) {
        RecipeIndex idx = BookRuntime.index();
        Set<String> out = new HashSet<>();
        for (int c : p.debugStationCategories()) {
            out.add(idx.categoryUid[c]);
        }
        return out;
    }

    static int id(Item item) {
        return BuiltInRegistries.ITEM.getId(item);
    }

    static int countInInventory(Minecraft mc, int item) {
        int n = 0;
        for (var stack : mc.player.getInventory().getNonEquipmentItems()) {
            if (!stack.isEmpty() && id(stack.getItem()) == item) n += stack.getCount();
        }
        return n;
    }
}
