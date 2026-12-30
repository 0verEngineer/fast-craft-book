package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.compat.NetworkStock;
import org.overengineer.fastcraftbook.compat.StorageNetworks;
import org.overengineer.fastcraftbook.feature.ChainCrafter;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Storage network scenario (gradlew runTestClient -Pstorage): an AE2 and a Refined Storage network
 * with one stack of every item, opened through their crafting terminals. Checks that the book
 * counts the network, marks network-only recipes, transfers from the network, and logs the
 * performance numbers with thousands of item types present.
 */
final class StorageTests {
    private StorageTests() {
    }

    /** Set by the loader builds for -Pstorage: the run was asked to test the storage mods. */
    private static final boolean WANTED = Boolean.getBoolean("fastcraftbook.devtest.storage");

    static void add(Scenario s) {
        // the loader glue knows which storage mods exist on this loader and are loaded
        java.util.List<Supplier<TestNetwork>> factories = DevHooks.get().storageNetworks();
        String only = System.getProperty("fastcraftbook.devtest.storageOnly", "");
        if (factories.isEmpty() && !WANTED) {
            return;
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Supplier<TestNetwork> factory : factories) {
            names.add(factory.get().name());
        }
        // a run that was asked for the storage tests must have run them: without storage mods in the runtime
        // (a dev-mods problem) or with a misspelled -PstorageOnly the scenario would otherwise be the plain one
        s.run("storage: setup", mc -> {
            s.check(!factories.isEmpty(), "storage: the runtime has storage mods to test " + names);
            if (!only.isEmpty()) {
                s.check(names.contains(only), "storage: -PstorageOnly=" + only + " names a storage test of this runtime " + names);
            }
        });
        for (Supplier<TestNetwork> factory : factories) {
            network(s, factory);
        }
    }

    private static void server(Minecraft mc, BiConsumer<ServerPlayer, ServerLevel> action) {
        DevTest.onServer(mc, p -> action.accept(p, p.level()));
    }

