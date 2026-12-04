package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import static org.junit.jupiter.api.Assertions.*;

class PlannerCacheTest {
    static RecipeIndex index() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int a = b.category("a");
        int c = b.category("c");
        b.add(new RecipeInput(a, new int[][]{{1}}, null, null, 2, 1, 2, "r2", "minecraft", "a|minecraft:x", null, true, true, false));
        b.add(new RecipeInput(c, new int[][]{{2}}, null, null, 3, 1, 3, "r3", "minecraft", "c|minecraft:y", null, true, true, false));
        return b.build(8);
    }

    @Test
    void switchingBetweenStationsReusesThePlanners() {
        RecipeIndex idx = index();
        CraftabilityState st = new CraftabilityState(idx);
        ExactMatcher m = new ExactMatcher(st);
        int[] crafting = BookList.universe(idx, new int[]{0});
        int[] furnace = BookList.universe(idx, new int[]{1});
        long[] small = new long[(idx.recipeCount + 63) / 64];
        PlannerCache cache = new PlannerCache(3);

        IntermediatePlanner table = cache.get(idx, st, m, crafting, null, 2);
        IntermediatePlanner inventory = cache.get(idx, st, m, crafting, small, 2);
        assertNotSame(table, inventory, "the 2x2 grid is another planner");
        for (int i = 0; i < 10; i++) {
            assertSame(table, cache.get(idx, st, m, crafting, null, 2), "switch " + i);
            assertSame(inventory, cache.get(idx, st, m, crafting, small, 2), "switch " + i);
        }
        assertEquals(2, cache.built(), "two switches back and forth build nothing");
        IntermediatePlanner oven = cache.get(idx, st, m, furnace, null, 2);
        assertEquals(3, cache.built());
        assertSame(table, cache.get(idx, st, m, crafting, null, 2), "three planners fit");
        assertSame(oven, cache.get(idx, st, m, furnace, null, 2));
        assertEquals(3, cache.built());
    }

    @Test
    void theLeastRecentlyUsedPlannerGoesFirst() {
        RecipeIndex idx = index();
        CraftabilityState st = new CraftabilityState(idx);
        ExactMatcher m = new ExactMatcher(st);
        int[] u0 = BookList.universe(idx, new int[]{0});
        int[] u1 = BookList.universe(idx, new int[]{1});
        PlannerCache cache = new PlannerCache(1);
        IntermediatePlanner first = cache.get(idx, st, m, u0, null, 2);
        IntermediatePlanner second = cache.get(idx, st, m, u1, null, 2);
        assertEquals(1, cache.size());
        assertNotSame(first, second);
        assertNotSame(first, cache.get(idx, st, m, u0, null, 2), "the first one was dropped");
        assertEquals(3, cache.built());
    }

    @Test
    void aPlannerOfAnotherStateIsDropped() {
        RecipeIndex idx = index();
        CraftabilityState old = new CraftabilityState(idx);
        CraftabilityState fresh = new CraftabilityState(idx);
        int[] u = BookList.universe(idx, new int[]{0});
        PlannerCache cache = new PlannerCache(3);
        IntermediatePlanner p = cache.get(idx, old, new ExactMatcher(old), u, null, 2);
        IntermediatePlanner q = cache.get(idx, fresh, new ExactMatcher(fresh), u, null, 2);
        assertNotSame(p, q);
        assertEquals(1, cache.size(), "the planner of the old state is gone");
    }

    @Test
    void theDepthIsSetOnEveryGet() {
        RecipeIndex idx = index();
        CraftabilityState st = new CraftabilityState(idx);
        ExactMatcher m = new ExactMatcher(st);
        int[] u = BookList.universe(idx, new int[]{0});
        PlannerCache cache = new PlannerCache(3);
        assertEquals(2, cache.get(idx, st, m, u, null, 2).depth());
        assertEquals(3, cache.get(idx, st, m, u, null, 3).depth());
        assertEquals(1, cache.built());
    }
}
