package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.BookPanel;

import static org.overengineer.fastcraftbook.devtest.DevTest.cmd;

/**
 * Order of the book: sorted by result item (not JEI's hash order of crafting recipes), and
 * nothing moves while the screen is open when ingredients are used up, only on reopening.
 */
final class OrderTests {
    private static final int LOOK = 30;

    private OrderTests() {
    }

    static void add(Scenario s) {
        int[] before = new int[LOOK];
        boolean[] craftableBefore = new boolean[LOOK];
        s.run("order: inventory", mc -> {
            DevTest.closeContainer(mc);
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, false);
            cmd(mc, "clear @p");
            for (String g : new String[]{"stick 8", "gold_ingot 8", "cobblestone 16"}) {
                cmd(mc, "give @p minecraft:" + g);
            }
        });
        // a fixed sleep was not enough on a busy machine: the book was built from the previous test's
        // inventory (stone in front, kept there by the stable order)
        int[] waited = {0};
        s.step("order: inventory arrived", 600, mc -> {
            var inv = mc.player.getInventory();
            if (++waited[0] % 100 == 0) {
                StringBuilder sb = new StringBuilder();
                for (var st : inv.items) {
                    if (!st.isEmpty()) {
                        sb.append(' ').append(st.getCount()).append('x').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath());
                    }
                }
                s.log("  order: still waiting, inventory:" + sb + " menu=" + mc.player.containerMenu.getClass().getSimpleName()
                        + " screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName()) + " paused=" + mc.isPaused());
            }
            return inv.countItem(net.minecraft.world.item.Items.STICK) == 8 && inv.countItem(net.minecraft.world.item.Items.GOLD_INGOT) == 8
                    && inv.countItem(net.minecraft.world.item.Items.COBBLESTONE) == 16 && inv.countItem(net.minecraft.world.item.Items.STONE) == 0;
        });
        s.sleep(5);
        open(s, "order: open crafting table");
        s.run("order: by result item", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            int n = Math.min(LOOK, p.debugListSize());
            int craftable = 0;
            int unsorted = 0;
            int prev = -1;
            for (int i = 0; i < n; i++) {
                before[i] = p.debugEntryRecipe(i);
                craftableBefore[i] = p.debugEntryCraftable(i);
                if (!craftableBefore[i]) {
                    continue;
                }
                craftable++;
                int r = before[i];
                if (prev >= 0 && idx.recipeCategoryId[prev] == idx.recipeCategoryId[r]
                        && idx.recipeResultItem[prev] > idx.recipeResultItem[r]) {
                    unsorted++;
                }
                prev = r;
            }
            s.check(craftable >= 5 && unsorted == 0, "craftable entries sorted by result item (" + craftable
                    + " craftable, " + unsorted + " out of order)");
            s.check(craftablePrefix(p, n), "a fresh book lists the craftable entries first");
            s.screenshot(mc, "crafting-order");
        });
        s.run("order: use up gold", mc -> cmd(mc, "clear @p minecraft:gold_ingot"));
        s.sleep(10);
        s.run("order: nothing moved", mc -> {
            BookPanel p = Scenarios.panel();
            int n = Math.min(LOOK, p.debugListSize());
            int moved = 0;
            int lost = 0;
            for (int i = 0; i < n; i++) {
                // the same item at the same place; the entry itself may change from the craftable copy
                // of a group to the whole group (EMI lists repair recipes next to golden tools)
                RecipeIndex idx = BookRuntime.index();
                int now = p.debugEntryRecipe(i);
                if (now < 0 || idx.recipeResultItem[now] != idx.recipeResultItem[before[i]]) {
                    if (moved++ < 5) {
                        s.log("  moved at " + i + ": " + name(idx, before[i]) + " (craftable " + craftableBefore[i] + ") -> "
                                + name(idx, p.debugEntryRecipe(i)) + " len=" + p.debugEntryLength(i));
                    }
                }
                if (craftableBefore[i] && !p.debugEntryCraftable(i)) {
                    lost++;
                }
            }
            s.check(lost > 0, "gold recipes on the first entries are no longer craftable (" + lost + ")");
            s.check(moved == 0, "no entry moved while the screen is open (" + moved + " of " + n + ")");
            s.check(!craftablePrefix(p, n), "used up entries stay between the craftable ones");
            FastCraftBookConfig.set(FastCraftBookConfig.STABLE_ORDER, false);
        });
        // the list is rebuilt when the config watcher reports the change (some ticks later on Forge 1.20.1)
        s.step("order: config reloaded", 60, mc -> craftablePrefix(Scenarios.panel(),
                Math.min(LOOK, Scenarios.panel().debugListSize())));
        s.run("order: stableOrder off sorts at once", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(craftablePrefix(p, Math.min(LOOK, p.debugListSize())),
                    "stableOrder off: craftable entries first right away, without reopening");
            FastCraftBookConfig.set(FastCraftBookConfig.STABLE_ORDER, true);
        });
        s.sleep(3);
        s.run("order: close", mc -> mc.player.closeContainer());
        s.sleep(5);
        open(s, "order: reopen crafting table");
        s.run("order: sorted again", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(craftablePrefix(p, Math.min(LOOK, p.debugListSize())), "reopened: craftable entries first again");
            mc.player.closeContainer();
            cmd(mc, "clear @p");
        });
        s.sleep(5);
    }

    private static String name(RecipeIndex idx, int r) {
        return r < 0 ? "-" : idx.recipeSearchName[r] + "#" + r + "@" + idx.categoryUid[idx.recipeCategoryId[r]];
    }

    private static void open(Scenario s, String name) {
        s.run(name, mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step(name + ": screen", 100, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
    }

    /** No craftable entry after a not craftable one among the first n. */
    private static boolean craftablePrefix(BookPanel p, int n) {
        boolean seenOther = false;
        for (int i = 0; i < n; i++) {
            boolean c = p.debugEntryCraftable(i);
            if (c && seenOther) {
                return false;
            }
            seenOther |= !c;
        }
        return true;
    }
}
