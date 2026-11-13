package org.overengineer.fastcraftbook.state;

import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Arrays;

/**
 * Mutable, world-scoped craftability state (plan section 4.2).
 *
 * <p>Holds per-ingredient support counters, per-recipe satisfied counters and the candidate
 * bitmap, kept up to date incrementally by {@link Cascade}. Lives as long as the connection and
 * the index it was created for, never on a screen object.
 *
 * <p>Owned by the client thread. Not thread-safe.
 */
public final class CraftabilityState {
    public final RecipeIndex index;

    /** How many present item TYPES satisfy each ingredient. */
    final short[] ingredientSupport;
    /** How many distinct cascading ingredients of each recipe are satisfied. */
    final short[] recipeSatisfied;
    /** Bitmap: recipeSatisfied == recipeIngCount. Superset of the exactly craftable recipes. */
    final long[] candidates;
    int candidateCount;

    /** Current amount per item id (0 = not present). */
    final int[] counts;
    /** Distinct present item ids, unordered. */
    int[] present = new int[64];
    int presentSize;

    /** Incremented whenever the set of distinct item ids changes. */
    long typesVersion;
    /** Incremented whenever any count changes (includes type changes). */
    long countsVersion;

    private final int[] mark;
    private final int[] pos;
    private int markGen;
    private int[] newIds = new int[64];
    private int[] newAmounts = new int[64];

    public CraftabilityState(RecipeIndex index) {
        this.index = index;
        this.ingredientSupport = new short[index.ingredientCount];
        this.recipeSatisfied = new short[index.recipeCount];
        this.candidates = RecipeIndex.newBitmap(index.recipeCount);
        this.counts = new int[index.itemCount];
        this.mark = new int[index.itemCount];
        this.pos = new int[index.itemCount];
        // Recipes without any cascading ingredient are permanently candidates.
        for (int r = 0; r < index.recipeCount; r++) {
            if (index.recipeIngCount[r] == 0) {
                RecipeIndex.setBit(candidates, r);
                candidateCount++;
            }
        }
    }

    /**
     * Replaces the inventory snapshot. Runs the cascade only for item types that appeared or
     * disappeared; pure count changes only bump {@link #countsVersion}.
     *
     * @param itemIds item ids, may contain duplicates (amounts are summed); ids outside the
     *                index are ignored
     * @param amounts amounts aligned with itemIds
     * @param n       number of valid entries
     * @return what changed
     */
    public Change update(int[] itemIds, int[] amounts, int n) {
        int gen = ++markGen;
        if (gen == Integer.MAX_VALUE) {
            Arrays.fill(mark, 0);
            markGen = gen = 1;
        }
        // Aggregate new snapshot into a scratch list, marking which items are in it.
        if (newIds.length < n) {
            newIds = new int[n];
            newAmounts = new int[n];
        }
        int newSize = 0;
        for (int i = 0; i < n; i++) {
            int id = itemIds[i];
            if (id < 0 || id >= counts.length || amounts[i] <= 0) {
                continue;
            }
            if (mark[id] != gen) {
                mark[id] = gen;
                pos[id] = newSize;
                newIds[newSize] = id;
                newAmounts[newSize] = amounts[i];
                newSize++;
            } else {
                newAmounts[pos[id]] += amounts[i];
            }
        }

        boolean typesChanged = false;
        boolean countsChanged = false;
        // Removed types: present before, not marked now.
        for (int i = 0; i < presentSize; i++) {
            int id = present[i];
            if (mark[id] != gen) {
                Cascade.onDistinctItemRemoved(this, id);
                counts[id] = 0;
                typesChanged = true;
            }
        }
        // Added types and count changes.
        for (int k = 0; k < newSize; k++) {
            int id = newIds[k];
            int old = counts[id];
            if (old == 0) {
                Cascade.onDistinctItemAdded(this, id);
                typesChanged = true;
            } else if (old != newAmounts[k]) {
                countsChanged = true;
            }
            counts[id] = newAmounts[k];
        }
        if (typesChanged) {
            if (present.length < newSize) {
                present = new int[Math.max(newSize, present.length * 2)];
            }
            System.arraycopy(newIds, 0, present, 0, newSize);
            presentSize = newSize;
            typesVersion++;
        }
        if (typesChanged || countsChanged) {
            countsVersion++;
        }
        return typesChanged ? Change.TYPES : countsChanged ? Change.COUNTS : Change.NONE;
    }

    public boolean isCandidate(int recipe) {
        return RecipeIndex.bit(candidates, recipe);
    }

    public int candidateCount() {
        return candidateCount;
    }

    /** Number of distinct cascading ingredients of the recipe currently satisfied. */
    public int satisfied(int recipe) {
        return recipeSatisfied[recipe];
    }

    public int required(int recipe) {
        return index.recipeIngCount[recipe];
    }

    /** True if some but not all ingredients are present ("you have 2 of 3"). */
    public boolean isPartial(int recipe) {
        int s = recipeSatisfied[recipe];
        return s > 0 && s < index.recipeIngCount[recipe];
    }

    public int count(int item) {
        return item >= 0 && item < counts.length ? counts[item] : 0;
    }

    public int presentSize() {
        return presentSize;
    }

    public int presentItem(int i) {
        return present[i];
    }

    public long typesVersion() {
        return typesVersion;
    }

    public long countsVersion() {
        return countsVersion;
    }

    /** Read-only view of the candidate bitmap. */
    public long[] candidateBits() {
        return candidates;
    }

    public enum Change {
        NONE, COUNTS, TYPES
    }
}
