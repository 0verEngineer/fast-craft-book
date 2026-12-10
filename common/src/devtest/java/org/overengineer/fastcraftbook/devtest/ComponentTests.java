package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.feature.ResultCheck;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/**
 * M35. Test recipe {@code fcbtest:component_swap} (loader specific data: a components ingredient, NeoForge's
 * {@code neoforge:components} or Fabric API's {@code fabric:components}): a stick named "FCB Alpha" becomes a stick
 * named "FCB Beta". Same shape as BettaCraft's tank style recipes, with an item no viewer has a subtype for.
 * <ul>
 *   <li>Part A: with only a "FCB Beta" stick in the inventory the entry is not craftable, with an "FCB Alpha" one it is
 *       (the index asks for the variant; before, the ingredient counted as always satisfied).</li>
 *   <li>Part B: instant craft takes a result only when it carries the components the expected result declares.
 *       The expected result is forced with {@link ResultCheck#debugExpected}: another variant (not taken, stays in the
 *       grid), the real one and a plain stick (components added by the recipe, taken).</li>
 * </ul>
 */
final class ComponentTests {
    private static final String RECIPE = "fcbtest:component_swap";

    /**
     * What the recipe's result looks like: Fabric API 1.20.1 reads no NBT for a recipe's result from data (vanilla's
     * result parser has none, Forge patches it in), so there the result is a plain stick, not "FCB Beta".
     */
    private static String search = "fcb beta";
    private static String resultName = "FCB Beta";

    private ComponentTests() {
    }

    private static ItemStack named(String name) {
        ItemStack s = new ItemStack(Items.STICK);
        s.setHoverName(Component.literal(name));
        return s;
    }

    private static int find(RecipeIndex idx) {
        String suffix = "|" + RECIPE;
        for (int r = 0; r < idx.recipeCount; r++) {
            String k = idx.recipeKey[r];
            if (k != null && k.endsWith(suffix)) {
                return r;
            }
        }
        return -1;
    }

