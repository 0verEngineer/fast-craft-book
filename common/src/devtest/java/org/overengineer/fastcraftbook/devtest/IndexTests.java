package org.overengineer.fastcraftbook.devtest;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.IndexCacheStore;
import org.overengineer.fastcraftbook.viewer.ItemVariants;

import java.util.List;
import java.util.Set;

/**
 * The index build itself: a recipe whose data throws must not cost the whole index (ATM11), and
 * the disk cache is used per category.
 */
final class IndexTests {
    /** Read by the synthetic JEI plugin's broken recipe: its ingredients throw while this is set. */
    static volatile boolean brokenVanilla;
    static final ResourceLocation BROKEN_ID = ResourceLocation.fromNamespaceAndPath("fcbtest", "broken_vanilla");
    /** The same recipe in the EMI and REI test plugins (their own category; {@link EmiBrokenRecipePlugin}, {@link ReiBrokenRecipePlugin}). */
    static final ResourceLocation BROKEN_VIEWER_ID = ResourceLocation.fromNamespaceAndPath("fcbtest", "broken_viewer");
    /** Furnace recipes: JEI 15 (1.20.1) names the category minecraft:furnace, the others minecraft:smelting. */
    private static final List<String> STALE = List.of("minecraft:smelting", "minecraft:furnace");

    private IndexTests() {
    }

    static void add(Scenario s) {
        brokenRecipe(s, false);
        brokenRecipe(s, true);
        s.run("broken recipe: back to normal", mc -> {
            brokenVanilla = false;
            BookRuntime.debugClientThreadCategories = Set.of();
        });
        rebuild(s, "broken recipe: rebuild without it", true);
        cache(s);
        mainThreadOption(s);
        verifyCheck(s);
        swapWithOpenBook(s);
        progressTexts(s);
        provisionalIndex(s);
        waitingForViewer(s);
    }