    private static void network(Scenario s, Supplier<TestNetwork> factory) {
        TestNetwork net = factory.get();
        String n = net.name();
        String only = System.getProperty("fastcraftbook.devtest.storageOnly", "");
        if (!only.isEmpty() && !only.equals(n)) {
            return;
        }
        var types = new java.util.concurrent.atomic.AtomicInteger(); // written on the server thread, read on the client thread
        int[] pos = {-1};
        s.run(n + ": close screen", mc -> {
            mc.player.closeContainer();
            // a partial stack of the result: instant craft must merge onto it, not take a free slot
            DevTest.cmd(mc, "give @p minecraft:beacon 1");
        });
        s.sleep(5);
        s.run(n + ": build network", mc -> server(mc, (p, level) -> net.build(p, level, net.base(p))));
        s.sleep(40); // the grid boots
        s.run(n + ": prepare", mc -> server(mc, (p, level) -> net.prepare(p, level, net.base(p))));
        s.sleep(20);
        s.run(n + ": fill network", mc -> server(mc, (p, level) ->
                types.set(net.fill(p, level, net.base(p), TestNetwork.allItems()))));
        s.sleep(20);
        s.run(n + ": open terminal", mc -> server(mc, (p, level) -> net.open(p, level, net.base(p))));
        s.step(n + ": terminal screen", 200, mc -> Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0
                && (!net.isNetwork() || BookRuntime.networkCounts() != null));
        s.run(n + ": after open", net::afterOpen);
        s.step(n + ": ready to craft", 100, net::craftingReady);
        s.sleep(20);
        s.run(n + ": checks and numbers", mc -> {
            BookPanel p = Scenarios.panel();
            CraftabilityState st = BookRuntime.state();
            int minTypes = net.minTypes();
            s.check(types.get() > minTypes, n + ": network filled (" + types.get() + " item types)");
            s.check(p.debugIsActive(), n + ": book active next to the crafting terminal");
            s.check(Scenarios.categories(p).contains("minecraft:crafting"), n + ": crafting terminal shows crafting");
            s.log(n + ": present types=" + st.presentSize() + " candidates=" + st.candidateCount()
                    + " list=" + p.debugListSize() + " screen=" + mc.gui.screen().getClass().getSimpleName());
            s.check(st.presentSize() > minTypes, n + ": the network's items are counted (" + st.presentSize() + " types)");
            measure(s, mc, n, p);
            int hidden = net.filterView(mc, "zzzz");
            if (net.isNetwork()) { // the filter must have had an effect, or the check below says nothing
                s.check(hidden >= 0 && hidden < minTypes, n + ": the terminal's own search hides the items from its own view ("
                        + hidden + " shown)");
            }
            NetworkStock stock = StorageNetworks.forMenu(mc.player.containerMenu);
            if (net.isNetwork()) { // a storage whose slots are menu slots has no network adapter
                s.check(stock != null, n + ": a network adapter handles the terminal");
            }
            if (stock != null) {
                long[] seen = {0};
                stock.forEach(mc.player.containerMenu, (stack, amount) -> seen[0]++);
                s.check(seen[0] > minTypes, n + ": the terminal's own search does not hide items from the book ("
                        + seen[0] + " types)");
            }
            net.filterView(mc, "");
            p.debugSearch("beacon");
        });
        s.waitUpTo(n + ": beacon listed", 40, mc -> craftable(Scenarios.panel(), Items.BEACON));
        s.run(n + ": network-only recipe", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                if (idx.recipeResultItem[p.debugDisplayedRecipe(i)] == BuiltInRegistries.ITEM.getId(Items.BEACON)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0 && p.debugEntryCraftable(pos[0]), n + ": beacon craftable (nether star only in the network)");
            if (net.isNetwork()) {
                s.check(pos[0] >= 0 && p.debugNeedsNetwork(pos[0]), n + ": beacon marked as needing the network");
            } else {
                s.check(pos[0] >= 0 && !p.debugNeedsNetwork(pos[0]), n + ": beacon not marked as needing a network (storage slots)");
            }
            s.screenshot(mc, n + "-terminal");
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.sleep(20);
        boolean[] transfer = {true};
        s.run(n + ": transfer from the network", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            int slot = InstantCraftManager.findResultSlot(menu);
            ItemStack result = slot < 0 ? ItemStack.EMPTY : menu.getSlot(slot).getItem();
            transfer[0] = Scenarios.panel().debugStationTransfer();
            // not skipped silently: a handler that goes missing (the viewer's integration not loaded, a broken lookup)
            // would leave every craft check of this network unchecked
            boolean expected = net.expectsTransfer(BookRuntime.viewer().id());
            s.check(transfer[0] == expected, n + ": " + BookRuntime.viewer().id() + " has " + (expected ? "a" : "no")
                    + " transfer handler for this terminal, as expected (found " + transfer[0] + ")");
            if (!transfer[0]) {
                // the recipe viewer has no handler for this terminal: the book counts, clicks do nothing
                s.log(n + ": " + BookRuntime.viewer().id() + " has no transfer handler for this terminal");
                s.check(result.isEmpty(), n + ": without a handler a click does not touch the grid (result " + result + ")");
                s.screenshot(mc, n + "-transfer");
                return;
            }
            s.checkReal(result.is(Items.BEACON), n + ": clicking takes the ingredients from the network (result " + result + ")");
            if (net.hasScreenTab()) { // the tab starts closed: the transfer must open it like a click on its icon does
                s.checkReal(net.craftingTabOpen(mc), n + ": the transfer opened the crafting upgrade's tab on the screen");
            }
            s.screenshot(mc, n + "-transfer");
        });
        int[] beacons = {0};
        boolean[] instant = {false};
        s.run(n + ": instant craft on", mc -> FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT));
        s.sleep(5);
        s.run(n + ": instant craft click", mc -> {
            beacons[0] = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BEACON));
            BookPanel p = Scenarios.panel();
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(n + ": the instant craft is done", 100, mc -> !InstantCraftManager.armed() && !ChainCrafter.running()
                && (!transfer[0] || BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BEACON)) > beacons[0]));
        // a stack that a stale slot left there is put down a few ticks later (InstantCraftManager.recoverCursor)
        s.waitUpTo(n + ": the cursor is empty", 20, mc -> mc.player.containerMenu.getCarried().isEmpty());
        s.run(n + ": instant craft result", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            int now = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BEACON));
            if (!transfer[0]) {
                s.check(now == beacons[0], n + ": without a handler instant craft crafts nothing (beacons " + beacons[0] + " -> "
                        + now + ")");
                FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
                return;
            }
            instant[0] = true;
            // terminals refill the grid from the network, so the result slot is not empty again
            s.checkReal(now == beacons[0] + 1, n + ": instant craft without shift crafts once in the terminal (beacons "
                    + beacons[0] + " -> " + now + ")");
            s.checkReal(menu.getCarried().isEmpty(), n + ": nothing left on the cursor");
            if (net.hasScreenTab()) { // a second transfer with the tab open must leave it open (not toggle it)
                s.checkReal(net.craftingTabOpen(mc), n + ": the crafting upgrade's tab is still open after the second transfer");
            }
            // one beacon given before the terminal opened, one crafted
            java.util.List<Integer> inv = inventoryStacks(mc, Items.BEACON);
            java.util.List<Integer> sto = storageStacks(menu, Items.BEACON);
            if (net.resultsIntoStorage()) {
                s.checkReal(inv.equals(java.util.List.of(1)) && sto.equals(java.util.List.of(1)), n
                        + ": the result goes into the storage's empty slot, not onto the inventory's stack (beacon stacks: inventory "
                        + inv + ", storage " + sto + ")");
            } else {
                s.checkReal(inv.equals(java.util.List.of(2)), n + ": the result merges onto the beacon stack in the inventory"
                        + " (stacks " + inv + ")");
            }
            if (now != beacons[0] + 1) {
                int slot = InstantCraftManager.findResultSlot(menu);
                s.log("  result slot " + slot + " " + (slot < 0 ? "-" : menu.getSlot(slot).getItem())
                        + " inv beacons=" + mc.player.getInventory().countItem(Items.BEACON) + " free=" + mc.player.getInventory().getFreeSlot());
                s.screenshot(mc, n + "-instant");
            }
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
        });
        s.sleep(3);
        partialStack(s, n, net, instant);
        // the network changes: no more ghast tears -> the end crystal is no longer craftable (the
        // nether star would not do: the terminal refilled its grid with one, and the grid counts)
        boolean[] before = {false};
        s.run(n + ": end crystal search", mc -> Scenarios.panel().debugSearch("end crystal"));
        // the terminal's client list follows the crafts above asynchronously (AE2): wait up to 2 s
        int[] waited = {0};
        s.step(n + ": wait for the end crystal", 60, mc -> craftable(Scenarios.panel(), Items.END_CRYSTAL) || ++waited[0] >= 40);
        s.run(n + ": end crystal from the network", mc -> {
            before[0] = craftable(Scenarios.panel(), Items.END_CRYSTAL);
            s.check(before[0], n + ": end crystal craftable (ghast tear only in the network)");
            Scenarios.panel().debugSearch("");
        });
        var taken = new java.util.concurrent.atomic.AtomicLong();
        s.run(n + ": take the ghast tears out", mc -> {
            mc.player.closeContainer();
            server(mc, (p, level) -> taken.set(net.extractAll(level, net.base(p), Items.GHAST_TEAR)));
        });
        s.sleep(5);
        s.run(n + ": reopen terminal", mc -> server(mc, (p, level) -> net.open(p, level, net.base(p))));
        s.step(n + ": terminal again", 200, mc -> Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0
                && (!net.isNetwork() || BookRuntime.networkCounts() != null));
        s.run(n + ": after reopen", net::afterOpen);
        s.step(n + ": ready again", 100, net::craftingReady);
        s.run(n + ": search again", mc -> Scenarios.panel().debugSearch("end crystal"));
        s.waitUpTo(n + ": the end crystal is gone", 60, mc -> !craftable(Scenarios.panel(), Items.END_CRYSTAL));
        s.run(n + ": book follows the network", mc -> {
            boolean now = craftable(Scenarios.panel(), Items.END_CRYSTAL);
            s.check(before[0] && taken.get() > 0 && !now, n + ": without ghast tears in the network the end crystal is no longer craftable ("
                    + taken.get() + " taken out)");
            Scenarios.panel().debugSearch("");
        });
        closedResultSlot(s, n, net);
        reopenCraftingTab(s, n, net);
        staleTargetSlot(s, n, net);
        playerPickup(s, n, net);
        // the test inventory has few free slots: the next network's instant craft needs one
        s.run(n + ": clear beacons", mc -> {
            mc.player.closeContainer();
            DevTest.cmd(mc, "clear @p minecraft:beacon");
            net.finish(mc);
        });
        s.sleep(3);
    }

    /**
     * A result slot that does not give its result out (Traveler's Backpack with its crafting tab closed): instant craft
     * must stop there. Its clicks would otherwise pick up the stacks of the slots the result was meant for. The recipe is
     * transferred (tab open, result shown), the tab is closed, one craft is asked for through the same call instant
     * craft uses: nothing may move and nothing may stay on the cursor.
     */
    private static void closedResultSlot(Scenario s, String n, TestNetwork net) {
        if (!net.hasResultTab()) {
            return;
        }
        String label = n + ": closed result slot: ";
        int[] pos = {-1};
        java.util.List<ItemStack> before = new java.util.ArrayList<>();
        boolean[] ready = {false};
        s.run(label + "search", mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            // a stack of the result item in the storage and one in the inventory: the stacks instant craft would put the result
            // onto, which its clicks would pick up if the result slot did not stop them (an empty slot as the target would not show it)
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            DevTest.cmd(mc, "give @p minecraft:blaze_powder 10");
            if (net.resultsIntoStorage()) { // the storage comes first for results: its stack is the target
                server(mc, (p, level) -> net.insert(p, new ItemStack(Items.BLAZE_POWDER, 10)));
            }
            Scenarios.panel().debugSearch("blaze powder");
        });
        s.waitUpTo(label + "blaze powder listed", 40, mc -> craftable(Scenarios.panel(), Items.BLAZE_POWDER));
        s.run(label + "click", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                int r = p.debugDisplayedRecipe(i);
                if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)
                        && idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:crafting") && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, label + "blaze powder craftable");
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(label + "the result is shown", 60, mc -> resultIs(mc, Items.BLAZE_POWDER));
        s.run(label + "close the tab", mc -> {
            ready[0] = resultIs(mc, Items.BLAZE_POWDER);
            s.check(ready[0], label + "the transfer put the blaze rod recipe's result into the result slot");
            if (ready[0]) {
                net.setResultTab(mc, false);
            }
        });
        // the slot must really refuse now, or the check below would say nothing
        s.waitUpTo(label + "the slot refuses", 60, mc -> !ready[0] || !resultMayBePicked(mc));
        s.run(label + "ask for one craft", mc -> {
            if (!ready[0]) {
                return;
            }
            s.check(!resultMayBePicked(mc), label + "with the tab closed the result slot does not give its result out");
            AbstractContainerMenu menu = mc.player.containerMenu;
            before.clear();
            for (net.minecraft.world.inventory.Slot slot : menu.slots) {
                before.add(slot.getItem().copy());
            }
            s.log(label + "terminal=" + StorageNetworks.isTerminal(menu) + " inventory blaze powder " + inventoryStacks(mc, Items.BLAZE_POWDER)
                    + " storage " + storageStacks(menu, Items.BLAZE_POWDER) + " carried " + menu.getCarried());
            InstantCraftManager.takeResult(mc, menu, InstantCraftManager.findResultSlot(menu), false);
        });
        s.sleep(8); // the server's answers to whatever the clicks did
        s.run(label + "nothing moved", mc -> {
            if (!ready[0]) {
                return;
            }
            AbstractContainerMenu menu = mc.player.containerMenu;
            int result = InstantCraftManager.findResultSlot(menu);
            java.util.List<String> changed = new java.util.ArrayList<>();
            for (int i = 0; i < menu.slots.size() && i < before.size(); i++) {
                ItemStack now = menu.slots.get(i).getItem();
                if (i != result && !ItemStack.matches(now, before.get(i))) {
                    changed.add("slot " + i + ": " + before.get(i) + " -> " + now);
                }
            }
            s.check(menu.getCarried().isEmpty(), label + "nothing is left on the cursor (" + menu.getCarried() + ")");
            s.check(changed.isEmpty(), label + "no stack moved (" + changed + ")");
            // leave the screen as the next steps expect it: cursor empty, tab open again
            if (!menu.getCarried().isEmpty()) {
                mc.player.closeContainer();
            } else {
                net.setResultTab(mc, true);
            }
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            if (net.resultsIntoStorage()) {
                server(mc, (p, level) -> net.extractAll(level, net.base(p), Items.BLAZE_POWDER));
            }
            Scenarios.panel().debugSearch("");
        });
        s.sleep(5);
    }

    /**
     * The player closed the crafting upgrade's tab again: the next transfer from the book opens it again (the screen's tab, not only
     * the menu's state) and the recipe lands in the grid.
     */
    private static void reopenCraftingTab(Scenario s, String n, TestNetwork net) {
        if (!net.hasScreenTab()) {
            return;
        }
        String label = n + ": reopen tab: ";
        int[] pos = {-1};
        s.run(label + "close the tab, search", mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            net.closeCraftingTab(mc);
            s.check(!net.craftingTabOpen(mc), label + "the tab is closed on the screen");
            Scenarios.panel().debugSearch("blaze powder");
        });
        s.waitUpTo(label + "blaze powder listed", 40, mc -> craftable(Scenarios.panel(), Items.BLAZE_POWDER));
        s.run(label + "click", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                int r = p.debugDisplayedRecipe(i);
                if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)
                        && idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:crafting") && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, label + "blaze powder craftable");
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(label + "the result is shown", 60, mc -> pos[0] < 0 || resultIs(mc, Items.BLAZE_POWDER));
        s.run(label + "check", mc -> {
            s.checkReal(resultIs(mc, Items.BLAZE_POWDER), label + "the transfer put the blaze rod recipe's result into the result slot");
            s.checkReal(net.craftingTabOpen(mc), label + "the transfer opened the closed tab on the screen");
            s.screenshot(mc, n + "-reopened-tab");
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            Scenarios.panel().debugSearch("");
        });
        s.sleep(5);
    }

    /**
     * The client's copy of a target slot is out of date (the server's packets of a transfer only partly applied on a loaded
     * machine): the slot looks empty, holds glass on the server, and the instant craft's click swaps. The glass that
     * the server's correction puts on the cursor must be put down again, and nothing may be lost. Made by putting glass into
     * the first empty storage slot on the server (the menu slot itself) and emptying that slot on the client only.
     */
    private static void staleTargetSlot(Scenario s, String n, TestNetwork net) {
        if (!net.resultsIntoStorage()) {
            return;
        }
        String label = n + ": stale target slot: ";
        int[] pos = {-1};
        int[] slot = {-1};
        int[] glass = {0};
        boolean[] ready = {false};
        boolean[] saw = {false};
        s.run(label + "search", mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            // room for the rods the transfer puts back out of the grid and one empty slot more
            java.util.List<Integer> free = new java.util.ArrayList<>();
            AbstractContainerMenu menu = mc.player.containerMenu;
            for (int i : StorageNetworks.resultStorageSlots(menu)) {
                ItemStack in = menu.getSlot(i).getItem();
                if (free.size() < 2 && !in.is(Items.BLAZE_ROD) && !in.is(Items.GLASS)) {
                    free.add(i);
                }
            }
            server(mc, (p, level) -> free.forEach(i -> p.containerMenu.getSlot(i).set(ItemStack.EMPTY)));
            Scenarios.panel().debugSearch("blaze powder");
        });
        s.sleep(5);
        s.waitUpTo(label + "blaze powder listed", 40, mc -> craftable(Scenarios.panel(), Items.BLAZE_POWDER));
        s.run(label + "click", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                int r = p.debugDisplayedRecipe(i);
                if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)
                        && idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:crafting") && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, label + "blaze powder craftable");
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(label + "the result is shown", 60, mc -> resultIs(mc, Items.BLAZE_POWDER));
        s.run(label + "glass into the first empty storage slot", mc -> {
            ready[0] = resultIs(mc, Items.BLAZE_POWDER);
            s.check(ready[0], label + "the transfer put the result into the result slot");
            AbstractContainerMenu menu = mc.player.containerMenu;
            for (int i : StorageNetworks.resultStorageSlots(menu)) {
                if (slot[0] < 0 && menu.getSlot(i).getItem().isEmpty()) {
                    slot[0] = i;
                }
            }
            s.check(slot[0] >= 0, label + "the storage has an empty slot");
            ready[0] &= slot[0] >= 0;
            if (ready[0]) {
                glass[0] = countGlass(menu);
                int target = slot[0]; // the storage's own insert may merge or sort elsewhere: set the menu slot itself
                server(mc, (p, level) -> p.containerMenu.getSlot(target).set(new ItemStack(Items.GLASS, 1)));
            }
        });
        s.waitUpTo(label + "the glass reaches the client", 40, mc -> !ready[0]
                || mc.player.containerMenu.getSlot(slot[0]).getItem().is(Items.GLASS));
        s.run(label + "empty it on the client only, ask for one craft", mc -> {
            if (!ready[0]) {
                return;
            }
            AbstractContainerMenu menu = mc.player.containerMenu;
            s.check(menu.getSlot(slot[0]).getItem().is(Items.GLASS), label + "the server put the glass into the slot the craft would use first");
            menu.getSlot(slot[0]).set(ItemStack.EMPTY); // only the client's copy: the server still holds the glass there
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT);
            InstantCraftManager.takeResult(mc, menu, InstantCraftManager.findResultSlot(menu), false);
        });
        s.step(label + "the stray stack is put down", 80, mc -> {
            if (!ready[0]) {
                return true;
            }
            boolean carried = !mc.player.containerMenu.getCarried().isEmpty();
            saw[0] |= carried;
            return saw[0] && !carried;
        });
        s.run(label + "nothing lost", mc -> {
            if (!ready[0]) {
                return;
            }
            AbstractContainerMenu menu = mc.player.containerMenu;
            s.check(saw[0], label + "the stale slot left a stack on the cursor (the check's own setup worked; slot " + slot[0]
                    + " holds " + menu.getSlot(slot[0]).getItem() + ", result slot "
                    + menu.getSlot(InstantCraftManager.findResultSlot(menu)).getItem() + ", blaze powder storage "
                    + storageStacks(menu, Items.BLAZE_POWDER) + ", inventory " + inventoryStacks(mc, Items.BLAZE_POWDER) + ")");
            s.check(menu.getCarried().isEmpty(), label + "the cursor is empty again (" + menu.getCarried() + ")");
            s.check(countGlass(menu) == glass[0] + 1, label + "the glass is in a slot again, none lost (" + countGlass(menu) + ", expected "
                    + (glass[0] + 1) + ")");
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            server(mc, (p, level) -> {
                net.extractAll(level, net.base(p), Items.BLAZE_POWDER);
                net.extractAll(level, net.base(p), Items.GLASS);
                net.insert(p, new ItemStack(Items.GLASS, 64));
            });
            Scenarios.panel().debugSearch("");
        });
        s.sleep(5);
    }

    /**
     * A stack the player picks up right after an instant craft (a real click through the loader's event path, inside the
     * book's cursor check window) is theirs: it must stay on the cursor, the book may only put down what its own clicks left.
     */
    private static void playerPickup(Scenario s, String n, TestNetwork net) {
        if (!net.resultsIntoStorage()) {
            return;
        }
        String label = n + ": player pickup: ";
        int[] pos = {-1};
        int[] slot = {-1};
        boolean[] ready = {false};
        int[] emptyTicks = {0};
        ItemStack[] picked = {ItemStack.EMPTY};
        s.run(label + "search", mc -> {
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            Scenarios.panel().debugSearch("blaze powder");
        });
        s.waitUpTo(label + "blaze powder listed", 40, mc -> craftable(Scenarios.panel(), Items.BLAZE_POWDER));
        s.run(label + "click", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                int r = p.debugDisplayedRecipe(i);
                if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)
                        && idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:crafting") && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, label + "blaze powder craftable");
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(label + "the result is shown", 60, mc -> resultIs(mc, Items.BLAZE_POWDER));
        s.run(label + "craft once", mc -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            ready[0] = resultIs(mc, Items.BLAZE_POWDER);
            for (int i = 0; i < menu.slots.size(); i++) {
                net.minecraft.world.inventory.Slot sl = menu.slots.get(i);
                if (slot[0] < 0 && sl.container instanceof net.minecraft.world.entity.player.Inventory && sl.getContainerSlot() < 36
                        && !sl.getItem().isEmpty() && !sl.getItem().is(Items.BLAZE_POWDER)) {
                    slot[0] = i;
                }
            }
            s.check(ready[0] && slot[0] >= 0, label + "a result to take and a stack to pick up myself");
            ready[0] &= slot[0] >= 0;
            if (ready[0]) {
                picked[0] = menu.getSlot(slot[0]).getItem().copy();
                InstantCraftManager.takeResult(mc, menu, InstantCraftManager.findResultSlot(menu), false);
            }
        });
        s.run(label + "pick up a stack with a real click", mc -> {
            if (!ready[0]) {
                return;
            }
            net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen =
                    (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) mc.gui.screen();
            net.minecraft.world.inventory.Slot sl = mc.player.containerMenu.getSlot(slot[0]);
            int x = org.overengineer.fastcraftbook.platform.Platform.get().guiLeft(screen) + sl.x + 8;
            int y = org.overengineer.fastcraftbook.platform.Platform.get().guiTop(screen) + sl.y + 8;
            DevTest.click(mc, x, y, DevTest.LEFT); // the loader's event (the book's hook), which only the loader's glue fires
            screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y,
                    new net.minecraft.client.input.MouseButtonInfo(DevTest.LEFT, 0)), false); // then the host screen picks the stack up
        });
        // longer than the book's window (40 ticks after the clicks)
        int[] waited = {0};
        s.step(label + "the stack stays on the cursor", 60, mc -> {
            if (!ready[0]) {
                return true;
            }
            // the server's answer to the craft's clicks can empty the client's cursor for a moment, before its answer to the
            // pickup fills it again; what the book puts down is gone from the cursor for good
            if (mc.player.containerMenu.getCarried().isEmpty()) {
                emptyTicks[0]++;
            }
            return ++waited[0] >= 50; // always the full time: the book may act late in its window
        });
        s.run(label + "check, put it back", mc -> {
            if (!ready[0]) {
                return;
            }
            AbstractContainerMenu menu = mc.player.containerMenu;
            s.check(ItemStack.matches(menu.getCarried(), picked[0]),
                    label + "the stack the player picked up stays on the cursor (" + menu.getCarried() + ", picked " + picked[0]
                            + ", ticks with an empty cursor: " + emptyTicks[0] + ")");
            if (!menu.getCarried().isEmpty()) {
                mc.player.closeContainer(); // puts the stack back; the next step reopens what it needs
            }
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            server(mc, (p, level) -> net.extractAll(level, net.base(p), Items.BLAZE_POWDER));
            Scenarios.panel().debugSearch("");
        });
        s.sleep(5);
    }

    /** Glass in the menu's slots and on the cursor. */
    private static int countGlass(AbstractContainerMenu menu) {
        int n = menu.getCarried().is(Items.GLASS) ? menu.getCarried().getCount() : 0;
        for (net.minecraft.world.inventory.Slot slot : menu.slots) {
            if (slot.getItem().is(Items.GLASS)) {
                n += slot.getItem().getCount();
            }
        }
        return n;
    }

    private static boolean resultIs(Minecraft mc, net.minecraft.world.item.Item item) {
        AbstractContainerMenu menu = mc.player.containerMenu;
        int slot = InstantCraftManager.findResultSlot(menu);
        return slot >= 0 && menu.getSlot(slot).getItem().is(item);
    }

    private static boolean resultMayBePicked(Minecraft mc) {
        AbstractContainerMenu menu = mc.player.containerMenu;
        int slot = InstantCraftManager.findResultSlot(menu);
        return slot >= 0 && menu.getSlot(slot).mayPickup(mc.player);
    }

    /**
     * Where a result that comes two at a time goes (blaze rod -> 2 blaze powder). In a storage with
     * room (a backpack): into the storage, onto its stack of 63 and the rest into an empty slot of
     * it, while the inventory's own stack stays as it is; then the same with the storage filled up.
     * A full storage (the barrel, the backpack filled up) and a network terminal: only into the
     * inventory, onto its stack of 63 and the rest into one other slot (a network never takes a
     * result, although it holds blaze powder too). Runs only where the beacon's instant craft ran.
     */
    private static void partialStack(Scenario s, String n, TestNetwork net, boolean[] instant) {
        if (net.resultsIntoStorage()) {
            powderCase(s, n, "storage with room", instant, mc -> {
                server(mc, (p, level) -> net.insert(p, new ItemStack(Items.BLAZE_POWDER, 63)));
                DevTest.cmd(mc, "give @p minecraft:blaze_powder 10");
            }, mc -> {
                java.util.List<Integer> sto = storageStacks(mc.player.containerMenu, Items.BLAZE_POWDER);
                java.util.List<Integer> inv = inventoryStacks(mc, Items.BLAZE_POWDER);
                ItemStack carried = mc.player.containerMenu.getCarried();
                s.checkReal(sto.equals(java.util.List.of(1, 64)) && inv.equals(java.util.List.of(10)) && carried.isEmpty(), n
                        + ": in a storage with room the result fills its stack up to 64 and puts the rest into its empty slot,"
                        + " the inventory's stack stays (blaze powder stacks: storage " + sto + ", inventory " + inv
                        + ", cursor " + carried + ")");
            });
            if (net.hasResultToggle()) {
                // the storage's own switch off: the inventory comes first, the storage only after it
                s.run(n + ": switch results to the inventory", mc -> server(mc, (p, level) -> {
                    net.extractAll(level, net.base(p), Items.BLAZE_POWDER);
                    net.insert(p, new ItemStack(Items.BLAZE_POWDER, 63));
                    net.setResultsToStorage(p, false);
                }));
                // the client's menu must show the switch off, or the check below would test the old setting
                s.waitUpTo(n + ": the switch reaches the client", 40, mc -> !StorageNetworks.resultsToStorageFirst(mc.player.containerMenu));
                s.run(n + ": the book reads the switch", mc -> s.check(!StorageNetworks.resultsToStorageFirst(mc.player.containerMenu),
                        n + ": the storage's switch is off on the client"));
                powderCase(s, n, "switch off", instant, mc -> DevTest.cmd(mc, "give @p minecraft:blaze_powder 63"), mc -> {
                    java.util.List<Integer> sto = storageStacks(mc.player.containerMenu, Items.BLAZE_POWDER);
                    java.util.List<Integer> inv = inventoryStacks(mc, Items.BLAZE_POWDER);
                    ItemStack carried = mc.player.containerMenu.getCarried();
                    s.checkReal(inv.equals(java.util.List.of(1, 64)) && sto.equals(java.util.List.of(63)) && carried.isEmpty(), n
                            + ": with the storage's switch off the result goes to the inventory first, the storage's stack"
                            + " stays (blaze powder stacks: inventory " + inv + ", storage " + sto + ", cursor " + carried + ")");
                });
                s.run(n + ": switch results to the storage again", mc -> server(mc, (p, level) -> net.setResultsToStorage(p, true)));
                s.sleep(5);
            }
            s.run(n + ": fill the storage up", mc -> server(mc, (p, level) -> {
                net.extractAll(level, net.base(p), Items.BLAZE_POWDER);
                net.fillUp(p, TestNetwork.allItems());
            }));
            s.sleep(10);
        }
        powderCase(s, n, net.isNetwork() ? "network" : "full storage", instant,
                mc -> DevTest.cmd(mc, "give @p minecraft:blaze_powder 63"), mc -> {
                    java.util.List<Integer> inv = inventoryStacks(mc, Items.BLAZE_POWDER);
                    ItemStack carried = mc.player.containerMenu.getCarried();
                    s.checkReal(inv.equals(java.util.List.of(1, 64)) && carried.isEmpty(), n
                            + (net.isNetwork() ? ": a network terminal puts the result only into the inventory (the network holds blaze powder too):"
                            : ": the storage is full: the result goes to the inventory:")
                            + " it fills the stack up to 64 and puts the rest into one other slot (blaze powder stacks " + inv
                            + ", cursor " + carried + ")");
                });
        // Shift: 20 items are 10 crafts, although the grid is refilled as long as there are rods
        int[] had = {0, 0};
        powderCase(s, n, "shift", instant, mc -> {
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_SHIFT_AMOUNT, 20);
            BookPanel.debugShift = true;
        }, mc -> {
            BookPanel.debugShift = null;
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_SHIFT_AMOUNT, 64);
            int made = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)) - had[0];
            int used = had[1] - BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_ROD));
            ItemStack carried = mc.player.containerMenu.getCarried();
            int want = Math.min(10, had[1]);
            s.checkReal(had[1] > 1 && used == want && made == 2 * want && carried.isEmpty(), n + ": Shift + click with a limit of 20 makes "
                    + 2 * want + " blaze powder (made " + made + ", rods used " + used + " of " + had[1] + ", cursor " + carried + ")");
            if (net.resultsIntoStorage()) { // the rods that went into the grid made room there: later checks expect no powder
                server(mc, (p, level) -> net.extractAll(level, net.base(p), Items.BLAZE_POWDER));
            }
        }, had);
        wheelCase(s, n, net, instant);
    }

    /** The mouse wheel over blaze powder in a terminal that refills its grid (M40): three crafts, no more. */
    private static void wheelCase(Scenario s, String n, TestNetwork net, boolean[] instant) {
        String label = n + ": wheel amount: ";
        int[] at = {-1, -1};
        int[] had = {0, 0};
        s.run(label + "search", mc -> {
            if (instant[0]) {
                Scenarios.panel().debugSearch("blaze powder");
            }
        });
        s.waitUpTo(label + "blaze powder listed", 40, mc -> !instant[0] || craftable(Scenarios.panel(), Items.BLAZE_POWDER));
        s.run(label + "hover", mc -> {
            BookPanel p = Scenarios.panel();
            for (int i = 0; instant[0] && i < Math.min(p.debugListSize(), 10); i++) {
                if (BookRuntime.index().recipeResultItem[p.debugDisplayedRecipe(i)] == BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)
                        && p.debugEntryCraftable(i)) {
                    at[0] = p.debugCellCenter(i)[0];
                    at[1] = p.debugCellCenter(i)[1];
                    DevTest.hover(mc, at[0], at[1]);
                    break;
                }
            }
        });
        s.waitUpTo(label + "the book sees the hover", 60, mc -> !instant[0] || Scenarios.panel().debugHoveredRecipe() >= 0);
        s.run(label + "wheel and click", mc -> {
            if (!instant[0]) {
                return;
            }
            BookPanel.debugCtrl = true;
            DevHooks.get().scroll(mc.gui.screen(), at[0], at[1], 1);
            DevHooks.get().scroll(mc.gui.screen(), at[0], at[1], 1);
            BookPanel.debugCtrl = null;
            s.checkReal(Scenarios.panel().debugAmount() == 6, label + "two steps up are 3 crafts, 6 blaze powder (" + Scenarios.panel().debugAmount() + ")");
            had[0] = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER));
            had[1] = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_ROD));
            DevTest.click(mc, at[0], at[1], DevTest.LEFT);
        });
        s.waitUpTo(label + "the craft is done", 100, mc -> !instant[0] || !ChainCrafter.running()
                && !org.overengineer.fastcraftbook.feature.StackCrafter.running());
        s.waitUpTo(label + "the rods are counted", 100, mc -> !instant[0]
                || had[1] - BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_ROD)) >= 3);
        s.sleep(5); // more than asked for would arrive now
        s.run(label + "result", mc -> {
            DevTest.hover(mc, -100, -100);
            if (!instant[0]) {
                return;
            }
            int made = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)) - had[0];
            int used = had[1] - BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_ROD));
            s.checkReal(made == 6 && used == 3 && mc.player.containerMenu.getCarried().isEmpty(), label + "a click makes them, with instant craft off"
                    + " (made " + made + ", rods used " + used + " of " + had[1] + ", cursor " + mc.player.containerMenu.getCarried() + ")");
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            if (net.resultsIntoStorage()) {
                server(mc, (p, level) -> net.extractAll(level, net.base(p), Items.BLAZE_POWDER));
            }
            Scenarios.panel().debugSearch("");
        });
        s.sleep(3);
    }

    /** One instant craft of blaze powder: {@code prepare} sets up the stacks, {@code expect} checks where the result went. */
    private static void powderCase(Scenario s, String n, String label, boolean[] instant,
                                   java.util.function.Consumer<Minecraft> prepare, java.util.function.Consumer<Minecraft> expect) {
        powderCase(s, n, label, instant, prepare, expect, new int[2]);
    }

    /** {@code had}: gets the blaze powder and the blaze rods at hand before the click. */
    private static void powderCase(Scenario s, String n, String label, boolean[] instant,
                                   java.util.function.Consumer<Minecraft> prepare, java.util.function.Consumer<Minecraft> expect, int[] had) {
        int[] pos = {-1};
        s.run(n + ": " + label + ": prepare", mc -> {
            if (!instant[0]) {
                return;
            }
            DevTest.cmd(mc, "clear @p minecraft:beacon"); // free the slots the beacons took
            prepare.accept(mc);
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.INSTANT);
        });
        s.sleep(5);
        s.run(n + ": " + label + ": search", mc -> {
            if (instant[0]) {
                Scenarios.panel().debugSearch("blaze powder");
            }
        });
        s.waitUpTo(n + ": " + label + ": blaze powder listed", 40, mc -> !instant[0] || craftable(Scenarios.panel(), Items.BLAZE_POWDER));
        s.run(n + ": " + label + ": click", mc -> {
            if (!instant[0]) {
                return;
            }
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
                int r = p.debugDisplayedRecipe(i);
                if (idx.recipeResultItem[r] == BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER)
                        && idx.categoryUid[idx.recipeCategoryId[r]].equals("minecraft:crafting") && p.debugEntryCraftable(i)) {
                    pos[0] = i;
                    break;
                }
            }
            s.check(pos[0] >= 0, n + ": " + label + ": blaze powder craftable");
            had[0] = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_POWDER));
            had[1] = BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_ROD));
            if (pos[0] >= 0) {
                int[] c = p.debugCellCenter(pos[0]);
                DevTest.click(mc, c[0], c[1], DevTest.LEFT);
            }
        });
        s.waitUpTo(n + ": " + label + ": the craft is done", 100, mc -> !instant[0] || !InstantCraftManager.armed() && !ChainCrafter.running()
                && !org.overengineer.fastcraftbook.feature.StackCrafter.running());
        s.sleep(2); // the server's answer to the last click
        // a terminal's list of the network follows the crafts with a delay (Refined Storage)
        s.waitUpTo(n + ": " + label + ": the rods are counted", 100, mc -> !instant[0] || !label.equals("shift")
                || had[1] - BookRuntime.state().count(BuiltInRegistries.ITEM.getId(Items.BLAZE_ROD)) >= Math.min(10, had[1]));
        s.run(n + ": " + label + ": result", mc -> {
            if (!instant[0]) {
                s.log("SKIP " + n + ": " + label + " (no instant craft here)");
                return;
            }
            expect.accept(mc);
            FastCraftBookConfig.setValue(FastCraftBookConfig.INSTANT_CRAFT_MODE, FastCraftBookConfig.InstantCraftMode.OFF);
            DevTest.cmd(mc, "clear @p minecraft:blaze_powder");
            Scenarios.panel().debugSearch("");
        });
        s.sleep(3);
    }

    /** Counts of the item's stacks in the player's main inventory and hotbar, sorted. */
    private static java.util.List<Integer> inventoryStacks(Minecraft mc, net.minecraft.world.item.Item item) {
        java.util.List<Integer> counts = new java.util.ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack in = mc.player.getInventory().getItem(i);
            if (in.is(item)) {
                counts.add(in.getCount());
            }
        }
        java.util.Collections.sort(counts);
        return counts;
    }

    /** Counts of the item's stacks in the open storage's own slots (backpack, barrel; none for a network), sorted. */
    private static java.util.List<Integer> storageStacks(AbstractContainerMenu menu, net.minecraft.world.item.Item item) {
        java.util.List<Integer> counts = new java.util.ArrayList<>();
        for (int i : StorageNetworks.resultStorageSlots(menu)) {
            ItemStack in = menu.getSlot(i).getItem();
            if (in.is(item)) {
                counts.add(in.getCount());
            }
        }
        java.util.Collections.sort(counts);
        return counts;
    }

    private static boolean craftable(BookPanel p, net.minecraft.world.item.Item item) {
        RecipeIndex idx = BookRuntime.index();
        boolean craftable = false;
        for (int i = 0; i < Math.min(p.debugListSize(), 10); i++) {
            if (idx.recipeResultItem[p.debugDisplayedRecipe(i)] == BuiltInRegistries.ITEM.getId(item)) {
                craftable |= p.debugEntryCraftable(i);
            }
        }
        return craftable;
    }

    /** Performance with the network's item types present (logged, not checked: see M01). */
    private static void measure(Scenario s, Minecraft mc, String n, BookPanel p) {
        RecipeIndex idx = BookRuntime.index();
        NetworkStock stock = StorageNetworks.forMenu(mc.player.containerMenu);
        int[] ids = new int[64];
        int[] am = new int[64];
        int[] size = {0};
        var inv = mc.player.getInventory();
        for (ItemStack stack : inv.getNonEquipmentItems()) {
            if (!stack.isEmpty()) {
                size[0] = put(ids, am, size[0], BuiltInRegistries.ITEM.getId(stack.getItem()), stack.getCount());
            }
        }
        int[][] grow = {ids, am};
        if (stock != null) {
            stock.forEach(mc.player.containerMenu, (stack, amount) -> {
                if (size[0] == grow[0].length) {
                    grow[0] = java.util.Arrays.copyOf(grow[0], size[0] * 2);
                    grow[1] = java.util.Arrays.copyOf(grow[1], size[0] * 2);
                }
                grow[0][size[0]] = BuiltInRegistries.ITEM.getId(stack.getItem());
                grow[1][size[0]] = (int) Math.min(amount, 1 << 24);
                size[0]++;
            });
        }
        long full = Long.MAX_VALUE;
        long delta = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            CraftabilityState st = new CraftabilityState(idx);
            long t0 = System.nanoTime();
            st.update(grow[0], grow[1], size[0]);
            long t1 = System.nanoTime();
            st.update(grow[0], grow[1], size[0] - 1);
            long t2 = System.nanoTime();
            full = Math.min(full, t1 - t0);
            delta = Math.min(delta, t2 - t1);
        }
        long open = Long.MAX_VALUE;
        long page = Long.MAX_VALUE;
        long search = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            open = Math.min(open, p.debugMeasureOpen());
            page = Math.min(page, p.debugMeasurePage());
            search = Math.min(search, p.debugMeasureSearch("i"));
            p.debugSearch("");
        }
        long[] only = p.debugMeasureCraftableOnly();
        s.log(n + " perf: types=" + size[0] + " casc.full=" + Diagnostics.ms(full) + "ms casc.delta=" + Diagnostics.ms(delta)
                + "ms open=" + Diagnostics.ms(open) + "ms page=" + Diagnostics.ms(page) + "ms search=" + Diagnostics.ms(search)
                + "ms craftableOnly=" + Diagnostics.ms(only[0]) + "ms (" + only[1] + " entries)");
    }

    private static int put(int[] ids, int[] am, int n, int id, int count) {
        if (n < ids.length) {
            ids[n] = id;
            am[n] = count;
            return n + 1;
        }
        return n;
    }
}
