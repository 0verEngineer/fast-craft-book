package org.overengineer.fastcraftbook.state;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;

import static org.junit.jupiter.api.Assertions.*;

/** The cascade directly: an ingredient flips once per distinct item type, a recipe becomes a candidate with its last ingredient. */
class CascadeTest {
    private static final int A = 1, B = 2, C = 3, D = 4;

    private static RecipeInput r(int cat, int result, int[]... slots) {
        return new RecipeInput(cat, slots, null, null, result, 1, result, "x", "test", null, null, true, true, false);
    }

    private static CraftabilityState state() {
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int cat = b.category("c");
        b.add(r(cat, 10, new int[]{A}, new int[]{B}));          // 0: A and B
        b.add(r(cat, 11, new int[]{A, C}));                      // 1: A or C
        b.add(r(cat, 12, new int[]{A}, new int[]{A}));           // 2: two slots wanting A
        RecipeIndex idx = b.build(20);
        return new CraftabilityState(idx);
    }

    private static int count(CraftabilityState st) {
        int n = 0;
        for (int r = 0; r < st.index.recipeCount; r++) {
            if (st.isCandidate(r)) n++;
        }
        return n;
    }

    @Test
    void aRecipeBecomesACandidateWithItsLastIngredient() {
        CraftabilityState st = state();
        assertEquals(0, st.candidateCount());
        Cascade.onDistinctItemAdded(st, A);
        assertTrue(st.isCandidate(1), "A alone satisfies the A-or-C recipe");
        assertFalse(st.isCandidate(0), "B is still missing");
        Cascade.onDistinctItemAdded(st, B);
        assertTrue(st.isCandidate(0));
        assertEquals(count(st), st.candidateCount(), "the counter matches the bitmap");
    }

    @Test
    void anotherItemOfTheSameIngredientFlipsNothingTwice() {
        CraftabilityState st = state();
        Cascade.onDistinctItemAdded(st, A);
        int after = st.candidateCount();
        Cascade.onDistinctItemAdded(st, C); // a second way to satisfy the A-or-C ingredient
        assertEquals(after, st.candidateCount(), "the ingredient was satisfied already");
        Cascade.onDistinctItemRemoved(st, A);
        assertTrue(st.isCandidate(1), "C still satisfies it");
        Cascade.onDistinctItemRemoved(st, C);
        assertFalse(st.isCandidate(1));
    }

    @Test
    void removingTakesTheCandidateBackAndTheCounterStaysRight() {
        CraftabilityState st = state();
        for (int item : new int[]{A, B, C, D}) {
            Cascade.onDistinctItemAdded(st, item);
        }
        assertEquals(count(st), st.candidateCount());
        for (int item : new int[]{B, A, D, C}) {
            Cascade.onDistinctItemRemoved(st, item);
            assertEquals(count(st), st.candidateCount(), "after removing " + item);
        }
        assertEquals(0, st.candidateCount());
    }
}
