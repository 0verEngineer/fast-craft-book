package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BookListTest {
    static final int IRON = 1, GOLD = 2, STICK = 3, COAL = 4;
    RecipeIndex idx;
    CraftabilityState st;
    ExactMatcher m;
    int crafting;
    int smelting;

    static RecipeInput r(int cat, int result, String name, String mod, int[][] slots, int[] amounts) {
        return new RecipeInput(cat, slots, null, amounts, result, 1, result, name, mod, null, null, result != 12, true, false);
    }

    @BeforeEach
    void setUp() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        crafting = b.category("crafting");
        smelting = b.category("smelting");
        b.add(r(crafting, 10, "iron sword", "minecraft", new int[][]{{IRON}, {IRON}, {STICK}}, null)); // 0
        b.add(r(crafting, 11, "gold sword", "minecraft", new int[][]{{GOLD}, {GOLD}, {STICK}}, null)); // 1
        b.add(r(crafting, 12, "torch", "minecraft", new int[][]{{COAL}, {STICK}}, null));             // 2 (not 2x2)
        b.add(r(crafting, 10, "iron sword", "minecraft", new int[][]{{IRON}, {STICK}}, new int[]{3, 1})); // 3 alt of 0
        b.add(r(crafting, 13, "machine", "othermod", new int[][]{{GOLD}}, null));                       // 4
        b.add(r(smelting, 14, "iron nugget", "minecraft", new int[][]{{IRON}}, null));                  // 5
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
    }

    void inv(int... pairs) {
        int n = pairs.length / 2;
        int[] ids = new int[n];
        int[] am = new int[n];
        for (int i = 0; i < n; i++) {
            ids[i] = pairs[2 * i];
            am[i] = pairs[2 * i + 1];
        }
        st.update(ids, am, n);
    }

    List<List<Integer>> entries(BookList list) {
        List<List<Integer>> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            int e = list.entryAt(i);
            List<Integer> mem = new ArrayList<>();
            for (int k = 0; k < list.entryLength(e); k++) mem.add(list.member(e, k));
            out.add(mem);
        }
        return out;
    }

    BookList build(BookList.Split split, boolean merge, long[] search) {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = split;
        req.merge = merge;
        req.search = search;
        BookList list = new BookList(idx, st, m);
        list.build(req, BookList.universe(idx, req.categories));
        return list;
    }

    @Test
    void craftableFirstAsPartitionKeepingBaseOrder() {
        inv(GOLD, 2, STICK, 1, COAL, 1);
        BookList list = build(BookList.Split.FULL, false, null);
        // craftable: 1 (gold sword), 2 (torch), 4 (machine); rest in base order
        assertEquals(List.of(List.of(1), List.of(2), List.of(4), List.of(0), List.of(3)), entries(list));
    }

    @Test
    void falseCandidatesAreDemotedBeforeTheyAreShown() {
        inv(IRON, 1, STICK, 1); // candidates 0 and 3 by type, but 0 needs 2 iron, 3 needs 3 iron
        BookList list = build(BookList.Split.FULL, false, null);
        List<List<Integer>> e = entries(list);
        // nothing is exactly craftable: demoted candidates first (base order), then the rest
        assertEquals(List.of(List.of(0), List.of(3), List.of(1), List.of(2), List.of(4)), e);
        inv(IRON, 2, STICK, 1); // count change only: recipe 0 becomes craftable without rebuild
        assertFalse(list.isStale());
        assertEquals(List.of(0), entries(list).get(0));
        assertTrue(list.isEntryCraftable(list.entryAt(0)));
    }

    @Test
    void groupsAlternativesAndSelectiveCopiesCraftableMembers() {
        inv(IRON, 3, STICK, 1);
        // both iron sword recipes craftable -> one group in front
        assertEquals(List.of(0, 3), entries(build(BookList.Split.OFF, false, null)).get(0));

        inv(IRON, 2, STICK, 1);
        // recipe 3 needs 3 iron but is still a type-candidate -> group stays together in OFF
        BookList off = build(BookList.Split.OFF, false, null);
        assertEquals(List.of(0, 3), entries(off).get(0));

        inv(GOLD, 1, IRON, 1, STICK, 1);
        // only "machine" is craftable; iron sword group: both candidates by type but not exactly
        BookList sel = build(BookList.Split.SELECTIVE, false, null);
        assertEquals(List.of(4), entries(sel).get(0));
    }

    @Test
    void selectiveSplitsMixedGroups() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(r(c, 10, "a", "m", new int[][]{{IRON}}, null));
        b.add(r(c, 10, "a", "m", new int[][]{{GOLD}}, null));
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
        crafting = c;
        inv(IRON, 1);
        BookList list = build(BookList.Split.SELECTIVE, false, null);
        assertEquals(List.of(List.of(0), List.of(0, 1)), entries(list), "craftable member copied, full group kept");
    }

    @Test
    void mergeSameResultAcrossCategories() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c1 = b.category("c1");
        int c2 = b.category("c2");
        b.add(r(c1, 10, "a", "m", new int[][]{{IRON}}, null));
        b.add(r(c2, 10, "a", "m", new int[][]{{GOLD}}, null));
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{c1, c2};
        req.split = BookList.Split.OFF;
        BookList list = new BookList(idx, st, m);
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(2, list.size());
        req.merge = true;
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(1, list.size());
    }

    BookList.Request favorites(int... items) {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.favoriteItems = items;
        return req;
    }

    BookList build(BookList.Request req) {
        BookList list = new BookList(idx, st, m);
        list.build(req, BookList.universe(idx, req.categories));
        return list;
    }

    @Test
    void favoritesComeFirstPerItemWithoutDuplicates() {
        BookList.Request req = favorites(13, 14, 10); // 14 is smelting -> not at this station
        req.fits = idx.fits2x2;                        // excludes torch (recipe 2)
        BookList list = build(req);
        // all recipes of a favorite item form one entry (also in FULL split mode), in add order
        assertEquals(List.of(List.of(4), List.of(0, 3), List.of(1)), entries(list));
        assertEquals(BookList.FLAG_FAVORITE, list.flags(list.entryAt(0)) & BookList.FLAG_FAVORITE);
        assertEquals(BookList.FLAG_FAVORITE, list.flags(list.entryAt(1)) & BookList.FLAG_FAVORITE);
        assertEquals(0, list.flags(list.entryAt(2)) & BookList.FLAG_FAVORITE);
        assertEquals(2, list.favoriteCount());
    }

    @Test
    void craftableFavoritesFirstThenAddOrder() {
        inv(GOLD, 1); // machine (item 13) craftable
        assertEquals(List.of(List.of(4), List.of(0, 3), List.of(1), List.of(2)), entries(build(favorites(10, 13))));
        inv();
        assertEquals(List.of(List.of(0, 3), List.of(4), List.of(1), List.of(2)), entries(build(favorites(10, 13))));
    }

    @Test
    void favoritesFollowTabAndSearch() {
        BookList.Request req = favorites(10, 13);
        req.tabItems = RecipeIndex.newBitmap(20);
        RecipeIndex.setBit(req.tabItems, 13);
        RecipeIndex.setBit(req.tabItems, 11);
        assertEquals(List.of(List.of(4), List.of(1)), entries(build(req)), "iron sword is not in this tab");
        req = favorites(10, 13);
        req.search = RecipeIndex.newBitmap(idx.recipeCount);
        RecipeIndex.setBit(req.search, 0);
        RecipeIndex.setBit(req.search, 1);
        assertEquals(List.of(List.of(0), List.of(1)), entries(build(req)), "only the recipes matching the search");
    }

    @Test
    void favoritesTabListsOnlyFavoritesUsableHere() {
        BookList.Request req = favorites(12, 13, 14);
        req.favoritesOnly = true;
        assertEquals(List.of(List.of(2), List.of(4)), entries(build(req)), "no smelting favorite at the crafting table");
        req.craftableMask = idx.fits2x2; // inventory with showAllRecipesInSurvival: the torch needs 3x3
        assertEquals(List.of(List.of(4)), entries(build(req)));
        inv(COAL, 1, STICK, 1);
        req = favorites(12, 13);
        req.favoritesOnly = true;
        req.craftableOnly = true;
        assertEquals(List.of(List.of(2)), entries(build(req)), "craftable only applies to the favorites tab too");
    }

    private static RecipeInput keyed(int cat, int result, String key, int[][] slots) {
        return new RecipeInput(cat, slots, null, null, result, 1, result, key, "m", "crafting|" + key, null, true, true, false);
    }

    private static RecipeIndex keyedIndex(String... keysAndResults) {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int cat = b.category("crafting");
        for (int i = 0; i < keysAndResults.length; i += 2) {
            b.add(keyed(cat, Integer.parseInt(keysAndResults[i + 1]), keysAndResults[i], new int[][]{{GOLD}}));
        }
        return b.build(20);
    }

    private static List<String> keys(RecipeIndex index, CraftabilityState state, BookList.Request req) {
        BookList list = new BookList(index, state, new ExactMatcher(state));
        list.build(req, BookList.universe(index, req.categories));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(index.recipeKey[list.member(list.entryAt(i), 0)].substring("crafting|".length()));
        }
        return out;
    }

    @Test
    void stickyOrderCarriesOverToAReplacedIndexByRecipeKey() {
        // the background check replaced the index while the book was open: one recipe more in front, every id moved
        RecipeIndex before = keyedIndex("a", "11", "b", "13", "c", "12");
        CraftabilityState stBefore = new CraftabilityState(before);
        stBefore.update(new int[]{GOLD}, new int[]{1}, 1);
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{0};
        req.split = BookList.Split.FULL;
        req.sticky = new BookList.StickyOrder();
        // base order is by result item id: a(11) c(12) b(13); everything is craftable, so that is the shown order
        assertEquals(List.of("a", "c", "b"), keys(before, stBefore, req));
        RecipeIndex after = keyedIndex("z", "9", "a", "11", "b", "13", "c", "12");
        CraftabilityState stAfter = new CraftabilityState(after);
        stAfter.update(new int[]{GOLD}, new int[]{1}, 1);
        BookList.StickyOrder shown = req.sticky;
        req.sticky = BookList.StickyOrder.carryOver(shown, before, after, 100);
        assertEquals(List.of("a", "c", "b", "z"), keys(after, stAfter, req), "what was shown keeps its place, the new recipe comes last");
        req.sticky = new BookList.StickyOrder();
        assertEquals(List.of("z", "a", "c", "b"), keys(after, stAfter, req), "a fresh order would put it first");
        RecipeIndexBuilder ob = new RecipeIndexBuilder();
        int cat = ob.category("smelting");
        ob.add(keyed(cat, 11, "a", new int[][]{{GOLD}}));
        assertTrue(BookList.StickyOrder.carryOver(shown, before, ob.build(20), 100).isEmpty(),
                "other categories: nothing is carried over");
    }

    @Test
    void stickyOrderKeepsFavoritesInPlaceWhileOpen() {
        inv(GOLD, 1);
        BookList.Request req = favorites(10, 13);
        req.sticky = new BookList.StickyOrder();
        BookList list = build(req);
        assertEquals(List.of(List.of(4), List.of(0, 3)), entries(list).subList(0, 2), "craftable favorite first");
        inv(IRON, 2, STICK, 1); // machine no longer, iron sword now craftable
        assertTrue(list.isStale());
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(List.of(4), List.of(0, 3)), entries(list).subList(0, 2), "nothing moves while open");
        req.favoriteItems = new int[]{10, 13, 11}; // added while open: appended
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(List.of(4), List.of(0, 3), List.of(1)), entries(list).subList(0, 3));
        req.sticky = new BookList.StickyOrder(); // reopened: craftable first again
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(List.of(0, 3), List.of(4), List.of(1)), entries(list).subList(0, 3));
        req.sticky = null; // stableOrder off: sorted on every change
        inv(GOLD, 1);
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(List.of(4), List.of(0, 3), List.of(1)), entries(list).subList(0, 3));
    }

    @Test
    void craftableOnlyListsExactlyCraftableEntriesAndFollowsCounts() {
        inv(IRON, 1, STICK, 1, GOLD, 1); // candidates by type: 0, 3 (not exact), 4 (exact)
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.craftableOnly = true;
        req.favoriteItems = new int[]{11, 13}; // gold sword is not craftable, machine is
        BookList list = new BookList(idx, st, m);
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(List.of(4)), entries(list), "favorite machine, not listed again");

        inv(IRON, 2, STICK, 1, GOLD, 2); // counts only: iron and gold sword become craftable
        assertFalse(list.isStale());
        assertEquals(List.of(List.of(1), List.of(4), List.of(0)), entries(list));

        req.partition = false; // craftable only needs the partition; without it nothing is filtered
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(5, list.size());
    }

    @Test
    void baseOrderIsByResultItemNotByJeiOrder() {
        // added as 0 (item 10), 1 (11), 2 (12), 3 (10), 4 (13): same-result recipes keep their order
        assertArrayEquals(new int[]{0, 3, 1, 2, 4}, BookList.universe(idx, new int[]{crafting}));

        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(r(c, 15, "z", "m", new int[][]{{IRON}}, null));                  // 0
        b.add(r(c, RecipeIndex.NO_ITEM, "fluid", "m", new int[][]{{IRON}}, null)); // 1
        b.add(r(c, 11, "a", "m", new int[][]{{IRON}}, null));                  // 2
        assertArrayEquals(new int[]{2, 0, 1}, b.build(20).categoryOrder[c], "no item result last");
    }

    @Test
    void stickyOrderKeepsUsedUpEntriesInPlaceUntilReopened() {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.sticky = new BookList.StickyOrder();
        int[] universe = BookList.universe(idx, req.categories);
        BookList list = new BookList(idx, st, m);

        inv(IRON, 2, STICK, 1, GOLD, 2); // iron sword (0), gold sword (1), machine (4)
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), entries(list).subList(0, 3));

        inv(IRON, 2, STICK, 1); // gold used up: new types, rebuild
        assertTrue(list.isStale());
        list.build(req, universe);
        List<List<Integer>> e = entries(list);
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), e.subList(0, 3), "nothing moves");
        assertEquals(List.of(List.of(0), List.of(1), List.of(4), List.of(3), List.of(2)), e,
                "nothing moves, no entry twice");
        assertFalse(list.isEntryCraftable(list.entryAt(1)), "the gold sword stays, drawn as not craftable");

        req.craftableOnly = true;
        req.keepNotCraftable = true;
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), entries(list), "craftable only keeps them too");

        req.keepNotCraftable = false; // M32: without the option the filter follows the inventory, the order stays
        list.build(req, universe);
        assertEquals(List.of(List.of(0)), entries(list), "craftable only without the option drops them");
        req.keepNotCraftable = true;

        req.craftableOnly = false;
        req.sticky = new BookList.StickyOrder(); // reopened
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(3), List.of(1), List.of(2), List.of(4)), entries(list));
    }

    /**
     * M32.6: without craftable only, an entry that stops being craftable by a count change alone (the type stays)
     * keeps its place; it used to slide behind the craftable entries.
     */
    @Test
    void stickyOrderKeepsEntryInPlaceOnCountChangeOnly() {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.sticky = new BookList.StickyOrder();
        int[] universe = BookList.universe(idx, req.categories);
        BookList list = new BookList(idx, st, m);

        inv(IRON, 2, STICK, 1, GOLD, 2);
        list.build(req, universe);
        List<List<Integer>> before = entries(list);
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), before.subList(0, 3));

        inv(IRON, 2, STICK, 1, GOLD, 1); // counts only: the gold sword (2 gold) is out
        assertFalse(list.isStale());
        List<List<Integer>> after = entries(list);
        assertEquals(before, after, "nothing moves, no entry twice");
        assertEquals(before.size(), list.size());
        assertFalse(list.isEntryCraftable(list.entryAt(1)), "drawn as not craftable");

        inv(IRON, 2, STICK, 1, GOLD, 2); // and back
        assertEquals(before, entries(list));

        req.sticky = new BookList.StickyOrder(); // reopened
        inv(IRON, 2, STICK, 1, GOLD, 1);
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(4)), entries(list).subList(0, 2), "sorted again");
    }

    /**
     * M32: craftable only with keepNotCraftable. Entries shown as craftable stay where they are when a count
     * change (no rebuild) or a rebuild makes them not craftable; new craftable entries are appended; a new sticky
     * order (reopened, Sort) applies the filter fully again.
     */
    @Test
    void craftableOnlyKeepsUsedUpEntriesInPlaceUntilReopened() {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.craftableOnly = true;
        req.keepNotCraftable = true;
        req.sticky = new BookList.StickyOrder();
        int[] universe = BookList.universe(idx, req.categories);
        BookList list = new BookList(idx, st, m);

        inv(IRON, 2, STICK, 1, GOLD, 2); // iron sword (0), gold sword (1), machine (4)
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), entries(list));

        inv(IRON, 2, STICK, 1, GOLD, 1); // counts only: gold sword (2 gold) is out, the machine (1 gold) still in
        assertFalse(list.isStale());
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), entries(list), "count change: nothing drops out");
        assertFalse(list.isEntryCraftable(list.entryAt(1)), "the gold sword stays, as not craftable");
        assertEquals(3, list.size());

        inv(IRON, 2, STICK, 1, GOLD, 2); // and back: still the same place, no entry twice
        assertEquals(List.of(List.of(0), List.of(1), List.of(4)), entries(list));

        inv(IRON, 2, STICK, 1, GOLD, 1, COAL, 1); // counts and a new type (torch needs coal and a stick): appended
        assertTrue(list.isStale());
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(1), List.of(4), List.of(2)), entries(list), "new entry last");

        inv(IRON, 2, STICK, 1, GOLD, 1, COAL, 1); // nothing changes: same list
        assertEquals(List.of(List.of(0), List.of(1), List.of(4), List.of(2)), entries(list));

        inv(IRON, 1, STICK, 1, GOLD, 1, COAL, 1); // iron sword out by count only, the torch comes before nothing new
        assertEquals(List.of(List.of(0), List.of(1), List.of(4), List.of(2)), entries(list));
        assertFalse(list.isEntryCraftable(list.entryAt(0)));

        req.sticky = new BookList.StickyOrder(); // reopened or Sort: the filter applies fully again
        list.build(req, universe);
        assertEquals(List.of(List.of(2), List.of(4)), entries(list));

        req.keepNotCraftable = false; // option off: dropped on a count change
        req.sticky = new BookList.StickyOrder();
        inv(IRON, 2, STICK, 1, GOLD, 1, COAL, 1);
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(2), List.of(4)), entries(list));
        inv(IRON, 1, STICK, 1, GOLD, 1, COAL, 1);
        assertEquals(List.of(List.of(2), List.of(4)), entries(list), "without the option it follows the counts");
    }

    @Test
    void craftableOnlyKeepsFavoritesInPlace() {
        BookList.Request req = favorites(11, 13);
        req.craftableOnly = true;
        req.keepNotCraftable = true;
        req.sticky = new BookList.StickyOrder();
        inv(GOLD, 2, STICK, 1); // gold sword and machine, both craftable
        BookList list = build(req);
        assertEquals(List.of(List.of(1), List.of(4)), entries(list));
        inv(GOLD, 1, STICK, 1); // gold sword out, machine still in: both stay
        assertEquals(List.of(List.of(1), List.of(4)), entries(list));
        inv(STICK, 1); // nothing craftable any more: the favorites that were shown stay
        assertEquals(List.of(List.of(1), List.of(4)), entries(list));
        req.sticky = new BookList.StickyOrder();
        assertEquals(List.of(), entries(build(req)), "reopened");
    }

    @Test
    void stickyOrderKeepsCheckedNotCraftableEntriesInPlace() {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.sticky = new BookList.StickyOrder();
        int[] universe = BookList.universe(idx, req.categories);
        BookList list = new BookList(idx, st, m);

        inv(GOLD, 1, STICK, 1); // machine craftable; gold sword a candidate that fails (2 gold)
        list.build(req, universe);
        assertEquals(List.of(List.of(4), List.of(1), List.of(0), List.of(3), List.of(2)), entries(list));

        inv(GOLD, 1); // stick gone: the gold sword is no candidate any more, but stays where it was
        list.build(req, universe);
        assertEquals(List.of(List.of(4), List.of(1), List.of(0), List.of(3), List.of(2)), entries(list));

        req.craftableOnly = true; // not kept there
        list.build(req, universe);
        assertEquals(List.of(List.of(4)), entries(list));
        inv(GOLD, 2, STICK, 1); // and listed once it is craftable
        list.build(req, universe);
        assertEquals(List.of(List.of(4), List.of(1)), entries(list));

        req.sticky = new BookList.StickyOrder();
        req.craftableOnly = false;
        inv(GOLD, 1);
        list.build(req, universe);
        assertEquals(List.of(List.of(4), List.of(0), List.of(3), List.of(1), List.of(2)), entries(list), "reopened");
    }

    @Test
    void stickyOrderKeepsTheCraftableCopyOfASplitGroup() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(r(c, 10, "a", "m", new int[][]{{IRON}}, null)); // 0
        b.add(r(c, 10, "a", "m", new int[][]{{GOLD}}, null)); // 1, alternative of 0
        b.add(r(c, 11, "b", "m", new int[][]{{COAL}}, null)); // 2
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{c};
        req.split = BookList.Split.SELECTIVE;
        req.sticky = new BookList.StickyOrder();
        int[] universe = BookList.universe(idx, req.categories);
        BookList list = new BookList(idx, st, m);

        inv(IRON, 1);
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(0, 1), List.of(2)), entries(list));

        inv(IRON, 1, COAL, 1); // b becomes craftable: appended after the kept copy
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(2), List.of(0, 1)), entries(list),
                "the copy keeps its place, the full group stays in the back and is not pulled up as well");

        inv(COAL, 1); // iron used up: the copy is gone, the full group takes its place
        list.build(req, universe);
        assertEquals(List.of(List.of(0, 1), List.of(2)), entries(list));
    }

    @Test
    void stickyOrderAppendsNewlyCraftableInsteadOfInsertingInFront() {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.sticky = new BookList.StickyOrder();
        int[] universe = BookList.universe(idx, req.categories);
        BookList list = new BookList(idx, st, m);

        inv(GOLD, 1); // only the machine (recipe 4) is craftable
        list.build(req, universe);
        assertEquals(List.of(4), entries(list).get(0));

        inv(GOLD, 1, IRON, 2, STICK, 1); // new types: iron sword (0, earlier in base order) becomes craftable
        assertTrue(list.isStale());
        list.build(req, universe);
        List<List<Integer>> e = entries(list);
        assertEquals(List.of(List.of(4), List.of(0)), e.subList(0, 2), "machine stays first, iron sword appended");

        // a new screen (new sticky order) sorts by base order again
        req.sticky = new BookList.StickyOrder();
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(4)), entries(list).subList(0, 2));

        // without sticky order: plain base order
        req.sticky = null;
        list.build(req, universe);
        assertEquals(List.of(List.of(0), List.of(4)), entries(list).subList(0, 2));
    }

    @Test
    void emptyStateHelpersIgnoreCraftability() {
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.fits = RecipeIndex.newBitmap(idx.recipeCount); // nothing fits
        BookList list = new BookList(idx, st, m);
        int[] universe = BookList.universe(idx, req.categories);
        list.build(req, universe);
        assertEquals(0, list.size());
        assertFalse(list.anyAccepted(req, universe));
        BookList.Request wide = req.copy();
        wide.fits = null;
        assertTrue(list.anyAccepted(wide, universe), "something would be listed without the grid filter");

        long[] results = list.acceptedResults(wide, universe);
        assertTrue(RecipeIndex.bit(results, 10) && RecipeIndex.bit(results, 13));
        assertFalse(RecipeIndex.bit(results, 14), "smelting result is not at this station");
    }

    @Test
    void craftableMaskKeepsRecipesListedButNotCraftable() {
        inv(COAL, 1, STICK, 1); // torch (recipe 2) is craftable but does not fit 2x2
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{crafting};
        req.split = BookList.Split.FULL;
        req.craftableMask = idx.fits2x2;
        BookList list = new BookList(idx, st, m);
        list.build(req, BookList.universe(idx, req.categories));
        List<List<Integer>> e = entries(list);
        assertTrue(e.contains(List.of(2)), "still listed");
        assertFalse(list.isRecipeCraftable(2));
        assertNotEquals(List.of(2), e.get(0), "not sorted to the front");
    }

    @Test
    void searchByNameModAndTagWithPrefixReuse() {
        long[] ironTag = RecipeIndex.newBitmap(20);
        RecipeIndex.setBit(ironTag, 10);
        SearchEngine search = new SearchEngine(
                (field, tok) -> field == SearchQuery.Field.TAG && tok.equals("swords") ? ironTag : RecipeIndex.newBitmap(20),
                (mod, text) -> false);
        int[] universe = BookList.universe(idx, new int[]{crafting});

        assertNull(search.search(idx, universe, "  "));
        long[] sw = search.search(idx, universe, "sw");
        assertTrue(RecipeIndex.bit(sw, 0) && RecipeIndex.bit(sw, 1) && RecipeIndex.bit(sw, 3));
        long[] gold = search.search(idx, universe, "sw gold"); // reuses previous result
        assertTrue(RecipeIndex.bit(gold, 1));
        assertFalse(RecipeIndex.bit(gold, 0));
        long[] mod = search.search(idx, universe, "@other");
        assertTrue(RecipeIndex.bit(mod, 4));
        assertFalse(RecipeIndex.bit(mod, 1));
        long[] tag = search.search(idx, universe, "#swords");
        assertTrue(RecipeIndex.bit(tag, 0) && RecipeIndex.bit(tag, 3));
        assertFalse(RecipeIndex.bit(tag, 1));
        // shorter query after a longer one must not reuse the narrower result
        long[] back = search.search(idx, universe, "s");
        assertTrue(RecipeIndex.bit(back, 2) || RecipeIndex.bit(back, 1));
    }
}
