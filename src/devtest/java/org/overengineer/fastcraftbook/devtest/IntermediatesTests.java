package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/**
 * Crafting intermediates (M02): with one oak log and one coal the torch is two levels away
 * (log -> planks -> sticks). It must be listed with the colored border, and a click must craft
 * planks and sticks and then fill the grid (instant craft off) or craft the torches (on).
 */
final class IntermediatesTests {
    private IntermediatesTests() {
    }

    static void add(Scenario s) {
        run(s, false);
        run(s, true);
    }

    private static void run(Scenario s, boolean instant) {
        String n = instant ? "intermediates (instant craft)" : "intermediates";
        int[] pos = {-1};
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, instant);
        });
        s.sleep(5);
        s.run(n + ": inventory", mc -> {
            cmd(mc, "clear @p");
            cmd(mc, "give @p minecraft:oak_log 1");
            cmd(mc, "give @p minecraft:coal 1");
        });
        s.sleep(10);
        s.run(n + ": open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step(n + ": crafting screen", 100, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.run(n + ": search", mc -> Scenarios.panel().debugSearch("torch"));
        s.sleep(5);
        s.run(n + ": torch marked", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                int r = p.debugDisplayedRecipe(i);
                if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.TORCH)
                        && idx.recipeKey[r] != null && idx.recipeKey[r].endsWith("|minecraft:torch")) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, n + ": torch listed");
            s.check(pos[0] >= 0 && !p.debugEntryCraftable(pos[0]) && p.debugEntryViaIntermediates(pos[0]),
                    n + ": torch craftable via intermediates (log -> planks -> sticks)");
            if (!instant) {
                s.screenshot(mc, "intermediates");
            }
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], 0);
            }
        });
        s.sleep(80);
        s.run(n + ": result", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            var inv = mc.player.getInventory();
            int logs = inv.countItem(Items.OAK_LOG);
            int planks = inv.countItem(Items.OAK_PLANKS);
            int sticks = inv.countItem(Items.STICK);
            int torches = inv.countItem(Items.TORCH);
            s.log(n + ": logs=" + logs + " planks=" + planks + " sticks=" + sticks + " torches=" + torches
                    + " result slot=" + menu.getSlot(0).getItem());
            if (instant) {
                s.checkReal(torches == 4 && logs == 0, n + ": a click crafted planks, sticks and 4 torches");
            } else {
                s.checkReal(logs == 0 && planks == 2 && sticks == 3 && menu.getSlot(0).getItem().is(Items.TORCH),
                        n + ": a click crafted planks and sticks and put the torch into the grid");
            }
            Scenarios.panel().debugSearch("");
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, false);
        });
        s.sleep(3);
    }
}
