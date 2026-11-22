package org.overengineer.fastcraftbook.devtest;

import net.minecraft.resources.ResourceLocation;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Set;

/**
 * The index build itself: a recipe whose data throws must not cost the whole index (ATM11).
 */
final class IndexTests {
    /** Read by the synthetic JEI plugin's broken recipe: its ingredients throw while this is set. */
    static volatile boolean brokenVanilla;
    static final ResourceLocation BROKEN_ID = ResourceLocation.fromNamespaceAndPath("fcbtest", "broken_vanilla");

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
    }

    /**
     * ATM11: Aquaculture adds shapeless recipes whose ingredients throw when read. One of them
     * aborted the client-thread pass and the index was discarded. Now the recipe is skipped, on the
     * index thread as well as on the client thread.
     */
    private static void brokenRecipe(Scenario s, boolean clientThread) {
        String where = clientThread ? " (crafting read on the client thread)" : "";
        int[] before = {-1};
        RecipeIndex[] old = {null};
        s.run("broken recipe: rebuild with throwing ingredients" + where, mc -> {
            RecipeIndex idx = BookRuntime.index();
            int broken = count(idx, BROKEN_ID.toString());
            if (!DevTest.jeiSource() || broken == 0 && !brokenVanilla) {
                s.log("SKIP broken recipe" + where + " (" + BROKEN_ID + " comes from the JEI test plugin; the index comes from "
                        + BookRuntime.viewer().id() + ")");
                return;
            }
            old[0] = idx;
            before[0] = idx.recipeCount + (brokenVanilla ? 1 : 0); // the second run starts without it
            brokenVanilla = true;
            BookRuntime.debugClientThreadCategories = clientThread ? Set.of("minecraft:crafting") : Set.of();
            BookRuntime.regenerate(); // without a cache: every category is read
        });
        s.step("broken recipe: index built" + where, 20 * 60, mc -> before[0] < 0
                || BookRuntime.index() != null && BookRuntime.index() != old[0]);
        s.run("broken recipe: checks" + where, mc -> {
            if (before[0] < 0) {
                return;
            }
            RecipeIndex idx = BookRuntime.index();
            BookRuntime.BuildReport report = BookRuntime.lastBuild;
            s.check(idx != null && idx.recipeCount == before[0] - 1 && count(idx, BROKEN_ID.toString()) == 0,
                    "a recipe whose ingredients throw is skipped, the rest is indexed" + where + " ("
                            + (idx == null ? "no index" : idx.recipeCount + " of " + before[0]) + ")");
            s.check(report != null && report.failed() == 1, "and counted for the warning line ("
                    + (report == null ? "-" : report.failed()) + ")");
        });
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
