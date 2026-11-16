package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.FastCraftBookConfig.RecipeViewerChoice;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

/**
 * Which recipe viewer the index comes from (-Pviewer=jei, emi, rei, emi+jei, ...): the source and
 * lookup choice of AUTO, and with two viewers loaded a switch of the source by config.
 */
final class ViewerTests {
    private ViewerTests() {
    }

    /** Viewer mods in the runtime, in AUTO's source order. */
    static String loaded() {
        StringBuilder sb = new StringBuilder();
        for (String[] m : new String[][]{{"jei", "jei"}, {"emi", "emi"}, {"rei", "roughlyenoughitems"}}) {
            if (Platform.get().isModLoaded(m[1])) {
                sb.append(sb.isEmpty() ? "" : "+").append(m[0]);
            }
        }
        return sb.toString();
    }

    /** Right after the first index: AUTO picks JEI first for recipes and the visible viewer for lookups. */
    static void source(Scenario s) {
        s.run("viewer: source", mc -> {
            RecipeViewer src = BookRuntime.viewer();
            RecipeViewer lookup = Viewers.lookup();
            String l = loaded();
            // with EMI installed, JEI's runtime never reaches JEI plugins (EMI takes JEI's place and
            // loads its plugins itself), so EMI is the source then
            String expectSource = l.contains("emi") ? "emi" : l.split("\\+")[0];
            String expectLookup = l.contains("emi") ? "emi" : l.contains("rei") ? "rei" : "jei";
            s.log("viewers loaded=" + l + " source=" + (src == null ? "-" : src.id()) + " lookup="
                    + (lookup == null ? "-" : lookup.id()) + " " + counts());
            RecipeIndex idx = BookRuntime.index();
            StringBuilder cats = new StringBuilder();
            for (int c = 0; c < idx.categoryCount(); c++) {
                cats.append(' ').append(idx.categoryUid[c]).append('=').append(idx.categoryOrder[c].length);
            }
            s.log("categories:" + cats);
            s.check(src != null && src.id().equals(expectSource), "AUTO reads the recipes from " + expectSource);
            s.check(lookup != null && lookup.id().equals(expectLookup), "AUTO opens lookups in " + expectLookup);
        });
    }

    static String counts() {
        RecipeIndex idx = BookRuntime.index();
        return idx == null ? "no index" : "recipes=" + idx.recipeCount + " categories=" + idx.categoryCount()
                + " ingredients=" + idx.ingredientCount;
    }

    /**
     * With JEI and another viewer both running (not EMI, which replaces JEI's runtime): switch the
     * source to the other one by config, check the book at a crafting table with an index from it,
     * and switch back to AUTO.
     */
    static void switchSource(Scenario s) {
        String l = loaded();
        if (!l.startsWith("jei+") || l.contains("emi")) {
            return;
        }
        String other = l.split("\\+")[1];
        RecipeViewerChoice choice = RecipeViewerChoice.valueOf(other.toUpperCase(java.util.Locale.ROOT));
        int[] jeiCrafting = {-1};
        s.run("viewer switch: JEI crafting list", mc -> {
            DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2);
        });
        s.step("viewer switch: crafting screen", 100, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.run("viewer switch: to " + other, mc -> {
            jeiCrafting[0] = Scenarios.panel().debugListSize();
            mc.player.closeContainer();
            FastCraftBookConfig.setValue(FastCraftBookConfig.RECIPE_VIEWER, choice);
        });
        s.step("viewer switch: index from " + other, 20 * 120, mc -> BookRuntime.viewer() != null
                && BookRuntime.viewer().id().equals(other));
        s.run("viewer switch: open again", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("viewer switch: crafting screen again", 100, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.run("viewer switch: " + other + " crafting list", mc -> {
            int n = Scenarios.panel().debugListSize();
            s.log("viewer switch: crafting list jei=" + jeiCrafting[0] + " " + other + "=" + n + " " + counts());
            s.check(Scenarios.categories(Scenarios.panel()).contains("minecraft:crafting"),
                    other + ": crafting table shows the crafting category");
            s.check(n > 0, other + ": crafting table lists recipes (" + n + ")");
            s.screenshot(mc, "crafting-" + other);
            mc.player.closeContainer();
            FastCraftBookConfig.setValue(FastCraftBookConfig.RECIPE_VIEWER, RecipeViewerChoice.AUTO);
        });
        s.step("viewer switch: back to JEI", 20 * 120, mc -> DevTest.jeiSource() && BookRuntime.state() != null);
        s.sleep(5);
    }
}