    /**
     * M34: the world is joined, the viewer is still loading its recipes, and there is a cache file: the book shows the file
     * at once, with the hint that it may be out of date, and cannot move items from it. When the viewer is done the index
     * built from it replaces the provisional one and a recipe that changed meanwhile (the opaque test recipe: no hash over
     * the recipe object sees it) is right at the end.
     */
    private static void provisionalIndex(Scenario s) {
        RecipeIndex[] old = {null};
        int[] gen = {0};
        s.run("provisional: open the crafting table", mc -> DevTest.openBlock(mc, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE, 2));
        s.step("provisional: crafting screen", 100, mc -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen
                && Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
        // something to craft: the click below would fill the grid if the book let it
        s.run("provisional: give a log", mc -> DevTest.cmd(mc, "give @p minecraft:oak_log 1"));
        s.sleep(15);
        s.run("provisional: join again with the viewer still loading, a recipe changed meanwhile", mc -> {
            opaqueInput = net.minecraft.world.item.Items.GOLD_INGOT;
            opaqueOutput = net.minecraft.world.item.Items.EMERALD_BLOCK;
            opaqueCount = 3;
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild.generation();
            BookRuntime.debugBuildHoldMillis = 4000;
            BookRuntime.debugRestartWithHeldViewer();
        });
        s.step("provisional: the book shows the stand from the file", 20 * 20, mc -> BookRuntime.provisional()
                && Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0);
        s.waitFrames(5);
        s.run("provisional: waiting for the viewer", mc -> {
            var p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            s.check(BookRuntime.viewer() == null && BookRuntime.provisional(), "the provisional index has no viewer");
            boolean handles = false;
            for (int r = 0; r < idx.recipeCount && !handles; r++) {
                handles = idx.recipeHandle[r] != null;
            }
            s.check(!handles, "and no recipe handles");
            s.check(idx.recipeCount > 100 && p.debugListSize() > 0, "but all the recipes of the file, and the book lists some ("
                    + idx.recipeCount + " recipes, " + p.debugListSize() + " entries)");
            s.check(opaqueState(idx).equals(OPAQUE_ORIGINAL), "it is the old stand (" + opaqueState(idx) + ")");
            String hint = p.debugProvisionalHint();
            String expected = net.minecraft.network.chat.Component.translatable("fastcraftbook.provisional.waiting",
                    BookRuntime.waitingViewer() == null ? "JEI" : BookRuntime.waitingViewer()).getString();
            s.log("provisional: hint '" + hint.replace('\n', '/') + "'");
            s.check(!hint.isEmpty() && (hint.replace('\n', ' ').equals(expected) || hint.length() > 10),
                    "the book says that it is cached and what it waits for");
            s.check(BookRuntime.provisionalPhase() == org.overengineer.fastcraftbook.index.ProvisionalPhase.WAITING,
                    "phase: waiting for the viewer (" + BookRuntime.provisionalPhase() + ")");
            s.screenshot(mc, "provisional-waiting");
            // a click on an entry moves nothing: the index may be old and has no viewer to ask
            int[] cell = p.debugCellCenter(0);
            DevTest.hover(mc, cell[0], cell[1]);
        });
        s.waitFrames(3);
        int[] columns = {0};
        s.run("provisional: a narrow panel", mc -> {
            DevTest.hover(mc, -100, -100);
            columns[0] = FastCraftBookConfig.intValue(FastCraftBookConfig.PANEL_COLUMNS);
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_COLUMNS, 2);
        });
        s.waitFrames(4);
        s.run("provisional: the hint fits a narrow panel", mc -> {
            var p = Scenarios.panel();
            String hint = p.debugProvisionalHint();
            s.log("provisional: narrow hint '" + hint.replace('\n', '/') + "' in a panel " + p.debugPanelWidth() + " wide");
            s.check(p.debugPanelWidth() == 60, "the panel is two columns wide (" + p.debugPanelWidth() + ")");
            s.check(!hint.isEmpty() && hint.split("\n").length <= 3, "the hint is whole, in three lines or fewer (" + hint.replace('\n', '/') + ")");
            s.check(p.debugListSize() > 0, "and the grid keeps its rows");
            s.screenshot(mc, "provisional-narrow");
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_COLUMNS, columns[0]);
        });
        s.waitFrames(4);
        s.run("provisional: hover the first entry", mc -> {
            int[] cell = Scenarios.panel().debugCellCenter(0);
            DevTest.hover(mc, cell[0], cell[1]);
        });
        s.waitFrames(3);
        s.run("provisional: a click on an entry does nothing", mc -> {
            var p = Scenarios.panel();
            int[] cell = p.debugCellCenter(0);
            s.checkReal(p.debugEntryCraftable(0), "the first entry is craftable (the click would move items if it were allowed)");
            // (with 280,000 synthetic recipes the first entry has alternatives: its popup replaces the entry's tooltip)
            s.checkCleanList(p.debugTooltipText().contains(net.minecraft.network.chat.Component.translatable(
                    "fastcraftbook.provisional.disabled").getString()), "the tooltip says it is not available yet");
            s.screenshot(mc, "provisional-tooltip");
            DevTest.click(mc, cell[0], cell[1], DevTest.LEFT);
            int filled = 0;
            for (int i = 1; i <= 9; i++) {
                filled += mc.player.containerMenu.getSlot(i).getItem().isEmpty() ? 0 : 1;
            }
            s.check(filled == 0, "the crafting grid stays empty");
            DevTest.hover(mc, -100, -100);
            // the viewer is done: the build starts (and is held for a few seconds so the hint can be looked at)
            BookRuntime.debugHoldViewer = false;
        });
        s.step("provisional: the build from the viewer runs", 20 * 10, mc -> BookRuntime.provisionalPhase()
                == org.overengineer.fastcraftbook.index.ProvisionalPhase.CHECKING);
        s.waitFrames(5);
        s.run("provisional: checking", mc -> {
            var p = Scenarios.panel();
            String hint = p.debugProvisionalHint();
            s.log("provisional: hint '" + hint.replace('\n', '/') + "'");
            s.check(hint.contains("40"), "the hint shows the percentage of the build (" + hint.replace('\n', ' ') + ")");
            s.check(BookRuntime.provisional(), "the provisional index is still the one shown");
            s.screenshot(mc, "provisional-checking");
        });
        s.step("provisional: replaced by the index from the viewer", 20 * 60, mc -> !BookRuntime.provisional()
                && BookRuntime.lastVerify != null && BookRuntime.lastVerify.generation() > gen[0]
                && BookRuntime.lastBuild.generation() > BookRuntime.lastVerify.generation() && BookRuntime.index() != old[0]
                && BookRuntime.progress() == null);
        s.waitFrames(5);
        s.run("provisional: the end", mc -> {
            var p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            s.check(!BookRuntime.provisional() && BookRuntime.viewer() != null, "the index of the viewer is the active one");
            s.check(p.debugProvisionalHint().isEmpty(), "and the hint is gone");
            s.check(opaqueState(idx).equals(OPAQUE_CHANGED), "the recipe that changed meanwhile is right (" + opaqueState(idx) + ")");
            boolean handles = false;
            for (int r = 0; r < idx.recipeCount && !handles; r++) {
                handles = idx.recipeHandle[r] != null;
            }
            s.check(handles, "recipe handles are back");
            s.check(p.debugListSize() > 0, "the book lists entries");
            s.screenshot(mc, "provisional-done");
            opaqueInput = net.minecraft.world.item.Items.DIAMOND;
            opaqueOutput = net.minecraft.world.item.Items.EMERALD;
            opaqueCount = 1;
            BookRuntime.debugBuildHoldMillis = 0;
            DevTest.cmd(mc, "clear @p minecraft:oak_log");
            DevTest.closeContainer(mc);
        });
        rebuild(s, "provisional: back to the original recipes", true);
    }

    /**
     * M34: while the viewer is not done loading its recipes (JEI/EMI Optimizations adds them for minutes after the
     * login) the book says what it waits for, not "Building recipe index...". Without a cache file there is no earlier
     * stand to show either.
     */
    private static void waitingForViewer(Scenario s) {
        s.run("waiting: open the crafting table", mc -> DevTest.openBlock(mc, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE, 2));
        s.step("waiting: crafting screen", 100, mc -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen
                && Scenarios.panel() != null && Scenarios.panel().debugListSize() >= 0);
        s.sleep(5);
        s.run("waiting: the viewer is not done, no cache file", mc -> {
            BookRuntime.debugHoldViewer = true;
            BookRuntime.regenerate(); // deletes the cache files: nothing to show meanwhile
        });
        s.waitFrames(4);
        s.run("waiting: the book says what it waits for", mc -> {
            String waiting = BookRuntime.waitingViewer();
            String text = Scenarios.panel().debugIndexingText();
            s.check(waiting != null, "the runtime knows which viewer it waits for (" + waiting + ")");
            String expected = net.minecraft.network.chat.Component.translatable("fastcraftbook.waiting", waiting).getString();
            s.check(text.equals(expected) && text.contains(String.valueOf(waiting)), "the book names it (" + text + ")");
            s.check(!text.equals(net.minecraft.network.chat.Component.translatable("fastcraftbook.indexing").getString()),
                    "and does not say that it builds the index");
            s.check(BookRuntime.index() == null, "no index is shown without a cache file");
            s.screenshot(mc, "waiting-viewer");
            BookRuntime.debugHoldViewer = false;
        });
        s.step("waiting: the index comes when the viewer is done", 20 * 60, mc -> BookRuntime.index() != null && BookRuntime.state() != null
                && BookRuntime.progress() == null);
        s.run("waiting: nothing to wait for any more", mc -> {
            s.check(BookRuntime.waitingViewer() == null, "no viewer is waited for once the index is there");
            DevTest.closeContainer(mc);
        });
    }

    /**
     * ATM11: Aquaculture adds shapeless recipes whose ingredients throw when read. One of them
     * aborted the client-thread pass and the index was discarded. Now the recipe is skipped, on the
     * index thread as well as on the client thread.
     */
    private static void brokenRecipe(Scenario s, boolean clientThread) {
        String where = clientThread ? " (crafting read on the client thread)" : "";
        int[] before = {-1};
        int[] gen = {0};
        int[] warnings = {0};
        RecipeIndex[] old = {null};
        String[] id = {null};
        s.run("broken recipe: rebuild with throwing ingredients" + where, mc -> {
            RecipeIndex idx = BookRuntime.index();
            String viewer = BookRuntime.viewer() == null ? "" : BookRuntime.viewer().id();
            // each viewer has a test plugin with the recipe (JEI: SyntheticRecipesPlugin, EMI, REI: their own plugins)
            id[0] = (viewer.equals("jei") ? BROKEN_ID : BROKEN_VIEWER_ID).toString();
            if (!viewer.equals("jei") && !viewer.equals("emi") && !viewer.equals("rei")) {
                s.log("SKIP broken recipe" + where + " (no test plugin for the viewer '" + viewer + "')");
                return;
            }
            int broken = count(idx, id[0]);
            if (broken == 0 && !brokenVanilla) { // the test plugin's recipe is not in the index: the check below would pass vacuously
                s.check(false, "broken recipe" + where + ": the test recipe " + id[0] + " is in the index before the rebuild ("
                        + viewer + ")");
                return;
            }
            old[0] = idx;
            BookRuntime.BuildReport last = BookRuntime.lastBuild;
            gen[0] = last == null ? 0 : last.generation();
            warnings[0] = warningsAbout(id[0]);
            before[0] = idx.recipeCount + (brokenVanilla ? 1 : 0); // the second run starts without it
            brokenVanilla = true;
            BookRuntime.debugClientThreadCategories = clientThread ? Set.of("minecraft:crafting") : Set.of();
            BookRuntime.regenerate(); // without a cache: every category is read
        });
        // the index is published before the build's report is written: wait for both
        s.step("broken recipe: index built" + where, 20 * 60, mc -> before[0] < 0
                || BookRuntime.index() != null && BookRuntime.index() != old[0] && BookRuntime.lastBuild != null
                && BookRuntime.lastBuild.generation() > gen[0]);
        s.run("broken recipe: checks" + where, mc -> {
            if (before[0] < 0) {
                return;
            }
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport report = BookRuntime.lastBuild;
            s.check(idx != null && idx.recipeCount == before[0] - 1 && count(idx, id[0]) == 0,
                    "a recipe whose ingredients throw is skipped, the rest is indexed" + where + " ("
                            + (idx == null ? "no index" : idx.recipeCount + " of " + before[0]) + ", "
                            + BookRuntime.viewer().id() + ")");
            s.check(report != null && report.failed() == 1, "and counted for the warning line (" + (report == null ? "-" : report.failed())
                    + ")");
            s.check(warningsAbout(id[0]) == warnings[0] + 1, "and named in exactly one new warning line of the build (" + (warningsAbout(id[0])
                    - warnings[0]) + " new)");
        });
    }

    /** How many of the session's recent warnings are the "could not be read" line naming this recipe. */
    private static int warningsAbout(String id) {
        int n = 0;
        for (String w : org.overengineer.fastcraftbook.Diagnostics.recentWarnings()) {
            if (w.contains("could not be read from the recipe viewer") && w.contains("|" + id)) {
                n++;
            }
        }
        return n;
    }

    /** Builds again and waits for the result; {@code fresh}: without the disk cache. */
    private static void rebuild(Scenario s, String name, boolean fresh) {
        RecipeIndex[] old = {null};
        int[] gen = {0};
        s.run(name, mc -> {
            old[0] = BookRuntime.index();
            BookRuntime.BuildReport last = BookRuntime.lastBuild;
            gen[0] = last == null ? 0 : last.generation();
            if (fresh) {
                BookRuntime.regenerate();
            } else {
                BookRuntime.scheduleRebuild();
            }
        });
        s.step(name + ": done", 20 * 60, mc -> {
            BookRuntime.BuildReport last = BookRuntime.lastBuild;
            return BookRuntime.index() != null && BookRuntime.index() != old[0] && last != null && last.generation() > gen[0];
        });
    }

    /**
     * The disk cache (ATM10AA never hit it): a rebuild in the same session takes every category
     * from the cache, and a changed category is read again while the others come from the cache.
     * Either way the index is the same as a fresh build's.
     */
    private static void cache(Scenario s) {
        long[] fresh = {0};
        String[] stale = {null};
        s.run("cache: fingerprint of the fresh build", mc -> {
            fresh[0] = fingerprint(BookRuntime.index(), BookRuntime.variants());
            s.log("cache: fresh build " + BookRuntime.lastBuild);
        });
        rebuild(s, "cache: rebuild", false);
        s.run("cache: everything from the cache", mc -> {
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport r = BookRuntime.lastBuild;
            s.log("cache: load " + r);
            s.check(r.reused() == idx.categoryCount() && r.read().isEmpty() && !r.saved(),
                    "a rebuild takes every category from the disk cache (" + r.reused() + "/" + idx.categoryCount()
                            + " cached, read " + r.read() + ", " + String.format(java.util.Locale.ROOT, "%.1f", r.millis())
                            + " ms)");
            s.check(fingerprint(idx, BookRuntime.variants()) == fresh[0], "the cached index is the same as the fresh one");
            long workers = Thread.getAllStackTraces().keySet().stream()
                    .filter(t -> t.getName().startsWith("FastCraftBook-Hash-") && t.isAlive()).count();
            s.check(workers == 0, "no hash worker thread is left after the builds (" + workers + ")");
            // cached variants stay in their saved form; a stack is matched by encoding it
            ItemStack water = waterBottle();
            int v = BookRuntime.variants().variantOf(water);
            boolean used = false;
            for (int k = 0; k < idx.ingItemValues.length && v >= 0; k++) {
                used |= idx.ingItemValues[k] == v;
            }
            s.check(v >= BookRuntime.variants().firstId() && used && BookRuntime.variants().stack(v) != null,
                    "a water bottle is matched to its cached variant (" + v + ")");
            // N4: a big network of distinct component stacks of such an item must not make the miss memory forget everything
            var undecoded = BookRuntime.variants().anUndecodedItem();
            if (undecoded == null) {
                s.log("SKIP N4 (no item with undecoded cached variants)");
            } else {
                for (int i = 0; i < 6000; i++) {
                    ItemStack named = new ItemStack(undecoded);
                    named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                            net.minecraft.network.chat.Component.literal("fcb n4 #" + i));
                    BookRuntime.variants().variantOf(named);
                }
                int kept = BookRuntime.variants().missCount();
                s.check(kept == 6000, "6000 distinct stacks that are no variant are all remembered (" + kept + ")");
            }
            for (int c = 0; c < idx.categoryCount() && stale[0] == null; c++) {
                if (STALE.contains(idx.categoryUid[c])) {
                    stale[0] = idx.categoryUid[c];
                }
            }
            IndexCacheStore.debugStaleCategory = stale[0] != null ? stale[0] : idx.categoryUid[idx.categoryCount() - 1];
            stale[0] = IndexCacheStore.debugStaleCategory;
        });
        rebuild(s, "cache: rebuild with a changed category", false);
        s.run("cache: only the changed category is read", mc -> {
            IndexCacheStore.debugStaleCategory = null;
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport r = BookRuntime.lastBuild;
            s.log("cache: partial load " + r);
            s.check(r.read().equals(List.of(stale[0])) && r.reused() == idx.categoryCount() - 1 && r.saved(),
                    "a changed category is read again, the others come from the cache (read " + r.read() + ", "
                            + r.reused() + "/" + idx.categoryCount() + " cached)");
            s.check(fingerprint(idx, BookRuntime.variants()) == fresh[0], "and the index is still the same");
            // damage the file in the middle: the next build must not trust it
            s.check(damageCacheFile(), "a cache file was damaged for the next check");
        });
        rebuild(s, "cache: rebuild with a damaged file", false);
        s.run("cache: a damaged file is discarded", mc -> {
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport r = BookRuntime.lastBuild;
            s.log("cache: after damage " + r);
            s.check(r.reused() == 0 && r.saved(),
                    "a damaged cache file is not used and the file is written again ("
                            + r.reused() + "/" + idx.categoryCount() + " cached)");
            s.check(fingerprint(idx, BookRuntime.variants()) == fresh[0], "and the index is still the same");
            s.check(org.overengineer.fastcraftbook.Diagnostics.recentWarnings().stream().anyMatch(w -> w.contains("cache file discarded")),
                    "with one warning line");
        });
    }

    /**
     * The option mainThreadCategories is part of the cache: listing a category (or removing it again)
     * rebuilds the index by itself, and only that category is read again, the others come from the cache.
     */
    private static void mainThreadOption(Scenario s) {
        String[] uid = {null};
        RecipeIndex[] old = {null};
        int[] gen = {0};
        s.run("main thread option: list a category", mc -> {
            RecipeIndex idx = BookRuntime.index();
            for (int c = 0; c < idx.categoryCount() && uid[0] == null; c++) {
                if (STALE.contains(idx.categoryUid[c])) {
                    uid[0] = idx.categoryUid[c];
                }
            }
            if (uid[0] == null) {
                uid[0] = idx.categoryUid[idx.categoryCount() - 1];
            }
            old[0] = idx;
            gen[0] = BookRuntime.lastBuild.generation();
            FastCraftBookConfig.setValue(FastCraftBookConfig.MAIN_THREAD_CATEGORIES, List.of(uid[0]));
        });
        s.step("main thread option: rebuilt by itself", 20 * 60, mc -> {
            BookRuntime.BuildReport last = BookRuntime.lastBuild;
            return BookRuntime.index() != null && BookRuntime.index() != old[0] && last != null && last.generation() > gen[0];
        });
        s.run("main thread option: only that category was read", mc -> {
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport r = BookRuntime.lastBuild;
            s.log("main thread option: listed " + r);
            s.check(r.read().equals(List.of(uid[0])) && r.reused() == idx.categoryCount() - 1,
                    "a category listed in mainThreadCategories is read again, the others come from the cache (read "
                            + r.read() + ", " + r.reused() + "/" + idx.categoryCount() + " cached)");
            old[0] = idx;
            gen[0] = r.generation();
            FastCraftBookConfig.setValue(FastCraftBookConfig.MAIN_THREAD_CATEGORIES, List.of());
        });
        s.step("main thread option: rebuilt after removing it", 20 * 60, mc -> {
            BookRuntime.BuildReport last = BookRuntime.lastBuild;
            return BookRuntime.index() != null && BookRuntime.index() != old[0] && last != null && last.generation() > gen[0];
        });
        s.run("main thread option: removed", mc -> {
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport r = BookRuntime.lastBuild;
            s.log("main thread option: removed " + r);
            s.check(r.read().equals(List.of(uid[0])) && r.reused() == idx.categoryCount() - 1,
                    "and removed again, only that category is read again (read " + r.read() + ", " + r.reused() + "/"
                            + idx.categoryCount() + " cached)");
        });
    }


    // ---- M33: the background check of cached categories, and the progress shown while building and checking

    /** What the test recipes of the "opaque" categories of the viewers' test plugins say they need and give. */
    static volatile net.minecraft.world.item.Item opaqueInput = net.minecraft.world.item.Items.DIAMOND;
    static volatile net.minecraft.world.item.Item opaqueOutput = net.minecraft.world.item.Items.EMERALD;
    static volatile int opaqueCount = 1;
    /** Makes the opaque recipes change on every read (generated examples with random parts, ATM10: crafting, anvil). */
    static volatile boolean opaqueFlip;
    private static final java.util.concurrent.atomic.AtomicInteger FLIPS = new java.util.concurrent.atomic.AtomicInteger();

    /** What the opaque recipes ask for now. */
    static net.minecraft.world.item.Item opaqueInputNow() {
        if (!opaqueFlip) {
            return opaqueInput;
        }
        // three values: with two recipes per read an even cycle would repeat itself from read to read
        return switch (FLIPS.incrementAndGet() % 3) {
            case 0 -> net.minecraft.world.item.Items.GOLD_INGOT;
            case 1 -> net.minecraft.world.item.Items.DIAMOND;
            default -> net.minecraft.world.item.Items.EMERALD;
        };
    }
    private static final String OPAQUE_UID = "fcbtest:opaque";
    private static final String OPAQUE_ORIGINAL = "minecraft:diamond>minecraft:emerald x1";
    private static final String OPAQUE_CHANGED = "minecraft:gold_ingot>minecraft:emerald_block x3";

    /** Reads the book's progress every millisecond from a thread of its own, per progress object. */
    private static final class Sampler implements Runnable {
        volatile boolean stop;
        final List<Object[]> samples = new java.util.concurrent.CopyOnWriteArrayList<>();
        final Thread thread = new Thread(this, "fcb-devtest-progress");

        Sampler() {
            thread.setDaemon(true);
            thread.start();
        }

        @Override
        public void run() {
            while (!stop) {
                var p = BookRuntime.progress();
                if (p != null) {
                    samples.add(new Object[]{p, p.kind(), p.percent()});
                }
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }

        /** True if the number of every progress object only went up. */
        boolean monotone() {
            java.util.Map<Object, Integer> last = new java.util.IdentityHashMap<>();
            for (Object[] smp : samples) {
                int v = (Integer) smp[2];
                Integer before = last.put(smp[0], v);
                if (before != null && v < before) {
                    return false;
                }
            }
            return true;
        }

        boolean saw(org.overengineer.fastcraftbook.index.BuildProgress.Kind kind) {
            return samples.stream().anyMatch(smp -> smp[1] == kind);
        }

        long distinct(org.overengineer.fastcraftbook.index.BuildProgress.Kind kind) {
            return samples.stream().filter(smp -> smp[1] == kind).map(smp -> smp[2]).distinct().count();
        }

        String summary() {
            return samples.size() + " samples, build " + distinct(org.overengineer.fastcraftbook.index.BuildProgress.Kind.BUILD)
                    + " / load " + distinct(org.overengineer.fastcraftbook.index.BuildProgress.Kind.LOAD) + " / check "
                    + distinct(org.overengineer.fastcraftbook.index.BuildProgress.Kind.VERIFY) + " distinct values";
        }
    }

    /** "input items > result item x count" of the opaque recipe, as the index has it now, or "-". */
    private static String opaqueState(RecipeIndex idx) {
        for (int r = 0; r < idx.recipeCount; r++) {
            String k = idx.recipeKey[r];
            if (k != null && k.equals(OPAQUE_UID + "|fcbtest:opaque_1")) {
                StringBuilder in = new StringBuilder();
                for (int sl = idx.recipeSlotOffsets[r]; sl < idx.recipeSlotOffsets[r + 1]; sl++) {
                    int ing = idx.recipeSlotIng[sl];
                    for (int j = idx.ingItemOffsets[ing]; j < idx.ingItemOffsets[ing + 1]; j++) {
                        in.append(in.length() > 0 ? "," : "").append(name(idx.ingItemValues[j]));
                    }
                }
                return in + ">" + name(idx.recipeResultItem[r]) + " x" + idx.recipeResultCount[r];
            }
        }
        return "-";
    }

    private static String name(int id) {
        return id >= 0 && id < net.minecraft.core.registries.BuiltInRegistries.ITEM.size()
                ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(id)).toString()
                : "#" + id;
    }

    /** A hash of the newest cache file's bytes (0 if there is none): changes when the file is written again. */
    private static long cacheFileHash() {
        java.nio.file.Path dir = org.overengineer.fastcraftbook.platform.Platform.get().gameDir().resolve("fastcraftbook").resolve("cache");
        try (var files = java.nio.file.Files.list(dir)) {
            java.nio.file.Path newest = files.filter(p -> p.toString().endsWith(".bin"))
                    .max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified())).orElse(null);
            return newest == null ? 0 : java.util.Arrays.hashCode(java.nio.file.Files.readAllBytes(newest));
        } catch (java.io.IOException e) {
            return -1;
        }
    }

    private static void verifyCheck(Scenario s) {

        Sampler[] sampler = {null};
        RecipeIndex[] old = {null};
        int[] gen = {0};
        long[] file = {0};
        s.run("check: a fresh build that carries the output hashes", mc -> {

            opaqueInput = net.minecraft.world.item.Items.DIAMOND;
            opaqueOutput = net.minecraft.world.item.Items.EMERALD;
            opaqueCount = 1;
            BookRuntime.debugNoVerify = false;
            BookRuntime.debugVerifyHoldMillis = 0;
            sampler[0] = new Sampler();
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild == null ? 0 : BookRuntime.lastBuild.generation();
            BookRuntime.regenerate();
        });
        s.step("check: fresh build done", 20 * 60, mc -> BookRuntime.index() != null && BookRuntime.index() != old[0]
                && BookRuntime.lastBuild != null && BookRuntime.lastBuild.generation() > gen[0]);
        s.run("check: progress of the build", mc -> {
            sampler[0].stop = true;
            s.log("check: build " + sampler[0].summary());
            s.check(sampler[0].monotone(), "the build's percentage never goes back");
            s.check(sampler[0].saw(org.overengineer.fastcraftbook.index.BuildProgress.Kind.BUILD),
                    "a build without a cache file shows its percentage (" + sampler[0].summary() + ")");
            s.check(BookRuntime.progress() == null, "and nothing is shown once the index is published");
        });
        s.run("check: the opaque recipes are there", mc -> s.check(opaqueState(BookRuntime.index()).equals(OPAQUE_ORIGINAL),
                "the test recipe of the opaque category is in the index (" + opaqueState(BookRuntime.index()) + ")"));

        // unchanged content: the check finds nothing, no new index, the file stays as it is
        RecipeIndex[] loaded = {null};
        s.run("check: load unchanged", mc -> {
            sampler[0] = new Sampler();
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild.generation();
            file[0] = cacheFileHash();
            BookRuntime.scheduleRebuild();
        });
        s.step("check: loaded and checked", 20 * 60, mc -> checked(gen[0]));
        s.run("check: nothing found", mc -> {
            sampler[0].stop = true;
            var r = BookRuntime.lastBuild;
            var v = BookRuntime.lastVerify;
            RecipeIndex idx = BookRuntime.index();
            loaded[0] = idx;
            s.log("check: unchanged " + r + " " + v + " " + sampler[0].summary());
            s.check(r.reused() == idx.categoryCount() && r.read().isEmpty() && !r.saved(),
                    "the unchanged load comes from the cache (" + r.reused() + "/" + idx.categoryCount() + ")");
            s.check(v.checked() == r.reused() && v.deviating().isEmpty() && v.failed() == 0,
                    "the check reads every cached category again and finds nothing different (checked " + v.checked() + ", "
                            + v.deviating() + ", " + v.failed() + " failed)");
            s.check(sampler[0].saw(org.overengineer.fastcraftbook.index.BuildProgress.Kind.LOAD),
                    "the load shows its percentage (" + sampler[0].summary() + ")");
            s.check(sampler[0].saw(org.overengineer.fastcraftbook.index.BuildProgress.Kind.VERIFY),
                    "and so does the check (" + sampler[0].summary() + ")");
            s.check(sampler[0].monotone(), "and neither goes back");
            s.check(BookRuntime.progress() == null, "nothing is shown after the check");
        });
        s.sleep(40);
        s.run("check: no new index and the file is not written again", mc -> {
            s.check(BookRuntime.index() == loaded[0] && BookRuntime.lastBuild.generation() == BookRuntime.lastVerify.generation(),
                    "an unchanged pack gets no second index after the check");
            s.check(cacheFileHash() == file[0], "and the cache file is not written again");
        });

        // changed content without the check: the cache keeps showing the old recipe (the gap the check closes)
        s.run("check: change the recipes, load without the check", mc -> {
            opaqueInput = net.minecraft.world.item.Items.GOLD_INGOT;
            opaqueOutput = net.minecraft.world.item.Items.EMERALD_BLOCK;
            opaqueCount = 3;
            BookRuntime.debugNoVerify = true;
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild.generation();
            BookRuntime.scheduleRebuild();
        });
        s.step("check: loaded without the check", 20 * 60, mc -> BookRuntime.index() != null && BookRuntime.index() != old[0]
                && BookRuntime.lastBuild.generation() > gen[0]);
        s.sleep(40);
        s.run("check: without the check the old content stays", mc -> {
            BookRuntime.debugNoVerify = false;
            var r = BookRuntime.lastBuild;
            s.check(r.read().isEmpty() && r.reused() == BookRuntime.index().categoryCount(),
                    "the cache accepts the changed recipes: no hash over the recipe objects sees them (read " + r.read() + ")");
            s.check(opaqueState(BookRuntime.index()).equals(OPAQUE_ORIGINAL),
                    "so without the check the book keeps the old content (" + opaqueState(BookRuntime.index()) + ")");
        });

        // with the check: the old content shows for a moment (with the hint in the footer), then the category is read again
        s.run("check: open the crafting table", mc -> DevTest.openBlock(mc, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE, 2));
        s.step("check: crafting screen", 100, mc -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen
                && Scenarios.panel() != null && Scenarios.panel().debugListSize() >= 0);
        s.sleep(5);
        s.run("check: load again with the check", mc -> {
            BookRuntime.debugVerifyHoldMillis = 2500;
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild.generation();
            file[0] = cacheFileHash();
            BookRuntime.scheduleRebuild();
        });
        s.step("check: the check runs", 20 * 60, mc -> BookRuntime.progress() != null
                && BookRuntime.progress().kind() == org.overengineer.fastcraftbook.index.BuildProgress.Kind.VERIFY);
        s.waitFrames(3);
        s.run("check: hint in the footer", mc -> {
            var p = Scenarios.panel();
            String hint = p.debugVerifyHint();
            s.log("check: footer hint " + hint + " info " + p.debugVerifyInfo());
            s.check(hint.contains("%") && hint.toLowerCase(java.util.Locale.ROOT).contains("check"),
                    "while the check runs the footer says so with a percentage (" + hint + ")");
            s.check(opaqueState(BookRuntime.index()).equals(OPAQUE_ORIGINAL), "the book works meanwhile, still with the old content");
            s.check(p.debugListSize() > 0, "the list is there and usable (" + p.debugListSize() + " entries)");
            s.screenshot(mc, "verify-hint");
        });
        s.step("check: the changed category is read again", 20 * 60, mc -> BookRuntime.index() != null
                && opaqueState(BookRuntime.index()).equals(OPAQUE_CHANGED));
        s.sleep(20);
        s.run("check: the book has the new content", mc -> {
            BookRuntime.debugVerifyHoldMillis = 0;
            var r = BookRuntime.lastBuild;
            var v = BookRuntime.lastVerify;
            s.log("check: after the change " + r + " " + v);
            s.check(v.deviating().equals(List.of(OPAQUE_UID)),
                    "the check names exactly the category whose content changed (" + v.deviating() + ")");
            s.check(r.read().equals(List.of(OPAQUE_UID)) && r.reused() == BookRuntime.index().categoryCount() - 1 && r.saved(),
                    "the rebuild after it reads only that category and writes the file again (read " + r.read() + ", "
                            + r.reused() + "/" + BookRuntime.index().categoryCount() + " cached)");
            s.check(cacheFileHash() != file[0], "the file has the new content");
            s.check(BookRuntime.progress() == null && Scenarios.panel().debugVerifyHint().isEmpty(),
                    "and the hint is gone");
        });
        s.sleep(40);
        s.run("check: that rebuild does not check again", mc -> s.check(BookRuntime.lastVerify.generation() < BookRuntime.lastBuild.generation(),
                "the rebuild that follows a check does not start another one"));
        s.run("check: close", mc -> DevTest.closeContainer(mc));

        // the file now holds the new content: a load is accepted
        s.run("check: load once more", mc -> {
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild.generation();
            BookRuntime.scheduleRebuild();
        });
        s.step("check: loaded and checked again", 20 * 60, mc -> checked(gen[0]));
        s.run("check: the file is right now", mc -> {
            var v = BookRuntime.lastVerify;
            s.check(v.deviating().isEmpty() && BookRuntime.lastBuild.read().isEmpty(),
                    "the file written after the change is accepted by the next load (deviating " + v.deviating() + ")");
            opaqueInput = net.minecraft.world.item.Items.DIAMOND;
            opaqueOutput = net.minecraft.world.item.Items.EMERALD;
            opaqueCount = 1;
        });
        rebuild(s, "check: a fresh build", true);

        // recipes that change on every read (random examples): every check finds the category different and the next
        // build reads it again, at every load, also the fifth (there is no lock after two checks). A real change in the
        // same category (the result count 3) is in the index each time: the check does not skip a category for flickering.
        s.run("check: recipes that change on every read", mc -> {
            opaqueFlip = true;
            opaqueCount = 3;
        });
        for (int round = 1; round <= 5; round++) {
            int r = round;
            long[] fileBefore = {0};
            s.run("check: load " + r + " with changing recipes", mc -> {
                old[0] = BookRuntime.index();
                gen[0] = BookRuntime.lastBuild.generation();
                fileBefore[0] = cacheFileHash();
                BookRuntime.scheduleRebuild();
            });
            s.step("check: loaded and checked (changing, " + r + ")", 20 * 60, mc -> BookRuntime.lastVerify != null
                    && BookRuntime.lastVerify.generation() > gen[0] && BookRuntime.progress() == null);
            s.step("check: replaced (changing, " + r + ")", 20 * 60, mc -> BookRuntime.lastBuild.generation() > BookRuntime.lastVerify.generation()
                    && BookRuntime.index() != null && BookRuntime.index() != old[0]);
            s.sleep(60);
            s.run("check: result of check " + r, mc -> {
                var v = BookRuntime.lastVerify;
                var b = BookRuntime.lastBuild;
                s.log("check: changing recipes, check " + r + ": " + v + " " + b);
                s.check(v.deviating().equals(List.of(OPAQUE_UID)),
                        "check " + r + " finds the category that changes at every read (" + v.deviating() + ")");
                s.check(b.generation() > v.generation() && b.read().equals(List.of(OPAQUE_UID)) && b.saved(),
                        "and the rebuild reads exactly it again and writes the file (read " + b.read() + ")");
                s.check(cacheFileHash() != fileBefore[0], "the file has the new read");
                s.check(opaqueState(BookRuntime.index()).endsWith(">minecraft:emerald x3"),
                        "the index has the real change of the same category (" + opaqueState(BookRuntime.index()) + ")");
                s.check(BookRuntime.lastVerify.generation() < b.generation(), "the rebuild does not start another check");
            });
        }
        s.run("check: stop the changing recipes", mc -> {
            opaqueFlip = false;
            opaqueCount = 1;
        });
        rebuild(s, "check: back to the original recipes", true);
    }

    /**
     * The check replaces the index while the book is open (M33.5): what the screen shows stays: the entries and their
     * order, the page, the search text and the selected category. Logs the longest gap between two frames on the way
     * (the swap and the rebuild of the list happen on the render thread).
     */
    private static void swapWithOpenBook(Scenario s) {
        RecipeIndex[] old = {null};
        int[] gen = {0};
        List<String>[] shown = new List[1];
        int[] page = {0};
        long[] gaps = new long[2]; // longest gap in ns, frames counted
        boolean[] stop = {false};
        s.run("swap: open the crafting table", mc -> DevTest.openBlock(mc, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE, 2));
        s.step("swap: crafting screen", 100, mc -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen
                && Scenarios.panel() != null && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
        s.run("swap: search and page", mc -> {
            var p = Scenarios.panel();
            p.debugSearch("o");
            p.debugRefresh();
            p.debugSetPage(1);
        });
        s.sleep(10);
        s.run("swap: note what is shown, then change the recipes that flicker and load again", mc -> {
            var p = Scenarios.panel();
            shown[0] = shownKeys(p);
            page[0] = p.debugPage();
            s.log("swap: before: page " + page[0] + " search '" + p.debugSearchText() + "' entries " + shown[0].size() + " " + shown[0]);
            s.check(!shown[0].isEmpty(), "there is something on the page to compare");
            s.screenshot(mc, "swap-before");
            opaqueFlip = true;
            opaqueCount = 3;
            old[0] = BookRuntime.index();
            gen[0] = BookRuntime.lastBuild.generation();
            gaps[0] = 0;
            gaps[1] = DevTest.frames;
            Thread t = new Thread(() -> {
                long lastFrames = DevTest.frames;
                long last = System.nanoTime();
                while (!stop[0]) {
                    long f = DevTest.frames;
                    long now = System.nanoTime();
                    if (f != lastFrames) {
                        gaps[0] = Math.max(gaps[0], now - last);
                        lastFrames = f;
                        last = now;
                    }
                    try {
                        Thread.sleep(0, 200_000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }, "fcb-devtest-frames");
            t.setDaemon(true);
            t.start();
            BookRuntime.scheduleRebuild();
        });
        s.step("swap: the index is replaced", 20 * 60, mc -> BookRuntime.lastVerify != null && BookRuntime.lastVerify.generation() > gen[0]
                && BookRuntime.lastBuild.generation() > BookRuntime.lastVerify.generation() && BookRuntime.index() != old[0]
                && BookRuntime.progress() == null);
        s.waitFrames(5);
        s.run("swap: the book shows the same", mc -> {
            stop[0] = true;
            var p = Scenarios.panel();
            List<String> now = shownKeys(p);
            s.log(String.format(java.util.Locale.ROOT, "swap: longest gap between frames %.1f ms over %d frames; after: page %d entries %s",
                    gaps[0] / 1e6, DevTest.frames - gaps[1], p.debugPage(), now));
            s.check(BookRuntime.lastVerify.deviating().equals(List.of(OPAQUE_UID)), "the index was replaced by the check (" + BookRuntime.lastVerify.deviating() + ")");
            s.check(now.equals(shown[0]), "the entries on the page are the same, in the same order");
            s.check(p.debugPage() == page[0], "and the page stays (" + p.debugPage() + ")");
            s.check(p.debugSearchText().equals("o"), "and the search text");
            s.screenshot(mc, "swap-after");
        });
        s.run("swap: back", mc -> {
            opaqueFlip = false;
            opaqueCount = 1;
            Scenarios.panel().debugSearch("");
            DevTest.closeContainer(mc);
        });
        rebuild(s, "swap: back to the original recipes", true);
    }

    /** Recipe keys of the entries on the page, in order. */
    private static List<String> shownKeys(org.overengineer.fastcraftbook.ui.BookPanel p) {
        RecipeIndex idx = BookRuntime.index();
        List<String> out = new java.util.ArrayList<>();
        for (int i = p.debugPage() * p.debugPageSize(); i < (p.debugPage() + 1) * p.debugPageSize(); i++) {
            int r = p.debugEntryRecipe(i); // the first member: the shown alternative of a group may rotate
            if (r >= 0) {
                out.add(String.valueOf(idx.recipeKey[r]));
            }
        }
        return out;
    }

    /** The build after {@code gen} was loaded from the cache and its check is done. */
    private static boolean checked(int gen) {
        var r = BookRuntime.lastBuild;
        var v = BookRuntime.lastVerify;
        return r != null && v != null && r.generation() > gen && v.generation() == r.generation() && BookRuntime.index() != null
                && BookRuntime.progress() == null;
    }

    /** The texts of the progress in the book, with made-up numbers (the real ones are over too soon to look at). */
    private static void progressTexts(Scenario s) {
        s.run("progress text: open the crafting table", mc -> DevTest.openBlock(mc, net.minecraft.world.level.block.Blocks.CRAFTING_TABLE, 2));
        s.step("progress text: crafting screen", 100, mc -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.CraftingScreen
                && Scenarios.panel() != null && Scenarios.panel().debugListSize() >= 0);
        s.sleep(5);
        s.run("progress text: building", mc -> {
            BookRuntime.reset();
            var p = new org.overengineer.fastcraftbook.index.BuildProgress(org.overengineer.fastcraftbook.index.BuildProgress.Kind.BUILD);
            p.advance(0.42);
            BookRuntime.debugSetProgress(p);
        });
        s.waitFrames(3);
        s.run("progress text: building shows 42 %", mc -> {
            String text = Scenarios.panel().debugIndexingText();
            String expected = net.minecraft.network.chat.Component.translatable("fastcraftbook.indexing.percent", 42).getString();
            s.check(text.equals(expected) && text.contains("42"), "building the index shows its percentage (" + text + ")");
            s.screenshot(mc, "indexing-percent");
            var p = new org.overengineer.fastcraftbook.index.BuildProgress(org.overengineer.fastcraftbook.index.BuildProgress.Kind.LOAD);
            p.advance(0.8);
            BookRuntime.debugSetProgress(p);
        });
        s.waitFrames(3);
        s.run("progress text: loading shows 80 %", mc -> {
            String text = Scenarios.panel().debugIndexingText();
            String expected = net.minecraft.network.chat.Component.translatable("fastcraftbook.loading.percent", 80).getString();
            s.check(text.equals(expected) && text.contains("80") && !text.equals(net.minecraft.network.chat.Component
                            .translatable("fastcraftbook.indexing.percent", 80).getString()),
                    "loading from the cache has a text of its own (" + text + ")");
            s.screenshot(mc, "loading-percent");
            BookRuntime.debugSetProgress(null);
            BookRuntime.scheduleRebuild();
        });
        s.step("progress text: index again", 20 * 60, mc -> BookRuntime.index() != null && BookRuntime.state() != null
                && BookRuntime.progress() == null);
        s.sleep(10);
        s.run("progress text: close", mc -> DevTest.closeContainer(mc));
    }

    /** Flips a byte in the middle of the newest cache file; false if there is none. */
    private static boolean damageCacheFile() {
        java.nio.file.Path dir = org.overengineer.fastcraftbook.platform.Platform.get().gameDir().resolve("fastcraftbook").resolve("cache");
        try (var files = java.nio.file.Files.list(dir)) {
            java.nio.file.Path newest = files.filter(p -> p.toString().endsWith(".bin"))
                    .max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified())).orElse(null);
            if (newest == null) {
                return false;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(newest);
            bytes[bytes.length / 2] ^= 0x55;
            java.nio.file.Files.write(newest, bytes);
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /**
     * What the book shows of an index: per category its recipes in base order with key, result,
     * flags and slots (items order-independent, variants by their stack).
     */
    static long fingerprint(RecipeIndex idx, ItemVariants variants) {
        long h = 17;
        for (int c = 0; c < idx.categoryCount(); c++) {
            h = h * 31 + idx.categoryUid[c].hashCode();
            for (int r : idx.categoryOrder[c]) {
                h = h * 31 + (idx.recipeKey[r] == null ? 0 : idx.recipeKey[r].hashCode());
                h = h * 31 + item(idx.recipeResultItem[r], variants);
                h = h * 31 + idx.recipeResultCount[r] * 7 + idx.recipeSearchName[r].hashCode();
                h = h * 31 + (RecipeIndex.bit(idx.fits2x2, r) ? 1 : 0) + (RecipeIndex.bit(idx.fits3x3, r) ? 2 : 0)
                        + (RecipeIndex.bit(idx.approximated, r) ? 4 : 0);
                for (int sl = idx.recipeSlotOffsets[r]; sl < idx.recipeSlotOffsets[r + 1]; sl++) {
                    int ing = idx.recipeSlotIng[sl];
                    long items = 0;
                    for (int k = idx.ingItemOffsets[ing]; k < idx.ingItemOffsets[ing + 1]; k++) {
                        items += org.overengineer.fastcraftbook.index.CategoryHashes.mix(item(idx.ingItemValues[k], variants));
                    }
                    h = h * 31 + items + idx.recipeSlotAmount[sl] * 3L + (idx.ingAlwaysSat[ing] ? 1 : 0);
                }
            }
        }
        return h;
    }

    private static long item(int id, ItemVariants variants) {
        // variant ids are numbered in the order they are met: compare only that it is one (a
        // variant that cannot be saved has no stack after a cache load)
        return id < variants.firstId() ? id : -2;
    }

    static ItemStack waterBottle() {
        return net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,
                net.minecraft.world.item.alchemy.Potions.WATER);
    }

    /** Recipes in the index whose key ends with the given recipe id. */
    static int count(RecipeIndex idx, String id) {
        int n = 0;
        for (int r = 0; r < idx.recipeCount; r++) {
            String k = idx.recipeKey[r];
            if (k != null && k.endsWith("|" + id)) {
                n++;
            }
        }
        return n;
    }
}
