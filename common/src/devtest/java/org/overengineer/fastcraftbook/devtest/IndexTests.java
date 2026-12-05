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