    private static int sticks(net.minecraft.client.Minecraft mc, String name) {
        int n = 0;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(Items.STICK) && (name == null ? !st.hasCustomHoverName()
                    : st.hasCustomHoverName() && name.equals(st.getHoverName().getString()))) {
                n += st.getCount();
            }
        }
        return n;
    }

    /** Position of the test recipe among the shown entries (search "fcb beta"), or -1. */
    private static int position(BookPanel p, int recipe) {
        p.debugSearch(search);
        p.debugRefresh();
        // a search for "stick" (a plain result) matches more entries than a page holds: look through the list
        for (int i = 0; i < Math.min(p.debugListSize(), 400); i++) {
            // an entry groups the recipes with the same result (a plain stick: with the other stick recipes)
            for (int k = 0; k < p.debugEntryLength(i); k++) {
                if (p.debugEntryMember(i, k) == recipe) {
                    p.debugSetPage(i / p.debugPageSize());
                    return i;
                }
            }
        }
        return -1;
    }

    private static void give(Scenario s, String label, String item, Runnable then) {
        s.run("components: " + label, mc -> {
            DevTest.closeContainer(mc);
            cmd(mc, "clear @p");
            cmd(mc, "give @p " + item);
        });
    }

    static void add(Scenario s) {
        int[] recipe = {-1};
        int[] pos = {-1};
        // REI's own handler refuses to place a stack with other components than its display's ("not enough materials");
        // then there is nothing to take and Part B has nothing to check with that viewer
        boolean[] noTransfer = {false};
        // ---- Part A
        give(s, "inventory with a Beta stick only", "minecraft:stick{display:{Name:'{\"text\":\"FCB Beta\"}'}}", null);
        s.step("components: Beta arrived", 200, mc -> sticks(mc, "FCB Beta") == 1);
        s.sleep(5);
        s.run("components: open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("components: screen", 100, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
        s.run("components: only another variant, not craftable", mc -> {
            recipe[0] = find(BookRuntime.index());
            s.check(recipe[0] >= 0, "the test recipe " + RECIPE + " is in the index");
            if (recipe[0] < 0) return;
            boolean named = BookRuntime.index().recipeSearchName[recipe[0]].contains("fcb beta");
            search = named ? "fcb beta" : "stick";
            resultName = named ? "FCB Beta" : null;
            s.log("components: the recipe's result is " + (named ? "a named stick" : "a plain stick"));
            pos[0] = position(Scenarios.panel(), recipe[0]);
            s.check(pos[0] >= 0, "the test recipe is listed under 'fcb beta' (" + pos[0] + ")");
            s.check(pos[0] >= 0 && !Scenarios.panel().debugEntryCraftable(pos[0]),
                    "a stick named Beta does not make the Alpha-to-Beta recipe craftable");
            cmd(mc, "give @p minecraft:stick{display:{Name:'{\"text\":\"FCB Alpha\"}'}}");
        });
        s.step("components: Alpha arrived", 100, mc -> sticks(mc, "FCB Alpha") == 1);
        s.sleep(10);
        s.run("components: the right variant, craftable", mc -> {
            if (recipe[0] < 0) return;
            BookPanel p = Scenarios.panel();
            p.debugSearch("");
            pos[0] = position(p, recipe[0]);
            s.check(pos[0] >= 0 && p.debugEntryCraftable(pos[0]), "with a stick named Alpha the recipe is craftable (" + pos[0] + ")");
            p.debugSearch("");
        });

        // ---- Part B
        for (int variant = 0; variant < 4; variant++) {
            int v = variant;
            // 0: expected another variant (Gamma): not taken; 1: the recipe's own expectation: taken;
            // 2: plain stick expected (the recipe adds components): taken; 3: another item expected: not taken
            s.run("components: instant craft " + v + " setup", mc -> {
                mc.player.closeContainer();
                cmd(mc, "clear @p");
                FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT);
                cmd(mc, "give @p minecraft:stick{display:{Name:'{\"text\":\"FCB Alpha\"}'}}");
                ResultCheck.debugExpected = switch (v) {
                    case 0 -> named("FCB Gamma");
                    case 2 -> new ItemStack(Items.STICK);
                    case 3 -> new ItemStack(Items.STONE_BUTTON);
                    default -> null;
                };
            });
            s.step("components: instant craft " + v + " inventory", 200, mc -> sticks(mc, "FCB Alpha") == 1
                    && sticks(mc, resultName) == 0);
            s.sleep(3);
            s.run("components: instant craft " + v + " open", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
            s.step("components: instant craft " + v + " screen", 100, mc -> mc.screen instanceof CraftingScreen
                    && Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0);
            s.sleep(5);
            s.run("components: instant craft " + v + " click", mc -> {
                if (recipe[0] < 0) return;
                BookPanel p = Scenarios.panel();
                int at = position(p, recipe[0]);
                s.check(at >= 0 && p.debugEntryCraftable(at), "instant craft " + v + ": the entry is craftable (" + at + ")");
                if (at < 0) return;
                noTransfer[0] = org.overengineer.fastcraftbook.transfer.TransferService.transfer(mc.screen instanceof CraftingScreen cs ? cs : null,
                        recipe[0], false, false) != org.overengineer.fastcraftbook.transfer.TransferService.Result.TRANSFERRED;
                if (noTransfer[0]) {
                    s.log("SKIP instant craft " + v + " (" + BookRuntime.viewer().id() + " refuses to place the Alpha stick)");
                    return;
                }
                int[] c = p.debugCellCenter(at % p.debugPageSize());
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            });
            boolean taken = v == 1 || v == 2;
            s.waitUpTo("components: instant craft " + v + " done", 60, mc -> taken ? sticks(mc, resultName) == 1
                    : mc.player.containerMenu.getSlot(0).hasItem() && !InstantCraftManager.armed());
            s.sleep(taken ? 2 : 25); // a wrongly taken result would arrive in this time
            s.run("components: instant craft " + v + " result", mc -> {
                if (noTransfer[0]) {
                    ResultCheck.debugExpected = null;
                    FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
                    return;
                }
                ItemStack grid = mc.player.containerMenu.getSlot(0).getItem();
                if (taken) {
                    s.checkReal(sticks(mc, resultName) == 1 && grid.isEmpty(),
                            "instant craft " + v + ": the Beta stick was taken into the inventory (grid: " + grid + ")");
                } else {
                    s.checkReal(sticks(mc, resultName) == 0 && grid.is(Items.STICK) && grid.hasCustomHoverName() == (resultName != null),
                            "instant craft " + v + ": the result does not match what the entry promises and stays in the grid (grid: "
                                    + grid + ", inventory result sticks: " + sticks(mc, resultName) + ")");
                    s.check(!InstantCraftManager.armed(), "instant craft " + v + ": it stopped");
                }
                ResultCheck.debugExpected = null;
                FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            });
        }
        s.run("components: clean up", mc -> {
            ResultCheck.debugExpected = null;
            Scenarios.panel().debugSearch("");
            mc.player.closeContainer();
            cmd(mc, "clear @p");
        });
        s.sleep(5);
    }
}
