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
        // many producers for the intermediate: five string recipes from wool (devtest data, in the
        // minecraft namespace, so they are tried first) that cannot work, and phantom membrane -> 2
        // string (devtest data, a stand-in for a modded silk -> string recipe) that can
        // the lead takes 5 string since 1.21.6 (no slime ball): 3 membranes make 6
        manyProducers(s, "lead", "minecraft:lead", "lead", "minecraft:phantom_membrane 3");
        if (org.overengineer.fastcraftbook.platform.Platform.get().isModLoaded("sophisticatedbackpacks")) {
            // a custom recipe type with tag ingredients: 4 #c:strings, 4 #c:leathers, #c:chests/wooden
            manyProducers(s, "backpack", "sophisticatedbackpacks:backpack", "backpack", "minecraft:phantom_membrane 2",
                    "minecraft:leather 4", "minecraft:chest 1");
        }
    }

    /** Instant craft on: the target is listed via intermediates and one click crafts it, string from membrane. */
    private static void manyProducers(Scenario s, String name, String target, String search, String... give) {
        String n = "intermediates (" + name + ")";
        int targetId = BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(target)));
        int[] pos = {-1};
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, true);
        });
        s.step(n + ": screen closed", 40, mc -> mc.gui.screen() == null);
        s.run(n + ": inventory", mc -> {
            cmd(mc, "clear @p");
            for (String g : give) {
                cmd(mc, "give @p " + g);
            }
        });
        s.step(n + ": inventory arrived", 40, mc -> inventoryHas(mc, give));
        s.run(n + ": open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step(n + ": crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.run(n + ": search", mc -> Scenarios.panel().debugSearch(search));
        s.step(n + ": the target is listed", 60, mc -> find(Scenarios.panel(), targetId) >= 0);
        s.run(n + ": marked", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                if (idx.recipeResultItem[p.debugDisplayedRecipe(i)] == targetId) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0 && p.debugEntryViaIntermediates(pos[0]),
                    n + ": craftable via intermediates although the working string recipe comes after five that cannot work");
            if (pos[0] < 0 || !p.debugEntryViaIntermediates(pos[0])) {
                for (int i = 0; i < Math.min(p.debugListSize(), 6); i++) {
                    int r = p.debugDisplayedRecipe(i);
                    s.log("  " + n + " entry " + i + ": " + idx.recipeKey[r] + " craftable=" + p.debugEntryCraftable(i)
                            + " via=" + p.debugEntryViaIntermediates(i));
                }
            }
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(n + ": the craft is done", 300, mc -> {
            var inv = mc.player.getInventory();
            return inv.countItem(Items.PHANTOM_MEMBRANE) == 0 && countNamed(mc, target) > 0;
        });
        s.run(n + ": result", mc -> {
            var inv = mc.player.getInventory();
            int made = 0;
            for (var stack : inv.getNonEquipmentItems()) {
                if (!stack.isEmpty() && BuiltInRegistries.ITEM.getId(stack.getItem()) == targetId) {
                    made += stack.getCount();
                }
            }
            s.checkReal(made > 0 && inv.countItem(Items.PHANTOM_MEMBRANE) == 0,
                    n + ": a click crafted string from all membranes and then the " + name + " (" + made + ")");
            Scenarios.panel().debugSearch("");
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, false);
        });
        s.sleep(3);
    }

    /** The position of an entry whose displayed recipe makes the item, among the first ten, or -1. */
    private static int find(BookPanel p, int item) {
        RecipeIndex idx = BookRuntime.index();
        for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
            if (idx.recipeResultItem[p.debugDisplayedRecipe(i)] == item) {
                return i;
            }
        }
        return -1;
    }

    private static int findTorch(BookPanel p) {
        RecipeIndex idx = BookRuntime.index();
        for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
            int r = p.debugDisplayedRecipe(i);
            if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.TORCH)
                    && idx.recipeKey[r] != null && idx.recipeKey[r].endsWith("|minecraft:torch")) {
                return i;
            }
        }
        return -1;
    }

    /** How many of the item with this registry name ("minecraft:leather") the client's inventory holds. */
    private static int countNamed(net.minecraft.client.Minecraft mc, String name) {
        var inv = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var stack = inv.getItem(i);
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(name)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    /** Whether the client's inventory holds everything of the {@code give} arguments ("minecraft:leather 4"). */
    private static boolean inventoryHas(net.minecraft.client.Minecraft mc, String[] give) {
        for (String g : give) {
            String[] parts = g.split(" ");
            int want = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
            if (countNamed(mc, parts[0]) < want) {
                return false;
            }
        }
        return true;
    }

    private static void run(Scenario s, boolean instant) {
        String n = instant ? "intermediates (instant craft)" : "intermediates";
        int[] pos = {-1};
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, instant);
        });
        s.step(n + ": screen closed", 40, mc -> mc.gui.screen() == null);
        s.run(n + ": inventory", mc -> {
            cmd(mc, "clear @p");
            cmd(mc, "give @p minecraft:oak_log 1");
            cmd(mc, "give @p minecraft:coal 1");
        });
        s.waitUpTo(n + ": inventory arrived", 40, mc -> mc.player.getInventory().countItem(Items.OAK_LOG) == 1
                && mc.player.getInventory().countItem(Items.COAL) == 1);
        s.run(n + ": open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step(n + ": crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.run(n + ": search", mc -> Scenarios.panel().debugSearch("torch"));
        s.waitUpTo(n + ": torch listed", 30, mc -> findTorch(Scenarios.panel()) >= 0);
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
            s.checkCleanList(pos[0] >= 0, n + ": torch listed");
            s.checkCleanList(pos[0] >= 0 && !p.debugEntryCraftable(pos[0]) && p.debugEntryViaIntermediates(pos[0]),
                    n + ": torch craftable via intermediates (log -> planks -> sticks)");
            if (!instant) {
                s.screenshot(mc, "intermediates");
            }
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(n + ": the craft is done", 200, mc -> {
            var inv = mc.player.getInventory();
            return instant ? inv.countItem(Items.TORCH) == 4 && inv.countItem(Items.OAK_LOG) == 0
                    : inv.countItem(Items.STICK) == 3 && mc.player.containerMenu.getSlot(0).getItem().is(Items.TORCH);
        });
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
