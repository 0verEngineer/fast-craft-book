package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IntermediatePlannerTest {
    static final int LOG = 1, PLANK = 2, STICK = 3, COAL = 4, TORCH = 5, IRON = 6, BLOCK = 7, LADDER = 8, CHEST = 9;
    static final int PLANKS = 0, STICKS = 1, TORCHES = 2, IRON_BLOCK = 3, INGOTS = 4, LADDERS = 5, CHESTS = 6;

    RecipeIndex idx;
    CraftabilityState st;
    ExactMatcher m;

    static RecipeInput r(int cat, int result, int count, String key, int[]... slots) {
        return new RecipeInput(cat, slots, null, null, result, count, result, "r" + result, "minecraft",
                "c|minecraft:" + key, null, true, true, false);
    }

    void setUp() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(r(c, PLANK, 4, "plank", new int[]{LOG}));                                   // 0
        b.add(r(c, STICK, 4, "stick", new int[]{PLANK}, new int[]{PLANK}));                // 1
        b.add(r(c, TORCH, 4, "torch", new int[]{COAL}, new int[]{STICK}));                 // 2
        int[] i = {IRON};
        b.add(r(c, BLOCK, 1, "block", i, i, i, i, i, i, i, i, i));                         // 3
        b.add(r(c, IRON, 9, "ingot", new int[]{BLOCK}));                                   // 4
        int[] s = {STICK};
        b.add(r(c, LADDER, 3, "ladder", s, s, s, s, s, s, s));                             // 5
        int[] p = {PLANK};
        b.add(r(c, CHEST, 1, "chest", p, p, p, p, p, p, p, p));                            // 6
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
    }

    IntermediatePlanner planner(int depth) {
        IntermediatePlanner pl = new IntermediatePlanner(idx, st, m, BookList.universe(idx, new int[]{0}), null, depth);
        pl.refresh();
        return pl;
    }

    void inv(int... pairs) {
        int n = pairs.length / 2;
        int[] ids = new int[n];
        int[] am = new int[n];
        for (int k = 0; k < n; k++) {
            ids[k] = pairs[2 * k];
            am[k] = pairs[2 * k + 1];
        }
        st.update(ids, am, n);
    }

    @Test
    void torchFromLogsIsTwoLevelsDeep() {
        setUp();
        inv(LOG, 1, COAL, 1);
        IntermediatePlanner two = planner(2);
        assertTrue(two.isCandidate(TORCHES));
        assertTrue(two.canCraft(TORCHES));
        List<IntermediatePlanner.Step> plan = two.plan(TORCHES, 1);
        assertEquals(List.of(new IntermediatePlanner.Step(PLANKS, 1), new IntermediatePlanner.Step(STICKS, 1),
                new IntermediatePlanner.Step(TORCHES, 1)), plan, "planks, then sticks, then the torch");

        IntermediatePlanner one = planner(1);
        assertFalse(one.isCandidate(TORCHES), "sticks are two levels away from logs");
        assertFalse(one.canCraft(TORCHES));
        assertTrue(one.canCraft(STICKS), "sticks are one level away");
        assertFalse(planner(0).canCraft(STICKS), "depth 0 switches it off");
    }

    @Test
    void directlyCraftableIsNotViaIntermediates() {
        setUp();
        inv(PLANK, 2);
        IntermediatePlanner pl = planner(2);
        assertTrue(m.canCraft(STICKS));
        assertFalse(pl.canCraft(STICKS), "craftable on its own, so not marked as via intermediates");
        assertFalse(pl.isCandidate(STICKS));
    }

    @Test
    void anIngredientIsNeverUsedTwice() {
        setUp();
        inv(LOG, 1); // 4 planks
        IntermediatePlanner pl = planner(2);
        assertFalse(pl.canCraft(CHESTS), "a chest needs 8 planks, one log gives 4");
        inv(LOG, 2);
        assertTrue(pl.canCraft(CHESTS));
        assertEquals(List.of(new IntermediatePlanner.Step(PLANKS, 2), new IntermediatePlanner.Step(CHESTS, 1)),
                pl.plan(CHESTS, 1));
        // 7 sticks for a ladder: 2 stick crafts (8 sticks) need 4 planks, i.e. one log
        inv(LOG, 1);
        assertTrue(pl.canCraft(LADDERS));
        assertEquals(List.of(new IntermediatePlanner.Step(PLANKS, 1), new IntermediatePlanner.Step(STICKS, 2),
                new IntermediatePlanner.Step(LADDERS, 1)), pl.plan(LADDERS, 1));
    }

    @Test
    void usesWhatIsThereBeforeCraftingMore() {
        setUp();
        inv(STICK, 5, PLANK, 2); // 2 more sticks needed for a ladder: one stick craft from the planks
        IntermediatePlanner pl = planner(2);
        assertEquals(List.of(new IntermediatePlanner.Step(STICKS, 1), new IntermediatePlanner.Step(LADDERS, 1)),
                pl.plan(LADDERS, 1));
    }

    List<Integer> order(BookList list) {
        List<Integer> out = new java.util.ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(list.member(list.entryAt(i), 0));
        }
        return out;
    }

    @Test
    void bookListPutsIntermediatesBetweenCraftableAndTheRest() {
        setUp();
        inv(LOG, 1, COAL, 1);
        BookList.Request req = new BookList.Request();
        req.categories = new int[]{0};
        req.split = BookList.Split.FULL;
        req.intermediates = planner(2);
        BookList list = new BookList(idx, st, m);
        list.build(req, BookList.universe(idx, req.categories));
        // planks directly; sticks, torch and ladder via intermediates; chest fails (needs 2 logs); the rest
        assertEquals(List.of(PLANKS, STICKS, TORCHES, LADDERS, CHESTS, INGOTS, IRON_BLOCK), order(list));
        assertTrue(list.isEntryCraftable(list.entryAt(0)));
        assertTrue(list.isEntryViaIntermediates(list.entryAt(2)), "the torch is marked");
        assertFalse(list.isEntryViaIntermediates(list.entryAt(4)), "the chest is not");

        req.craftableOnly = true;
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(PLANKS, STICKS, TORCHES, LADDERS), order(list), "craftable only includes intermediates");

        req.craftableOnly = false;
        req.intermediates = null;
        list.build(req, BookList.universe(idx, req.categories));
        assertEquals(List.of(PLANKS, STICKS, TORCHES, INGOTS, IRON_BLOCK, LADDERS, CHESTS), order(list),
                "without intermediates: craftable first, the rest in base order (by result item)");
    }

    @Test
    void cyclesEndAndMaxSetsCountsEverything() {
        setUp();
        inv(BLOCK, 1, IRON, 0);
        IntermediatePlanner pl = planner(4);
        assertNull(pl.plan(IRON_BLOCK, 2), "two blocks from one block cannot work (ingot <-> block cycle)");

        inv(LOG, 1, COAL, 3);
        // one log: 4 planks -> 2 stick crafts -> 8 sticks; coal limits the torches to 3 sets
        assertEquals(3, pl.maxSets(TORCHES, 64));
        inv(LOG, 1, COAL, 64);
        assertEquals(8, pl.maxSets(TORCHES, 64), "8 sticks from one log");
    }

    /**
     * A pack with many recipes for the same intermediate (string from wool, cobwebs, ...): the one
     * that works with the inventory (silk -> 2 string) comes after several that cannot work. The
     * planner used to try only the first three producers and gave up.
     */
    @Test
    void findsTheWorkingProducerBehindManyThatCannotWork() {
        int string = 1, leather = 2, chest = 3, silk = 4, backpack = 5, wool = 10;
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        for (int k = 0; k < 5; k++) {
            b.add(new RecipeInput(c, new int[][]{{wool + k}}, null, null, string, 4, string, "w" + k, "othermod",
                    "c|othermod:string_from_wool" + k, null, true, true, false));        // 0..4, none present
        }
        b.add(new RecipeInput(c, new int[][]{{silk}}, null, null, string, 2, string, "silk", "critters",
                "c|critters:string_from_silk", null, true, true, false));               // 5
        int[] s = {string};
        int[] l = {leather};
        b.add(new RecipeInput(c, new int[][]{s, l, s, s, new int[]{chest}, s, l, l, l}, null, null, backpack, 1, backpack,
                "bp", "backpacks", "c|backpacks:backpack", null, true, true, false));    // 6
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
        inv(leather, 4, chest, 1, silk, 2);
        IntermediatePlanner pl = planner(2);
        assertTrue(pl.isCandidate(6));
        assertTrue(pl.canCraft(6), "4 string from 2 silk, behind 5 string recipes that cannot work");
        assertEquals(List.of(new IntermediatePlanner.Step(5, 2), new IntermediatePlanner.Step(6, 1)), pl.plan(6, 1));
        inv(leather, 4, chest, 1, silk, 1);
        assertFalse(pl.canCraft(6), "one silk gives only 2 of the 4 string");
    }

    /**
     * N3: the inventory reports a water bottle under its variant id and under the plain item id. A recipe that wants
     * "any potion" and "a water bottle" must not be planned with one bottle serving both (the exact matcher already
     * knows this, the planner's simulated inventory must too).
     */
    @Test
    void aVariantStackIsNotUsedAsPlainItemAndAsVariantInOnePlan() {
        final int potion = 10, want = 11, water = 15;
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(r(c, PLANK, 4, "plank", new int[]{LOG}));                                       // 0
        b.add(r(c, STICK, 4, "stick", new int[]{PLANK}, new int[]{PLANK}));                    // 1
        b.add(r(c, want, 1, "want", new int[]{potion}, new int[]{water}, new int[]{STICK}));   // 2
        idx = b.build(20);
        st = new CraftabilityState(idx);
        int[] base = new int[20 - water];
        java.util.Arrays.fill(base, -1);
        base[0] = potion;
        m = new ExactMatcher(st, water, base);

        inv(potion, 1, water, 1, PLANK, 2); // one water bottle, and the sticks have to be crafted first
        IntermediatePlanner pl = planner(2);
        assertNull(pl.plan(2, 1), "one water bottle cannot be both 'any potion' and the water bottle");
        assertFalse(pl.canCraft(2));

        inv(potion, 2, water, 2, PLANK, 2); // two water bottles
        assertNotNull(pl.plan(2, 1), "with two bottles the plan works");
        assertTrue(pl.canCraft(2));

        inv(potion, 2, water, 1, PLANK, 2); // a water bottle and another potion
        assertNotNull(pl.plan(2, 1), "a water bottle and another potion work");
    }

    /** Vault -> silo -> vault makes no vault: an intermediate must not use up the item the plan is for. */
    @Test
    void anIntermediateIsNotMadeFromTheTarget() {
        final int plate = 1, barrel = 2, plank = 3, silo = 5, vault = 6;
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int c = b.category("c");
        b.add(r(c, vault, 1, "vault_from_silo", new int[]{silo}));                               // 0
        b.add(r(c, silo, 1, "silo_from_vault", new int[]{vault}));                               // 1
        b.add(r(c, vault, 1, "vault", new int[]{plate}, new int[]{barrel}, new int[]{plate}));   // 2
        b.add(r(c, silo, 1, "silo", new int[]{plate}, new int[]{barrel}, new int[]{plate}));     // 3
        b.add(r(c, barrel, 1, "barrel", new int[]{plank}, new int[]{plank}));                    // 4
        idx = b.build(20);
        st = new CraftabilityState(idx);
        m = new ExactMatcher(st);
        inv(vault, 1);
        IntermediatePlanner pl = planner(3);
        assertFalse(pl.canCraft(0), "only a vault at hand: no vault can be made");
        assertTrue(m.canCraft(1), "turning it into a silo still works");

        inv(vault, 1, plate, 2, plank, 2);
        assertEquals(List.of(new IntermediatePlanner.Step(4, 1), new IntermediatePlanner.Step(2, 1)), pl.plan(2, 1));
        assertEquals(List.of(new IntermediatePlanner.Step(4, 1), new IntermediatePlanner.Step(3, 1),
                new IntermediatePlanner.Step(0, 1)), pl.plan(0, 1), "the silo from materials, not from the vault");
    }
}
