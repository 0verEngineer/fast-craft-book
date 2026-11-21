package org.overengineer.fastcraftbook.devtest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.SearchQuery;
import org.overengineer.fastcraftbook.search.ItemSearch;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.util.function.IntPredicate;

/** M15: the search syntax of the recipe viewers, at the crafting table. */
final class SearchTests {
    private SearchTests() {
    }

    private static boolean all(BookPanel p, IntPredicate recipe) {
        if (p.debugListSize() <= 0) {
            return false;
        }
        for (int i = 0; i < p.debugListSize(); i++) {
            if (!recipe.test(p.debugEntryRecipe(i))) {
                return false;
            }
        }
        return true;
    }

    /** The first few result names of the list, for failure messages. */
    private static String names(BookPanel p) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, p.debugListSize()); i++) {
            sb.append(i == 0 ? "" : ", ").append(name(p.debugEntryRecipe(i)));
        }
        return sb.toString();
    }

    private static String name(int r) {
        return BookRuntime.index().recipeSearchName[r];
    }

    static void add(Scenario s) {
        s.run("search: mods", mc -> {
            BookPanel p = Scenarios.panel();
            RecipeIndex idx = BookRuntime.index();
            p.debugSearch("@minecraft");
            int lower = p.debugListSize();
            p.debugSearch("@Minecraft");
            s.check(lower > 0 && p.debugListSize() == lower, "'@Minecraft' finds the same as '@minecraft' (" + lower + ")");
            // the dev resources call minecraft "Minecraft Vanilla" (jade.modName.minecraft): a name that is not the id
            p.debugSearch("@vanilla");
            s.check(p.debugListSize() == lower && all(p, r -> idx.recipeModId[r].equals("minecraft")),
                    "'@vanilla' finds minecraft's recipes by its mod name (" + p.debugListSize() + ")");
            p.debugSearch("@\"minecraft vanilla\" -@\"vanilla minecraft\"");
            s.check(p.debugListSize() == lower, "a quoted mod name is one term (" + p.debugListSize() + ")");
        });
        s.run("search: operators", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSearch("torch");
            int torch = p.debugListSize();
            p.debugSearch("torch -redstone");
            s.check(all(p, r -> name(r).contains("torch") && !name(r).contains("redstone")) && p.debugListSize() < torch,
                    "'torch -redstone' excludes the redstone torch (" + p.debugListSize() + " of " + torch + ")");
            p.debugSearch("torch|ladder");
            boolean torchSeen = false, ladderSeen = false;
            for (int i = 0; i < p.debugListSize(); i++) {
                torchSeen |= name(p.debugEntryRecipe(i)).contains("torch");
                ladderSeen |= name(p.debugEntryRecipe(i)).contains("ladder");
            }
            s.check(torchSeen && ladderSeen && all(p, r -> name(r).contains("torch") || name(r).contains("ladder")),
                    "'torch|ladder' finds both and nothing else (" + p.debugListSize() + ")");
            p.debugSearch("\"oak planks\"");
            s.check(all(p, r -> name(r).contains("oak planks")), "a quoted phrase is one term (" + p.debugListSize() + ")");
        });
        s.run("search: viewer prefix characters", mc -> {
            BookPanel p = Scenarios.panel();
            boolean rei = BookRuntime.viewer() != null && BookRuntime.viewer().id().equals("rei");
            SearchQuery.Syntax syntax = ItemSearch.syntax();
            s.check(syntax.equals(rei ? SearchQuery.Syntax.REI : SearchQuery.Syntax.JEI),
                    "the prefix characters follow the viewer (" + BookRuntime.viewer().id() + ": tag " + syntax.tag()
                            + ", tooltip " + syntax.tooltip() + ")");
            p.debugSearch(syntax.tag() + "planks");
            s.check(p.debugListSize() > 0, "'" + syntax.tag() + "planks' finds plank recipes (" + p.debugListSize() + ")");
            // tooltips: "attack speed" is only in the tooltip of weapons and tools (banner patterns and smithing
            // templates, used before, carry their pattern or upgrade in the item name since 1.21.5)
            p.debugSearch(syntax.tooltip() + "\"attack speed\"");
        });
        s.step("search: tooltips read", 20 * 60, mc -> !Scenarios.panel().debugSearchPending());
        s.run("search: tooltip", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh(); // the list is rebuilt on the next frame after the tooltips are read
            int sword = BuiltInRegistries.ITEM.getId(Items.GOLDEN_SWORD);
            boolean swordFound = false;
            for (int i = 0; i < p.debugListSize(); i++) {
                swordFound |= BookRuntime.index().recipeResultItem[p.debugEntryRecipe(i)] == sword;
            }
            s.checkReal(swordFound && all(p, r -> !(BuiltInRegistries.ITEM.byId(BookRuntime.index().recipeResultItem[r])
                            instanceof net.minecraft.world.item.BlockItem)),
                    "'" + ItemSearch.syntax().tooltip() + "\"attack speed\"' finds weapons and tools (the golden sword) by their tooltip ("
                            + p.debugListSize() + ": " + names(p) + ")");
            s.screenshot(mc, "search-tooltip");
            p.debugSearch("\"attack speed\"");
            s.check(p.debugListSize() == 0, "without the prefix the tooltip is not searched (" + p.debugListSize() + ": "
                    + names(p) + ")");
            p.debugSearch("");
            FastCraftBookConfig.setValue(FastCraftBookConfig.ID_SEARCH_MODE, SearchQuery.Mode.REQUIRE_PREFIX);
            FastCraftBookConfig.setValue(FastCraftBookConfig.TAB_SEARCH_MODE, SearchQuery.Mode.REQUIRE_PREFIX);
        });
        s.sleep(3);
        s.run("search: id and creative tab modes", mc -> {
            // Two saves back to back: the config file watcher sometimes reloads the file in between and
            // puts the first value back (seen on 26.2/26.3 with JEI, 1 of 4 runs). Set it again then.
            for (var v : java.util.List.of(FastCraftBookConfig.ID_SEARCH_MODE, FastCraftBookConfig.TAB_SEARCH_MODE)) {
                if (FastCraftBookConfig.enumValue(v) != SearchQuery.Mode.REQUIRE_PREFIX) {
                    s.log("config watcher reverted " + v.getPath() + ", set again");
                    FastCraftBookConfig.setValue(v, SearchQuery.Mode.REQUIRE_PREFIX);
                }
            }
        });
        s.sleep(3);
        s.run("search: id and creative tab", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugRefresh();
            int torch = BuiltInRegistries.ITEM.getId(Items.TORCH);
            p.debugSearch("&minecraft:torch");
            boolean idFound = all(p, r -> BookRuntime.index().recipeResultItem[r] == torch);
            String idDetail = "";
            if (!idFound) { // flaky on 26.2 (2 of 5 runs): say what the book saw
                int n = p.debugListSize();
                p.debugSearch("&torch");
                idDetail = ", mode " + FastCraftBookConfig.enumValue(FastCraftBookConfig.ID_SEARCH_MODE) + ", '&torch' "
                        + p.debugListSize() + ", again " + n;
                p.debugSearch("&minecraft:torch");
                idDetail += "/" + p.debugListSize();
            }
            s.check(idFound, "'&minecraft:torch' finds the torch by its id (" + p.debugListSize() + idDetail + ")");
            p.debugSearch("%combat sword");
            s.check(all(p, r -> name(r).contains("sword")), "'%combat sword' finds swords of the combat tab (" + p.debugListSize() + ")");
            p.debugSearch("");
            FastCraftBookConfig.setValue(FastCraftBookConfig.ID_SEARCH_MODE, SearchQuery.Mode.DISABLED);
            FastCraftBookConfig.setValue(FastCraftBookConfig.TAB_SEARCH_MODE, SearchQuery.Mode.DISABLED);
            FastCraftBookConfig.set(FastCraftBookConfig.SYNC_VIEWER_SEARCH, true);
        });
        s.sleep(3);
        s.run("search: sync to viewer", mc -> Scenarios.panel().debugSearch("ladder"));
        s.sleep(2);
        boolean[] syncable = new boolean[1];
        s.run("search: synced to viewer", mc -> {
            RecipeViewer v = Viewers.lookup();
            String text = v == null ? null : v.searchText();
            syncable[0] = text != null;
            if (text == null) {
                s.log("SKIP search sync (" + (v == null ? "no viewer" : v.id()) + " has no search field here)");
                return;
            }
            s.check("ladder".equals(text), "with syncViewerSearch the book's text reaches " + v.id() + "'s search field (" + text + ")");
            v.setSearchText("torch");
        });
        s.sleep(2);
        s.run("search: synced from viewer", mc -> {
            BookPanel p = Scenarios.panel();
            if (syncable[0]) {
                s.check(p.debugSearchText().equals("torch"), "and the viewer's text reaches the book (" + p.debugSearchText() + ")");
            }
            p.debugSearch("");
            FastCraftBookConfig.set(FastCraftBookConfig.SYNC_VIEWER_SEARCH, false);
        });
        s.sleep(3);
    }
}
