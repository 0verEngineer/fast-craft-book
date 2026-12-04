package org.overengineer.fastcraftbook.query;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;
import org.overengineer.fastcraftbook.testutil.SyntheticRecipes;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Book open at the size of the real pack (283k recipes, 59k items) with a full, realistic
 * inventory: many type-level candidates, most of them not exactly craftable. Measures the list
 * build plus the exact verification needed to fill the first page.
 */
class OpenBenchmarkTest {
    @Test
    void benchmarkOpenAtPackSize() {
        SyntheticRecipes syn = new SyntheticRecipes(7, 283_000, 59_000);
        RecipeIndex idx = syn.index;
        Random rnd = new Random(3);
        double best = Double.MAX_VALUE;
        double bestBuild = Double.MAX_VALUE;
        int candidates = 0;
        int verifiedChecks = 0;
        for (int round = 0; round < 12; round++) {
            CraftabilityState st = new CraftabilityState(idx);
            ExactMatcher m = new ExactMatcher(st);
            // 60 item types, mostly popular items and a few tag members, small stacks
            int n = 60;
            int[] ids = new int[n];
            int[] am = new int[n];
            for (int i = 0; i < n; i++) {
                ids[i] = i < 40 ? (int) (Math.pow(rnd.nextDouble(), 3) * syn.itemCount) : rnd.nextInt(syn.itemCount);
                am[i] = 1 + rnd.nextInt(3);
            }
            st.update(ids, am, n);
            candidates = st.candidateCount();

            BookList.Request req = new BookList.Request();
            req.categories = new int[]{0};
            req.split = BookList.Split.SELECTIVE;
            req.partition = true;
            long t0 = System.nanoTime();
            int[] universe = BookList.universe(idx, req.categories);
            BookList list = new BookList(idx, st, m);
            list.build(req, universe);
            long t1 = System.nanoTime();
            int page = Math.min(list.size(), 45);
            for (int i = 0; i < page; i++) {
                int e = list.entryAt(i);
                list.isEntryCraftable(e);
            }
            long t2 = System.nanoTime();
            verifiedChecks = (int) m.checks;
            if (round >= 4) {
                best = Math.min(best, (t2 - t0) / 1e6);
                bestBuild = Math.min(bestBuild, (t1 - t0) / 1e6);
            }
        }
        System.out.printf("open@283k: total=%.3fms build=%.3fms candidates=%d verified=%d%n",
                best, bestBuild, candidates, verifiedChecks);
        // deterministic sizes first (the generator and the inventory are seeded): the open must stay O(inventory) and
        // verify the first page only, whatever the machine's speed
        assertEquals(2366, candidates, "type-level candidates of the seeded inventory");
        assertTrue(verifiedChecks > 0 && verifiedChecks <= 100, "exact checks for one page: " + verifiedChecks);
        // the target is 5 ms; the measured value is ~3.7 ms on the development machine. Ten times that catches a
        // regression to something that scales with the recipes without flickering on a slow CI runner.
        assertTrue(best < 40, "open took " + best + " ms (target 5 ms, measured ~3.7 ms)");
    }
}
