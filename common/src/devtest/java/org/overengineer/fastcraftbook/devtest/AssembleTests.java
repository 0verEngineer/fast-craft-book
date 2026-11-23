package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.ResultStacks;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/**
 * M20: a recipe whose result depends on its ingredients ({@link MaterialVariantRecipe}: any of stone bricks,
 * cobblestone, granite plus an amethyst shard gives the wall of that stone; its fixed example result is the
 * stone brick wall). With cobblestone in the inventory the book shows the cobblestone wall, and crafting gives
 * the same; not craftable, it shows the example.
 */
final class AssembleTests {
    private AssembleTests() {
    }

    static void add(Scenario s) {
        s.run("assemble: inventory", mc -> {
            DevTest.closeContainer(mc);
            cmd(mc, "clear @p");
            cmd(mc, "give @p minecraft:cobblestone 2");
        });
        // exactly the given cobblestone and nothing else: 18 cobblestone here (16 left over from the order test) was
        // a server task that ran before the order test's close had reached the server (see DevTest.onServer)
        int[] waited = {0};
        s.step("assemble: inventory arrived", 200, mc -> {
            var inv = mc.player.getInventory();
            int stacks = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                stacks += inv.getItem(i).isEmpty() ? 0 : 1;
            }
            boolean ok = stacks == 1 && inv.countItem(Items.COBBLESTONE) == 2;
            if (!ok && ++waited[0] == 150) {
                var server = mc.getSingleplayerServer();
                s.log("  assemble: still waiting, client:" + contents(inv) + " server:"
                        + contents(server.getPlayerList().getPlayers().get(0).getInventory()));
            }
            return ok;
        });
        s.sleep(5);
        s.run("assemble: open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("assemble: screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
        int[] recipe = {-1};
        s.run("assemble: not craftable shows the example", mc -> {
            RecipeIndex idx = BookRuntime.index();
            recipe[0] = find(idx);
            if (recipe[0] < 0) {
                s.check(false, "the test recipe " + MaterialVariantRecipe.RECIPE_ID + " is in the index");
                return;
            }
            ItemStack example = ResultStacks.get(idx, recipe[0]);
            s.check(example.is(Items.STONE_BRICK_WALL), "the test recipe's example result is the stone brick wall ("
                    + example + ")");
            ItemStack shown = ResultStacks.shown(idx, recipe[0]);
            s.check(shown.is(Items.STONE_BRICK_WALL), "not craftable: the book shows the example result (" + shown + ")");
            cmd(mc, "give @p minecraft:amethyst_shard 2");
        });
        s.step("assemble: shard arrived", 100, mc -> mc.player.getInventory().countItem(Items.AMETHYST_SHARD) == 2);
        s.sleep(5);
        int[] position = {-1};
        s.run("assemble: craftable shows the real result", mc -> {
            if (recipe[0] < 0) return;
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            p.debugSearch("wall");
            for (int i = 0; i < Math.min(p.debugListSize(), p.debugPageSize()); i++) {
                if (p.debugDisplayedRecipe(i) == recipe[0]) position[0] = i;
            }
            s.check(position[0] >= 0, "the craftable test recipe is shown on the first page of 'wall' (" + position[0] + ")");
            ItemStack shown = ResultStacks.shown(idx, recipe[0]);
            s.check(shown.is(Items.COBBLESTONE_WALL) && shown.getCount() == 2,
                    "with cobblestone the book shows the assembled result, the cobblestone wall (" + shown + ")");
            s.check(ResultStacks.get(idx, recipe[0]).is(Items.STONE_BRICK_WALL), "the example result is unchanged");
            s.screenshot(mc, "crafting-assembled");
        });
        s.run("assemble: click", mc -> {
            if (position[0] < 0) return;
            int[] c = Scenarios.panel().debugCellCenter(position[0]);
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(10);
        s.run("assemble: crafting gives the same", mc -> {
            if (position[0] < 0) return;
            ItemStack result = mc.player.containerMenu.getSlot(0).getItem();
            s.checkReal(result.is(Items.COBBLESTONE_WALL), "the crafting result is the cobblestone wall the book shows ("
                    + BuiltInRegistries.ITEM.getKey(result.getItem()) + ")");
            Scenarios.panel().debugSearch("");
            mc.player.closeContainer();
            cmd(mc, "clear @p");
        });
        s.sleep(5);
    }

    private static String contents(net.minecraft.world.Container inv) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty()) {
                sb.append(' ').append(i).append('=').append(st.getCount()).append(BuiltInRegistries.ITEM.getKey(st.getItem()).getPath());
            }
        }
        return sb.toString();
    }

    private static int find(RecipeIndex idx) {
        String suffix = "|" + MaterialVariantRecipe.RECIPE_ID;
        for (int r = 0; r < idx.recipeCount; r++) {
            String k = idx.recipeKey[r];
            if (k != null && k.endsWith(suffix)) {
                return r;
            }
        }
        return -1;
    }
}
