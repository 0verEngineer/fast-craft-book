package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/**
 * Items in machine slots (M03), at a furnace without fuel (nothing smelts during the test):
 * a transferred ingredient in the input slot keeps its recipe craftable, and a result in the
 * output slot makes recipes that use it craftable; a click moves the output into the inventory
 * and then transfers.
 */
final class MachineSlotTests {
    private static final int DX = -3;

    private MachineSlotTests() {
    }

    static void add(Scenario s) {
        int[] stone = {-1};
        int[] smooth = {-1};
        s.run("machine slots: reset", mc -> mc.player.closeContainer());
        s.sleep(5);
        s.run("machine slots: inventory", mc -> {
            cmd(mc, "clear @p");
            cmd(mc, "give @p minecraft:cobblestone 1");
        });
        s.step("machine slots: inventory arrived", 600, mc -> mc.player.getInventory().countItem(Items.COBBLESTONE) == 1
                && mc.player.getInventory().countItem(Items.STONE) == 0);
        s.run("machine slots: open furnace", mc -> DevTest.openBlock(mc, Blocks.FURNACE, DX));
        s.step("machine slots: furnace screen", 100, mc -> mc.screen instanceof FurnaceScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.run("machine slots: find recipes", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSearch("stone");
        });
        s.step("machine slots: stone listed", 60, mc -> find(Scenarios.panel(), Items.STONE) >= 0);
        s.run("machine slots: transfer the only cobblestone", mc -> {
            BookPanel p = Scenarios.panel();
            stone[0] = find(p, Items.STONE);
            s.check(stone[0] >= 0 && p.debugEntryCraftable(stone[0]), "machine slots: stone smeltable from the cobblestone");
            if (stone[0] >= 0) {
                int[] c = p.debugCellCenter(stone[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.step("machine slots: the cobblestone is in the input slot", 60, mc -> mc.player.containerMenu.getSlot(0).getItem().is(Items.COBBLESTONE));
        s.run("machine slots: input slot counts", mc -> {
            BookPanel p = Scenarios.panel();
            AbstractContainerMenu menu = mc.player.containerMenu;
            s.check(menu.getSlot(0).getItem().is(Items.COBBLESTONE) && mc.player.getInventory().countItem(Items.COBBLESTONE) == 0,
                    "machine slots: the cobblestone went into the input slot (input " + menu.getSlot(0).getItem() + ", cobblestone left "
                            + mc.player.getInventory().countItem(Items.COBBLESTONE) + ")");
            int pos = find(p, Items.STONE);
            s.check(pos >= 0 && p.debugEntryCraftable(pos), "machine slots: stone stays craftable while its ingredient is in the machine");
            // a finished result in the output slot
            server(mc, (level, at) -> {
                if (level.getBlockEntity(at) instanceof AbstractFurnaceBlockEntity f) {
                    f.setItem(2, new ItemStack(Items.STONE, 4));
                }
            });
        });
        s.step("machine slots: the output arrived", 60, mc -> mc.player.containerMenu.getSlot(2).getItem().is(Items.STONE)
                && find(Scenarios.panel(), Items.SMOOTH_STONE) >= 0);
        s.run("machine slots: output slot counts", mc -> {
            BookPanel p = Scenarios.panel();
            smooth[0] = find(p, Items.SMOOTH_STONE);
            s.check(mc.player.containerMenu.getSlot(2).getItem().is(Items.STONE), "machine slots: stone in the output slot");
            s.check(smooth[0] >= 0 && p.debugEntryCraftable(smooth[0]),
                    "machine slots: smooth stone craftable from the stone in the output slot");
            s.screenshot(mc, "machine-slots");
            if (smooth[0] >= 0) {
                int[] c = p.debugCellCenter(smooth[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo("machine slots: the chain is done", 100, mc -> mc.player.containerMenu.getSlot(0).getItem().is(Items.STONE)
                && !mc.player.containerMenu.getSlot(2).hasItem());
        s.run("machine slots: output moved, then transferred", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            s.log("machine slots: input=" + menu.getSlot(0).getItem() + " output=" + menu.getSlot(2).getItem()
                    + " inventory stone=" + mc.player.getInventory().countItem(Items.STONE)
                    + " cobblestone=" + mc.player.getInventory().countItem(Items.COBBLESTONE));
            s.checkReal(menu.getSlot(0).getItem().is(Items.STONE) && !menu.getSlot(2).hasItem(),
                    "machine slots: the output went to the inventory and the stone into the input slot");
            Scenarios.panel().debugSearch("");
        });
        s.sleep(3);
    }

    private static int find(BookPanel p, Item result) {
        RecipeIndex idx = BookRuntime.index();
        int id = BuiltInRegistries.ITEM.getId(result);
        for (int i = 0; i < Math.min(p.debugListSize(), 20); i++) {
            if (idx.recipeResultItem[p.debugDisplayedRecipe(i)] == id) {
                return i;
            }
        }
        return -1;
    }

    private static void server(net.minecraft.client.Minecraft mc,
                               java.util.function.BiConsumer<net.minecraft.server.level.ServerLevel, BlockPos> action) {
        DevTest.onServer(mc, p -> action.accept(p.serverLevel(), p.blockPosition().offset(DX, 0, 2)));
    }
}
