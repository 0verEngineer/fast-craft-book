package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.ArrayList;
import java.util.List;

/**
 * The last few {@link IntermediatePlanner}s, one per (station universe, grid fit). Building one costs
 * O(station recipes) (its producer map, a second craftability state, a few arrays the size of the
 * index), and switching between the inventory (2x2) and a crafting table used to throw the other
 * one away every time. Planners of a different craftability state (another index) are dropped.
 * Headless; client thread only.
 */
public final class PlannerCache {
    private final int capacity;
    /** Most recently used last. */
    private final List<IntermediatePlanner> planners = new ArrayList<>();
    private int built;

    public PlannerCache(int capacity) {
        this.capacity = Math.max(1, capacity);
    }

    /** The planner for this station, built on a miss; its depth is set and its candidates are fresh. */
    public IntermediatePlanner get(RecipeIndex index, CraftabilityState state, ExactMatcher matcher, int[] universe,
                                   long[] fits, int depth) {
        IntermediatePlanner found = null;
        for (int i = 0; i < planners.size(); i++) {
            if (planners.get(i).isFor(state, universe, fits)) {
                found = planners.remove(i);
                break;
            }
        }
        if (found == null) {
            planners.removeIf(p -> !p.usesState(state));
            while (planners.size() >= capacity) {
                planners.remove(0);
            }
            found = new IntermediatePlanner(index, state, matcher, universe, fits, depth);
            built++;
        }
        planners.add(found);
        found.setDepth(depth);
        found.refresh();
        return found;
    }

    /** How many planners were built so far (tests, diagnostics). */
    public int built() {
        return built;
    }

    public int size() {
        return planners.size();
    }

    public void clear() {
        planners.clear();
    }
}
