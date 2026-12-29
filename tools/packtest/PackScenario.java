package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.function.Consumer;

/**
 * Pack-test driver (tools/packtest; patch_copy.py copies it into a worktree copy, never into the mod): -Dfastcraftbook.devtest=pack.
 * Waits (long) for the index in a real modpack, then measures opens, page, search, cascade
 * at a crafting table, the inventory and a furnace, takes screenshots and quits.
 */
final class PackScenario {
    private PackScenario() {
    }

    private static long joined;

    static Scenario create() {
        Scenario s = new Scenario();
        joined = System.nanoTime();
        s.log("scenario=pack");
        PackLayout.loading(s);
        // big packs: JEI needs minutes after world join; wait up to 30 minutes
        s.step("wait for index", 20 * 60 * 30, mc -> BookRuntime.state() != null);
        s.run("index ready", mc -> {
            RecipeIndex idx = BookRuntime.index();
            s.log("index ready " + (System.nanoTime() - joined) / 1_000_000_000L + " s after world join: recipes="
                    + idx.recipeCount + " categories=" + idx.categoryCount() + " viewer=" + BookRuntime.viewer().id());
            s.log("dump: " + PackDump.write(mc));
            s.log(PackDumpExtra.variantMisses()); // N4
        });
        if (Boolean.getBoolean("fcbpack.dumpOnly")) {
            return s; // cache investigation: quit right after the dump
        }
        s.sleep(20 * 30); // let JEI, chunk loading and the integrated server settle
        PackLayout.sizes(s);
        PackLayout.searchAndVault(s);
        s.run("reset", mc -> {
            DevTest.cmd(mc, "clear @p");
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, false);
            FastCraftBookConfig.SPEC.save();
        });
        s.sleep(10);
        Scenarios.phase0(s);
        s.sleep(20);
        station(s, "crafting", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2), CraftingScreen.class, true);
        station(s, "inventory", mc -> mc.setScreen(new InventoryScreen(mc.player)), InventoryScreen.class, false);
        station(s, "furnace", mc -> DevTest.openBlock(mc, Blocks.FURNACE, 3), FurnaceScreen.class, false);
        s.run("mi11 start", mc -> Diagnostics.drain());
        for (int i = 0; i < 5; i++) {
            reopen(s, "crafting#" + i, mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2), CraftingScreen.class);
            reopen(s, "inventory#" + i, mc -> mc.setScreen(new InventoryScreen(mc.player)), InventoryScreen.class);
        }
        s.run("mi11 result", mc -> s.log("mi11 (10 alternating opens crafting/inventory): " + Diagnostics.drain()));
        mi8(s, "mi8");
        // a poor inventory: one of many item types, so most type-level candidates fail the exact check
        s.run("mi8b inventory", mc -> {
            DevTest.cmd(mc, "clear @p");
            for (String it : ("oak_planks spruce_planks birch_planks stick cobblestone stone iron_ingot gold_ingot copper_ingot diamond "
                    + "redstone coal string leather paper sugar wheat slime_ball glass sand gravel clay_ball brick quartz flint feather "
                    + "gunpowder bone bone_meal ender_pearl blaze_rod nether_wart lapis_lazuli emerald obsidian iron_nugget gold_nugget "
                    + "white_wool oak_log bamboo sugar_cane apple bread egg").split(" ")) {
                DevTest.cmd(mc, "give @p minecraft:" + it + " 1");
            }
        });
        s.sleep(20);
        mi8(s, "mi8b");
        s.run("diag at end", mc -> s.log("pack test done " + (System.nanoTime() - joined) / 1_000_000_000L + " s after world join"));
        return s;
    }

    /** M27 Mi8: page and exact.page with a mid-game inventory, intermediates depth 2, crafting table. */
    private static void mi8(Scenario s, String tag) {
        s.run(tag + " open", mc -> {
            Diagnostics.drain();
            DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2);
        });
        s.step(tag + " wait", 20 * 60, mc -> ready(mc, CraftingScreen.class));
        s.sleep(20);
        s.run(tag + " first frames", mc -> {
            BookPanel p = Scenarios.panel();
            int via = 0, craftable = 0, n = Math.min(p.debugListSize(), p.debugPageSize());
            for (int i = 0; i < n; i++) {
                if (p.debugEntryViaIntermediates(i)) via++;
                if (p.debugEntryCraftable(i)) craftable++;
            }
            s.log(tag + " crafting first frames: list=" + p.debugListSize() + " page=" + n + " craftable=" + craftable + " via=" + via
                    + " :: " + Diagnostics.drain());
        });
        for (int pg = 1; pg <= 6; pg++) {
            int page = pg;
            s.run(tag + " page " + pg, mc -> Scenarios.panel().debugSetPage(page));
            s.sleep(8);
        }
        s.run(tag + " paged", mc -> s.log(tag + " crafting paged 1..6: " + Diagnostics.drain()));
        s.run(tag + " counts change", mc -> DevTest.cmd(mc, "give @p minecraft:oak_planks 1"));
        s.sleep(15);
        s.run(tag + " counts result", mc -> s.log(tag + " after a count change: " + Diagnostics.drain()));
        s.run(tag + " types change", mc -> DevTest.cmd(mc, "give @p minecraft:amethyst_shard 1"));
        s.sleep(15);
        s.run(tag + " types result", mc -> s.log(tag + " after a type change: " + Diagnostics.drain()));
        s.run(tag + " craftable only on", mc -> {
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, true);
        });
        s.sleep(15);
        s.run(tag + " craftable only counts", mc -> {
            Diagnostics.drain();
            DevTest.cmd(mc, "give @p minecraft:oak_planks 1");
        });
        s.sleep(15);
        s.run(tag + " craftable only result", mc -> s.log(tag + " craftable only, after a count change: list="
                + Scenarios.panel().debugListSize() + " :: " + Diagnostics.drain()));
        s.run(tag + " craftable only off", mc -> FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, false));
        s.sleep(10);
        s.run(tag + " close", DevTest::closeContainer);
        s.sleep(10);
    }

    private static boolean ready(Minecraft mc, Class<? extends Screen> type) {
        BookPanel p = Scenarios.panel();
        return type.isInstance(mc.screen) && p != null && p.debugListSize() > 0;
    }

    private static void reopen(Scenario s, String name, Consumer<Minecraft> open, Class<? extends Screen> type) {
        long[] t = new long[1];
        s.run("open " + name, mc -> {
            t[0] = System.nanoTime();
            open.accept(mc);
        });
        s.step("wait " + name, 20 * 60, mc -> ready(mc, type));
        s.run("opened " + name, mc -> s.log("open " + name + ": list ready after " + Diagnostics.ms(System.nanoTime() - t[0])
                + "ms (incl. server round trip and ticks), list=" + Scenarios.panel().debugListSize()));
        s.sleep(10);
        s.run("close " + name, DevTest::closeContainer);
        s.sleep(10);
    }

    private static void station(Scenario s, String name, Consumer<Minecraft> open, Class<? extends Screen> type, boolean perf) {
        s.run("open " + name, open);
        s.step("wait " + name, 20 * 120, mc -> ready(mc, type));
        s.sleep(20);
        s.run(name + " checks", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            int n = p.debugListSize();
            int page = Math.min(n, p.debugPageSize());
            int craftable = 0;
            StringBuilder first = new StringBuilder();
            for (int i = 0; i < page; i++) {
                if (p.debugEntryCraftable(i)) craftable++;
                if (i < 8) first.append(i == 0 ? "" : ", ").append(idx.recipeSearchName[p.debugEntryRecipe(i)]);
            }
            s.check(p.debugIsActive(), name + ": side panel active");
            s.check(n > 0, name + ": book lists recipes (" + n + ")");
            s.log(name + ": list=" + n + " categories=" + p.debugStationCategories().length + " transfer="
                    + p.debugStationTransfer() + " craftableOnFirstPage=" + craftable + "/" + page + " first=[" + first + "]");
            s.screenshot(mc, "pack-" + name);
        });
        if (perf) {
            s.run(name + " perf", mc -> {
                BookPanel p = Scenarios.panel();
                long open1 = Long.MAX_VALUE, page = Long.MAX_VALUE, search = Long.MAX_VALUE, search1 = Long.MAX_VALUE;
                for (int round = 0; round < 5; round++) {
                    open1 = Math.min(open1, p.debugMeasureOpen());
                    page = Math.min(page, p.debugMeasurePage());
                    search1 = Math.min(search1, p.debugMeasureSearch("i"));
                    search = Math.min(search, p.debugMeasureSearch("ir"));
                    p.debugSearch("");
                }
                s.log("perf " + name + ": list=" + p.debugListSize() + " open=" + Diagnostics.ms(open1) + "ms page="
                        + Diagnostics.ms(page) + "ms search(first key)=" + Diagnostics.ms(search1) + "ms search(next key)="
                        + Diagnostics.ms(search) + "ms candidates=" + BookRuntime.state().candidateCount());
                s.check(open1 < 5_000_000L, "open < 5ms");
                s.check(page < 2_000_000L, "page < 2ms");
                s.check(search1 < 20_000_000L && search < 20_000_000L, "search < 20ms");
                long[] co = p.debugMeasureCraftableOnly();
                s.log("perf " + name + ": craftable only list build=" + Diagnostics.ms(co[0]) + "ms entries=" + co[1]);
                char tag = org.overengineer.fastcraftbook.search.ItemSearch.syntax().tag();
                char mod = org.overengineer.fastcraftbook.search.ItemSearch.syntax().mod();
                for (String q : new String[]{"iron", "iron ingot", mod + "minecraft", tag + "planks", "-iron", "iron|gold"}) {
                    long t = p.debugMeasureSearch(q);
                    s.log("perf " + name + ": search '" + q + "' " + Diagnostics.ms(t) + "ms -> " + p.debugListSize());
                }
                p.debugSearch("iron");
            });
            s.sleep(5);
            s.run(name + " search shot", mc -> s.screenshot(mc, "pack-" + name + "-search-iron"));
            long[] tt = new long[1];
            s.run(name + " tooltip search", mc -> {
                char tip = org.overengineer.fastcraftbook.search.ItemSearch.syntax().tooltip();
                tt[0] = System.nanoTime();
                Scenarios.panel().debugSearch(tip + "energy");
            });
            s.step(name + " tooltips read", 20 * 300, mc -> !Scenarios.panel().debugSearchPending());
            s.run(name + " tooltip result", mc -> {
                Scenarios.panel().debugSearch(Scenarios.panel().debugSearchText() + " "); // re-run now that tooltips exist
                s.log("perf " + name + ": tooltip search ready after " + (System.nanoTime() - tt[0]) / 1_000_000L
                        + " ms (sliced, client ticks) -> " + Scenarios.panel().debugListSize());
                long t = Scenarios.panel().debugMeasureSearch(
                        org.overengineer.fastcraftbook.search.ItemSearch.syntax().tooltip() + "energy");
                s.log("perf " + name + ": tooltip search (tooltips cached) " + Diagnostics.ms(t) + "ms -> "
                        + Scenarios.panel().debugListSize());
                Scenarios.panel().debugSearch("");
                Scenarios.panel().debugSetFullscreen(true);
            });
            s.sleep(10);
            s.run(name + " fullscreen shot", mc -> {
                s.screenshot(mc, "pack-" + name + "-fullscreen");
            });
            s.sleep(5);
            s.run(name + " fullscreen off", mc -> Scenarios.panel().debugSetFullscreen(false));
            s.sleep(5);
        }
        s.run("close " + name, DevTest::closeContainer);
        s.sleep(20);
    }
}
