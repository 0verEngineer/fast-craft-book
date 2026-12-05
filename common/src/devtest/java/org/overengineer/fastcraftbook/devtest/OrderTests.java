package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.FavoriteManager;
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
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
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
                    s.log("  out of order at " + i + ": " + idx.recipeKey[prev] + " before " + idx.recipeKey[r]
                            + " (slots " + (idx.recipeSlotOffsets[r + 1] - idx.recipeSlotOffsets[r]) + ")");
                    for (int k = idx.recipeSlotOffsets[r]; k < idx.recipeSlotOffsets[r + 1]; k++) {
                        int ing = idx.recipeSlotIng[k];
                        StringBuilder items = new StringBuilder();
                        for (int j = idx.ingItemOffsets[ing]; j < idx.ingItemOffsets[ing + 1] && j < idx.ingItemOffsets[ing] + 4; j++) {
                            items.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(
                                    net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(idx.ingItemValues[j])));
                        }
                        s.log("    slot ing " + ing + " always=" + idx.ingAlwaysSat[ing] + " items:" + items);
                    }
                }
                prev = r;
            }
            s.check(craftable >= 5 && unsorted == 0, "craftable entries sorted by result item (" + craftable
                    + " craftable, " + unsorted + " out of order)");
            boolean prefix = craftablePrefix(p, n);
            s.check(prefix, "a fresh book lists the craftable entries first");
            if (!prefix || unsorted > 0) {
                StringBuilder inv = new StringBuilder();
                for (var st : mc.player.getInventory().items) {
                    if (!st.isEmpty()) {
                        inv.append(' ').append(st.getCount()).append('x').append(
                                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath());
                    }
                }
                s.log("  inventory:" + inv + " favorites=" + FavoriteManager.favoriteItems(idx).length
                        + " menu=" + mc.player.containerMenu.getClass().getSimpleName());
                for (int i = 0; i < Math.min(8, n); i++) {
                    int r = before[i];
                    StringBuilder slots = new StringBuilder();
                    for (int k = idx.recipeSlotOffsets[r]; k < idx.recipeSlotOffsets[r + 1]; k++) {
                        slots.append(' ').append(idx.recipeSlotIng[k]);
                    }
                    s.log("  entry " + i + ": " + idx.recipeKey[r] + " craftable=" + craftableBefore[i] + " candidate="
                            + BookRuntime.state().isCandidate(r) + " slots:" + slots);
                }
            }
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
            s.checkCleanList(lost > 0, "gold recipes on the first entries are no longer craftable (" + lost + ")");
            s.check(moved == 0, "no entry moved while the screen is open (" + moved + " of " + n + ")");
            s.checkCleanList(!craftablePrefix(p, n), "used up entries stay between the craftable ones");
        });
        sortButton(s);
        s.run("order: stableOrder off", mc -> FastCraftBookConfig.set(FastCraftBookConfig.STABLE_ORDER, false));
        // the list is rebuilt when the config watcher reports the change (some ticks later on Forge 1.20.1)
        s.step("order: config reloaded", 60, mc -> craftablePrefix(Scenarios.panel(),
                Math.min(LOOK, Scenarios.panel().debugListSize())));
        s.run("order: stableOrder off sorts at once", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.debugSortButtonCenter() == null, "no sort button without stableOrder");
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
        craftableOnlyKeep(s, true);
        craftableOnlyKeep(s, false);
        countChangeKeep(s);
    }

    /**
     * M32.6: without "craftable only", an entry that stops being craftable by a count change alone (6 of 8 gold
     * ingots are gone, the type stays) keeps its place, drawn as not craftable; it used to slide behind the
     * craftable ones. Reopening sorts the list again.
     */
    private static void countChangeKeep(Scenario s) {
        String n = "count change";
        int[] before = new int[LOOK];
        int[] sizeBefore = {0};
        s.run(n + ": inventory", mc -> {
            DevTest.closeContainer(mc);
            cmd(mc, "clear @p");
            cmd(mc, "give @p minecraft:gold_ingot 8");
            cmd(mc, "give @p minecraft:stick 4");
        });
        s.step(n + ": inventory arrived", 600, mc -> {
            var inv = mc.player.getInventory();
            return inv.countItem(net.minecraft.world.item.Items.GOLD_INGOT) == 8 && inv.countItem(net.minecraft.world.item.Items.STICK) == 4
                    && inv.countItem(net.minecraft.world.item.Items.COBBLESTONE) == 0;
        });
        s.sleep(5);
        open(s, n + ": open crafting table");
        s.run(n + ": list", mc -> {
            BookPanel p = Scenarios.panel();
            sizeBefore[0] = p.debugListSize();
            int craftable = 0;
            for (int i = 0; i < Math.min(LOOK, sizeBefore[0]); i++) {
                before[i] = p.debugEntryRecipe(i);
                craftable += p.debugEntryCraftable(i) ? 1 : 0;
            }
            s.check(craftable >= 4 && craftablePrefix(p, Math.min(LOOK, sizeBefore[0])),
                    n + ": gold tools and nuggets are craftable first (" + craftable + ")");
            cmd(mc, "clear @p minecraft:gold_ingot 6"); // 2 left: the pickaxe and axe (3 gold) are out, the type stays
        });
        s.waitUpTo(n + ": gold used", 100, mc -> mc.player.getInventory().countItem(net.minecraft.world.item.Items.GOLD_INGOT) == 2);
        s.sleep(10);
        s.run(n + ": after the count change", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            int n2 = Math.min(LOOK, p.debugListSize());
            int moved = 0;
            int notCraftable = 0;
            for (int i = 0; i < n2; i++) {
                int r = p.debugEntryRecipe(i);
                if (r < 0 || idx.recipeResultItem[r] != idx.recipeResultItem[before[i]]) {
                    moved++;
                }
                if (!p.debugEntryCraftable(i)) {
                    notCraftable++;
                }
            }
            s.check(p.debugListSize() == sizeBefore[0], n + ": the list has the same size (" + sizeBefore[0] + " before, " + p.debugListSize() + " now)");
            s.check(moved == 0 && notCraftable > 0 && !craftablePrefix(p, n2),
                    n + ": no entry moved, the used up ones stay between the craftable ones (" + moved + " moved, "
                            + notCraftable + " not craftable)");
            mc.player.closeContainer();
        });
        s.sleep(5);
        open(s, n + ": reopen crafting table");
        s.run(n + ": reopened", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(craftablePrefix(p, Math.min(LOOK, p.debugListSize())), n + ": reopened, craftable entries first again");
            mc.player.closeContainer();
            cmd(mc, "clear @p");
        });
        s.sleep(5);
    }

    /**
     * M32: with "craftable only" on, entries that stop being craftable while the screen is open (a count change: 6
     * of 8 gold ingots are gone, the type stays) stay in place, drawn as not craftable, with the option keepPlace;
     * without it they drop out and the following ones move up. Reopening applies the filter fully either way.
     */
    private static void craftableOnlyKeep(Scenario s, boolean keep) {
        String n = "craftable only, keepPlace " + (keep ? "on" : "off");
        int[] before = new int[LOOK];
        int[] sizeBefore = {0};
        s.run(n + ": inventory", mc -> {
            DevTest.closeContainer(mc);
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, true);
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_KEEP_PLACE, keep);
            cmd(mc, "clear @p");
            cmd(mc, "give @p minecraft:gold_ingot 8");
            cmd(mc, "give @p minecraft:stick 4");
        });
        s.step(n + ": inventory arrived", 600, mc -> {
            var inv = mc.player.getInventory();
            return inv.countItem(net.minecraft.world.item.Items.GOLD_INGOT) == 8 && inv.countItem(net.minecraft.world.item.Items.STICK) == 4
                    && inv.countItem(net.minecraft.world.item.Items.COBBLESTONE) == 0;
        });
        s.sleep(5);
        open(s, n + ": open crafting table");
        s.run(n + ": list", mc -> {
            BookPanel p = Scenarios.panel();
            sizeBefore[0] = p.debugListSize();
            for (int i = 0; i < Math.min(LOOK, sizeBefore[0]); i++) {
                before[i] = p.debugEntryRecipe(i);
            }
            s.check(sizeBefore[0] >= 4, n + ": gold tools and nuggets are craftable (" + sizeBefore[0] + " entries)");
            if (keep) {
                s.screenshot(mc, "craftable-only-keep-before");
            }
            s.log("  " + n + ": types version " + BookRuntime.state().typesVersion() + ", counts version " + BookRuntime.state().countsVersion()
                    + ", keepPlace " + FastCraftBookConfig.bool(FastCraftBookConfig.CRAFTABLE_ONLY_KEEP_PLACE)
                    + ", stableOrder " + FastCraftBookConfig.bool(FastCraftBookConfig.STABLE_ORDER));
            cmd(mc, "clear @p minecraft:gold_ingot 6"); // 2 left: the pickaxe and axe (3 gold) are out, the type stays
        });
        s.waitUpTo(n + ": gold used", 100, mc -> mc.player.getInventory().countItem(net.minecraft.world.item.Items.GOLD_INGOT) == 2);
        s.sleep(10);
        s.run(n + ": after the count change", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            s.log("  " + n + ": types version " + BookRuntime.state().typesVersion() + ", counts version " + BookRuntime.state().countsVersion());
            int now = p.debugListSize();
            int n2 = Math.min(LOOK, Math.min(sizeBefore[0], now));
            int moved = 0;
            int notCraftable = 0;
            for (int i = 0; i < n2; i++) {
                int r = p.debugEntryRecipe(i);
                if (r < 0 || idx.recipeResultItem[r] != idx.recipeResultItem[before[i]]) {
                    moved++;
                }
                if (!p.debugEntryCraftable(i) && !p.debugEntryViaIntermediates(i)) {
                    notCraftable++;
                }
                s.log("  " + n + " entry " + i + ": " + name(idx, r) + " craftable=" + p.debugEntryCraftable(i)
                        + " via=" + p.debugEntryViaIntermediates(i));
            }
            if (keep) {
                s.check(now == sizeBefore[0] && moved == 0 && notCraftable > 0,
                        n + ": nothing dropped out or moved, " + notCraftable + " of " + now + " entries are not craftable any more"
                                + " (" + sizeBefore[0] + " before, " + now + " now, " + moved + " moved)");
                s.screenshot(mc, "craftable-only-keep");
            } else {
                s.check(now < sizeBefore[0] && notCraftable == 0,
                        n + ": the entries that are not craftable any more dropped out (" + sizeBefore[0] + " before, " + now + " now)");
            }
            mc.player.closeContainer();
        });
        s.sleep(5);
        open(s, n + ": reopen crafting table");
        s.run(n + ": reopened", mc -> {
            BookPanel p = Scenarios.panel();
            int notCraftable = 0;
            for (int i = 0; i < p.debugListSize(); i++) {
                notCraftable += p.debugEntryCraftable(i) || p.debugEntryViaIntermediates(i) ? 0 : 1;
            }
            s.check(p.debugListSize() < sizeBefore[0] && notCraftable == 0,
                    n + ": reopened, the filter applies fully again (" + p.debugListSize() + " entries, " + notCraftable + " not craftable)");
            mc.player.closeContainer();
            cmd(mc, "clear @p");
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, false);
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_KEEP_PLACE, true);
        });
        s.sleep(5);
    }

    /**
     * M20: the sort button (only with stableOrder) sorts the list like reopening the screen: the used up entries
     * move behind the craftable ones, favorites stay on top, back to the first page.
     */
    private static void sortButton(Scenario s) {
        int[] favorite = {-1};
        s.run("order: sort button", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.debugSortButtonCenter() != null, "the sort button is shown with stableOrder");
            String overlaps = p.debugFooterOverlaps();
            s.check(overlaps.isEmpty(), "sort button, switches and pager do not overlap (" + overlaps + " width "
                    + p.debugPanelWidth() + ", buttons " + java.util.Arrays.toString(p.debugFooterButtons()) + ")");
            // a craftable entry further down becomes a favorite: it has to stay on top after sorting
            RecipeIndex idx = BookRuntime.index();
            for (int i = 5; i < Math.min(LOOK, p.debugListSize()) && favorite[0] < 0; i++) {
                int r = p.debugEntryRecipe(i);
                if (p.debugEntryCraftable(i) && p.debugEntryLength(i) == 1 && !FavoriteManager.isFavorite(idx, r)) {
                    favorite[0] = r;
                }
            }
            if (favorite[0] >= 0) {
                FavoriteManager.toggle(idx, favorite[0]);
            }
            s.screenshot(mc, "crafting-sort-button");
        });
        s.sleep(3);
        s.run("order: sort click", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSetPage(1);
            s.check(p.debugPage() == 1, "on page 2 before sorting");
            int[] c = p.debugSortButtonCenter();
            DevTest.click(mc, c[0], c[1], DevTest.LEFT);
        });
        s.sleep(3);
        s.run("order: sorted by the button", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            int n = Math.min(LOOK, p.debugListSize());
            s.check(p.debugPage() == 0, "sorting goes back to the first page (" + (p.debugPage() + 1) + ")");
            int firstOther = n;
            for (int i = 0; i < n; i++) {
                if ((p.debugEntryFlags(i) & org.overengineer.fastcraftbook.query.BookList.FLAG_FAVORITE) == 0) {
                    firstOther = i;
                    break;
                }
            }
            boolean sorted = true;
            boolean seenOther = false;
            for (int i = firstOther; i < n; i++) {
                boolean c = p.debugEntryCraftable(i);
                sorted &= !(c && seenOther);
                seenOther |= !c;
            }
            s.check(sorted, "after the sort button the craftable entries come first again, without reopening");
            if (favorite[0] >= 0) {
                boolean onTop = false;
                for (int i = 0; i < firstOther; i++) {
                    onTop |= p.debugEntryRecipe(i) == favorite[0];
                }
                s.checkCleanList(onTop, "the favorite stays on top after sorting (" + name(idx, favorite[0]) + ", "
                        + firstOther + " favorites)");
                FavoriteManager.toggle(idx, favorite[0]);
            } else {
                s.log("SKIP favorite on top after sorting (no single craftable entry to mark)");
            }
            s.screenshot(mc, "crafting-sorted");
        });
        s.sleep(3);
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
