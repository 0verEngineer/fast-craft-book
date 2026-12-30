package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.ChainCrafter;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.feature.StackCrafter;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/**
 * Crafting intermediates (M02): with one oak log and one coal the torch is two levels away
 * (log -> planks -> sticks). It must be listed with the colored border, and a click must craft
 * planks and sticks and then fill the grid (instant craft "intermediates") or craft the torches (instant); with the
 * switch off (M32) nothing is crafted and the first missing intermediate, the planks, waits in the grid.
 */
final class IntermediatesTests {
    private IntermediatesTests() {
    }

    static void add(Scenario s) {
        run(s, Mode.INTERMEDIATES);
        run(s, Mode.INSTANT);
        run(s, Mode.OFF);
        conversions(s);
        missingTooltip(s);
        shiftAmount(s, "one stack", 64, "oak planks", Items.OAK_PLANKS, 64, Items.OAK_LOG, 24, "minecraft:oak_log 40");
        shiftAmount(s, "10 items", 10, "oak planks", Items.OAK_PLANKS, 8, Items.OAK_LOG, 38, "minecraft:oak_log 40");
        shiftAmount(s, "no limit", 0, "oak planks", Items.OAK_PLANKS, 160, Items.OAK_LOG, 0, "minecraft:oak_log 40");
        shiftAmount(s, "too few logs", 64, "oak planks", Items.OAK_PLANKS, 20, Items.OAK_LOG, 0, "minecraft:oak_log 5");
        // pearls stack to 16: the grid is filled three times
        shiftAmount(s, "several grids", 40, "eye of ender", Items.ENDER_EYE, 40, Items.ENDER_PEARL, 8,
                "minecraft:ender_pearl 48", "minecraft:blaze_powder 64");
        shiftAmount(s, "via intermediates", 8, "torch", Items.TORCH, 8, Items.COAL, 2, "minecraft:oak_log 4", "minecraft:coal 4");
        // the mouse wheel over a recipe: 1 = Ctrl, 16 = Shift, negative = down, 0 = no key; the instant craft switch is off, except
        // for "steps", which clicks with Shift still held
        amount(s, "steps", 1, 16, "oak planks", Items.OAK_PLANKS, new int[]{1, 1, 16, -1, 0}, 24, 24, Items.OAK_LOG, 34, "minecraft:oak_log 40");
        amount(s, "all there is", 1, 16, "oak planks", Items.OAK_PLANKS, new int[]{16, 16, 16}, 20, 20, Items.OAK_LOG, 0, "minecraft:oak_log 5");
        amount(s, "other steps", 5, 10, "eye of ender", Items.ENDER_EYE, new int[]{1, 16}, 15, 15, Items.ENDER_PEARL, 5,
                "minecraft:ender_pearl 20", "minecraft:blaze_powder 20");
        amount(s, "via intermediates", 1, 16, "torch", Items.TORCH, new int[]{1}, 8, 8, Items.COAL, 2, "minecraft:oak_log 4", "minecraft:coal 4");
        // enough planks for one chest, the planks for the second one are crafted
        amount(s, "more than directly", 1, 16, "chest", Items.CHEST, new int[]{1}, 2, 2, Items.OAK_LOG, 2, "minecraft:oak_planks 8", "minecraft:oak_log 4");
        amount(s, "long craft", 1, 16, "chest", Items.CHEST, new int[]{16}, 6, 6, Items.OAK_LOG, 0, "minecraft:oak_log 12");
        amount(s, "back to normal", 1, 16, "oak planks", Items.OAK_PLANKS, new int[]{1, -1, -1}, 0, 0, Items.OAK_LOG, 5, "minecraft:oak_log 5");
        amount(s, "switched off", 0, 0, "oak planks", Items.OAK_PLANKS, new int[]{1, 16}, 0, 0, Items.OAK_LOG, 5, "minecraft:oak_log 5");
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

    /**
     * A pair of conversions (devtest data: jukebox to note block and back, like Create Connected's item vault and item
     * silo): a jukebox alone makes no jukebox, and with the materials the real recipe is the one shown.
     */
    private static void conversions(Scenario s) {
        String n = "intermediates (conversion)";
        int jukebox = BuiltInRegistries.ITEM.getId(Items.JUKEBOX);
        for (boolean materials : new boolean[]{false, true}) {
            String[] give = materials
                    ? new String[]{"minecraft:jukebox 1", "minecraft:oak_log 2", "minecraft:diamond 1", "minecraft:redstone 1"}
                    : new String[]{"minecraft:jukebox 1"};
            s.run(n + ": reset", mc -> mc.player.closeContainer());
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
            s.run(n + ": search", mc -> Scenarios.panel().debugSearch("jukebox"));
            s.step(n + ": the jukebox is listed", 60, mc -> find(Scenarios.panel(), jukebox) >= 0);
            s.run(n + ": shown recipe", mc -> {
                BookPanel p = Scenarios.panel();
                int i = find(p, jukebox);
                boolean via = i >= 0 && p.debugEntryViaIntermediates(i);
                if (materials) {
                    String key = i < 0 ? null : BookRuntime.index().recipeKey[p.debugDisplayedRecipe(i)];
                    s.checkCleanList(via && key != null && key.endsWith("|minecraft:jukebox"),
                            n + ": the recipe that makes a new one is shown, not the conversion (via=" + via + ", " + key + ")");
                } else {
                    s.check(i >= 0 && !via && !p.debugEntryCraftable(i),
                            n + ": a jukebox alone is not listed as craftable by turning it into a note block and back");
                }
                p.debugSearch("");
            });
            s.sleep(3);
        }
    }

    /** The tooltip of a recipe that cannot be crafted names what is missing and how many (M38). */
    private static void missingTooltip(Scenario s) {
        String n = "missing tooltip";
        int piston = BuiltInRegistries.ITEM.getId(Items.PISTON); // 3 planks, 4 cobblestone, 1 iron ingot, 1 redstone
        String[] give = {"minecraft:cobblestone 1", "minecraft:iron_ingot 1"};
        if (Scenario.SYNTHETIC) {
            return; // the entry shows one of the piston's random recipes then
        }
        s.run(n + ": reset", mc -> mc.player.closeContainer());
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
        s.run(n + ": search", mc -> Scenarios.panel().debugSearch("piston"));
        s.step(n + ": the piston is listed", 60, mc -> {
            int i = find(Scenarios.panel(), piston);
            return i >= 0 && i < Scenarios.panel().debugPageSize();
        });
        s.run(n + ": hover", mc -> {
            BookPanel p = Scenarios.panel();
            int[] c = p.debugCellCenter(find(p, piston));
            DevTest.hover(mc, c[0], c[1]);
        });
        s.waitUpTo(n + ": the tooltip is there", 60, mc -> Scenarios.panel().debugTooltipText().contains("3x"));
        s.run(n + ": lines", mc -> {
            String text = Scenarios.panel().debugTooltipText();
            String cobble = net.minecraft.network.chat.Component.translatable("fastcraftbook.tooltip.missingSome", 3,
                    new net.minecraft.world.item.ItemStack(Items.COBBLESTONE).getHoverName(), 1, 4).getString();
            String redstone = net.minecraft.network.chat.Component.translatable("fastcraftbook.tooltip.missingItem", 1,
                    new net.minecraft.world.item.ItemStack(Items.REDSTONE).getHoverName()).getString();
            String iron = new net.minecraft.world.item.ItemStack(Items.IRON_INGOT).getHoverName().getString();
            boolean planks = text.lines().filter(x -> x.startsWith("  3x ")).count() == 2; // cobblestone and some planks
            s.check(text.contains(cobble) && text.contains(redstone) && planks && !text.contains(iron), n
                    + ": 3 of 4 cobblestone, 3 planks and the redstone are named, the iron ingot is not: " + text.replace("\n", " | "));
            s.screenshot(mc, "missing-tooltip");
        });
        s.sleep(2);
        s.run(n + ": end", mc -> {
            DevTest.hover(mc, -100, -100);
            Scenarios.panel().debugSearch("");
        });
        s.sleep(3);
    }

    /** Shift + click with instant craft makes as many items as {@code instantCraft.shiftAmount} says, the rest stays. */
    private static void shiftAmount(Scenario s, String label, int amount, String search, net.minecraft.world.item.Item target,
                                    int made, net.minecraft.world.item.Item ingredient, int left, String... give) {
        String n = "shift amount (" + label + ")";
        int targetId = BuiltInRegistries.ITEM.getId(target);
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            if (label.equals("one stack")) {
                s.check(FastCraftBookConfig.intValue(FastCraftBookConfig.INSTANT_CRAFT_SHIFT_AMOUNT) == 64, n + ": the default is 64");
            }
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT);
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_SHIFT_AMOUNT, amount);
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
        s.step(n + ": the target is listed", 60, mc -> {
            BookPanel p = Scenarios.panel();
            int i = find(p, targetId);
            return i >= 0 && i < p.debugPageSize() && (p.debugEntryCraftable(i) || p.debugEntryViaIntermediates(i));
        });
        s.run(n + ": click", mc -> {
            BookPanel p = Scenarios.panel();
            int[] c = p.debugCellCenter(find(p, targetId));
            BookPanel.debugShift = true;
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            BookPanel.debugShift = null;
        });
        s.waitUpTo(n + ": the craft is done", 300, mc -> !StackCrafter.running() && !ChainCrafter.running()
                && !InstantCraftManager.armed() && mc.player.getInventory().countItem(target) > 0);
        s.sleep(5); // the server's answer to the last clicks
        s.run(n + ": result", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            int now = mc.player.getInventory().countItem(target);
            int rest = mc.player.getInventory().countItem(ingredient);
            int grid = 0;
            for (int i = 1; i <= 9; i++) {
                grid += menu.getSlot(i).getItem().getCount();
            }
            s.checkReal(now == made && rest == left && grid == 0 && menu.getCarried().isEmpty(), n + ": Shift + click makes " + made
                    + " and leaves " + left + " in the inventory (made " + now + ", left " + rest + ", grid " + grid + ", cursor "
                    + menu.getCarried() + ")");
            Scenarios.panel().debugSearch("");
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_SHIFT_AMOUNT, 64);
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
        });
        s.sleep(3);
    }

    /** The mouse wheel over a recipe sets how many a click crafts (M40): the number shown is the number made. */
    private static void amount(Scenario s, String label, int step, int shiftStep, String search, net.minecraft.world.item.Item target,
                               int[] wheel, int shown, int made, net.minecraft.world.item.Item ingredient, int left, String... give) {
        String n = "wheel amount (" + label + ")";
        int targetId = BuiltInRegistries.ITEM.getId(target);
        int[] at = new int[2];
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            if (label.equals("steps")) {
                s.check(FastCraftBookConfig.intValue(FastCraftBookConfig.AMOUNT_STEP_CTRL) == 1
                        && FastCraftBookConfig.intValue(FastCraftBookConfig.AMOUNT_STEP_SHIFT) == 16, n + ": the default steps are 1 and 16");
            }
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, label.equals("steps")
                    ? FastCraftBookConfig.InstantCraftMode.INSTANT : FastCraftBookConfig.InstantCraftMode.OFF);
            FastCraftBookConfig.setValue(FastCraftBookConfig.AMOUNT_STEP_CTRL, step);
            FastCraftBookConfig.setValue(FastCraftBookConfig.AMOUNT_STEP_SHIFT, shiftStep);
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
        s.step(n + ": the target is listed", 60, mc -> {
            BookPanel p = Scenarios.panel();
            int i = find(p, targetId);
            return i >= 0 && i < p.debugPageSize() && (p.debugEntryCraftable(i) || p.debugEntryViaIntermediates(i));
        });
        s.run(n + ": hover", mc -> {
            int[] c = Scenarios.panel().debugCellCenter(find(Scenarios.panel(), targetId));
            at[0] = c[0];
            at[1] = c[1];
            DevTest.hover(mc, at[0], at[1]);
        });
        s.step(n + ": the book sees the hover", 60, mc -> {
            int r = Scenarios.panel().debugHoveredRecipe();
            return r >= 0 && BookRuntime.index().recipeResultItem[r] == targetId;
        });
        s.run(n + ": wheel", mc -> {
            BookPanel p = Scenarios.panel();
            int page = p.debugPage();
            boolean consumed = true;
            for (int w : wheel) {
                BookPanel.debugShift = Math.abs(w) > 1;
                BookPanel.debugCtrl = Math.abs(w) == 1;
                consumed &= DevHooks.get().scroll(mc.gui.screen(), at[0], at[1], w > 0 ? 1 : -1);
            }
            BookPanel.debugShift = null;
            BookPanel.debugCtrl = null;
            s.checkReal(p.debugAmount() == shown && consumed && (shown == 0 || p.debugPage() == page), n + ": the wheel sets " + shown
                    + " items and does not turn the page (" + p.debugAmount() + ", page " + page + " -> " + p.debugPage() + ")");
        });
        s.sleep(3);
        if (shown > 0) {
            s.run(n + ": tooltip and click", mc -> {
                BookPanel p = Scenarios.panel();
                String line = net.minecraft.network.chat.Component.translatable("fastcraftbook.tooltip.amount", shown).getString();
                s.checkReal(p.debugTooltipText().contains(line), n + ": the tooltip says '" + line + "': "
                        + p.debugTooltipText().replace("\n", " | "));
                s.screenshot(mc, "wheel-amount-" + label.replace(' ', '-'));
            });
            s.sleep(2);
            s.run(n + ": click", mc -> {
                BookPanel.debugShift = label.equals("steps"); // Shift + click alone would make a stack
                DevTest.click(mc, at[0], at[1], DevTest.LEFT);
                BookPanel.debugShift = null;
            });
            java.util.List<Integer> bar = new java.util.ArrayList<>();
            s.waitUpTo(n + ": the craft is done", 300, mc -> {
                int percent = Scenarios.panel().debugCraftProgress();
                if (percent >= 0 && (bar.isEmpty() || bar.get(bar.size() - 1) != percent)) {
                    bar.add(percent);
                    if (percent >= 40 && bar.stream().filter(b -> b >= 40).count() == 1) {
                        s.screenshot(mc, "wheel-amount-progress");
                    }
                }
                return !StackCrafter.running() && !ChainCrafter.running()
                        && !InstantCraftManager.armed() && mc.player.getInventory().countItem(target) > 0;
            });
            if (label.equals("long craft")) {
                s.run(n + ": bar", mc -> s.checkReal(bar.size() >= 4 && bar.get(0) < 60 && bar.stream().sorted().toList().equals(bar)
                        && bar.get(bar.size() - 1) <= 100, n + ": a bar shows the progress of the 12 planks and 6 chests crafts, only upwards: " + bar));
            }
            s.sleep(5); // the server's answer to the last clicks
        }
        s.run(n + ": result", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            int now = mc.player.getInventory().countItem(target);
            int rest = mc.player.getInventory().countItem(ingredient);
            int grid = 0;
            for (int i = 1; i <= 9; i++) {
                grid += menu.getSlot(i).getItem().getCount();
            }
            s.checkReal(now == made && rest == left && grid == 0 && menu.getCarried().isEmpty(), n + ": the click makes " + made
                    + " and leaves " + left + " in the inventory" + (label.equals("steps") ? ", although Shift is held (made " : ", also with instant craft off (made ") + now + ", left " + rest + ", grid "
                    + grid + ", cursor " + menu.getCarried() + ")");
            DevTest.hover(mc, -100, -100);
        });
        s.sleep(5);
        s.run(n + ": away and back", mc -> DevTest.hover(mc, at[0], at[1]));
        s.sleep(5);
        s.run(n + ": end", mc -> {
            s.check(Scenarios.panel().debugAmount() == 0, n + ": leaving the recipe with the mouse ends the amount");
            s.check(Scenarios.panel().debugCraftProgress() == -1, n + ": no progress bar when nothing is crafted");
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            DevTest.hover(mc, -100, -100);
            Scenarios.panel().debugSearch("");
            FastCraftBookConfig.setValue(FastCraftBookConfig.AMOUNT_STEP_CTRL, 1);
            FastCraftBookConfig.setValue(FastCraftBookConfig.AMOUNT_STEP_SHIFT, 16);
        });
        s.sleep(3);
    }

    /** Instant craft on: the target is listed via intermediates and one click crafts it, string from membrane. */
    private static void manyProducers(Scenario s, String name, String target, String search, String... give) {
        String n = "intermediates (" + name + ")";
        int targetId = BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(target)));
        int[] pos = {-1};
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT);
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
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
        });
        s.sleep(3);
    }

    /** The position of an entry whose displayed recipe makes the item, among the first ten, or -1. */
    private static int find(BookPanel p, int item) {
        RecipeIndex idx = BookRuntime.index();
        for (int i = 0; i < Math.min(p.debugListSize(), p.debugPageSize()); i++) {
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

    private enum Mode { OFF, INTERMEDIATES, INSTANT }

    private static void run(Scenario s, Mode mode) {
        boolean instant = mode == Mode.INSTANT;
        String n = switch (mode) {
            case OFF -> "intermediates (instant craft off)";
            case INTERMEDIATES -> "intermediates (intermediates only)";
            case INSTANT -> "intermediates (instant craft)";
        };
        int[] pos = {-1};
        s.run(n + ": reset", mc -> {
            mc.player.closeContainer();
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE,
                    FastCraftBookConfig.InstantCraftMode.valueOf(mode.name()));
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
            if (mode == Mode.INTERMEDIATES) {
                s.screenshot(mc, "intermediates");
            }
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(n + ": the craft is done", 200, mc -> {
            var inv = mc.player.getInventory();
            if (mode == Mode.OFF) {
                return mc.player.containerMenu.getSlot(0).getItem().is(Items.OAK_PLANKS);
            }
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
            if (mode == Mode.OFF) {
                int gridLogs = 0;
                for (int i = 1; i <= 9; i++) {
                    gridLogs += menu.getSlot(i).getItem().is(Items.OAK_LOG) ? menu.getSlot(i).getItem().getCount() : 0;
                }
                s.checkReal(gridLogs == 1 && logs == 0 && planks == 0 && sticks == 0 && torches == 0
                                && menu.getSlot(0).getItem().is(Items.OAK_PLANKS),
                        n + ": a click crafted nothing and put the first missing intermediate (planks from the log) into the grid"
                                + " (grid logs " + gridLogs + ", planks " + planks + ", sticks " + sticks + ")");
                s.screenshot(mc, "intermediates-off");
            } else if (instant) {
                s.checkReal(torches == 4 && logs == 0, n + ": a click crafted planks, sticks and 4 torches");
            } else {
                s.checkReal(logs == 0 && planks == 2 && sticks == 3 && menu.getSlot(0).getItem().is(Items.TORCH),
                        n + ": a click crafted planks and sticks and put the torch into the grid");
            }
            if (mode != Mode.OFF) {
                Scenarios.panel().debugSearch("");
                FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            } else {
                // the player crafts the planks (shift click on the result), the torch is one step less away
                mc.gameMode.handleContainerInput(menu.containerId, 0, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE,
                        mc.player);
            }
        });
        if (mode == Mode.OFF) {
            s.waitUpTo(n + ": planks taken", 60, mc -> mc.player.getInventory().countItem(Items.OAK_PLANKS) == 4);
            s.waitUpTo(n + ": torch listed again", 30, mc -> findTorch(Scenarios.panel()) >= 0
                    && Scenarios.panel().debugEntryViaIntermediates(findTorch(Scenarios.panel())));
            s.run(n + ": click again", mc -> {
                BookPanel p = Scenarios.panel();
                int i = findTorch(p);
                s.checkCleanList(i >= 0 && p.debugEntryViaIntermediates(i), n + ": the torch is still via intermediates (planks -> sticks)");
                if (i >= 0) {
                    int[] c = p.debugCellCenter(i);
                    DevTest.click(mc, c[0], c[1], DevTest.LEFT);
                }
            });
            s.waitUpTo(n + ": sticks in the result", 100, mc -> mc.player.containerMenu.getSlot(0).getItem().is(Items.STICK));
            s.run(n + ": second result", mc -> {
                var inv = mc.player.getInventory();
                s.checkReal(inv.countItem(Items.STICK) == 0 && inv.countItem(Items.TORCH) == 0
                                && mc.player.containerMenu.getSlot(0).getItem().is(Items.STICK),
                        n + ": the second click put the next intermediate (sticks) into the grid, still nothing crafted for us");
                Scenarios.panel().debugSearch("");
                FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            });
        }
        s.sleep(3);
    }
}
