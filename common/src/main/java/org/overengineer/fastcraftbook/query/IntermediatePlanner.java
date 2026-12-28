package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Crafting intermediates at one station: a recipe whose missing ingredients can themselves be
 * crafted here from the inventory, up to {@code depth} levels deep (logs -> planks -> sticks ->
 * torch is depth 2 for the torch).
 *
 * <p>Two levels of answers, like the rest of the book:
 * <ul>
 *   <li>{@link #isCandidate} (cheap, all recipes): the cascade run on "reachable" item types, i.e.
 *       the inventory plus the results of the station's candidate recipes, level by level. Only
 *       recomputed when the item types change.</li>
 *   <li>{@link #plan} (exact, one recipe): a greedy plan with amounts on a simulated inventory,
 *       so an ingredient is never used twice. Cached per recipe until the counts change.</li>
 * </ul>
 * The planner is greedy (first producer that works, in the order of {@link RecipePreference}), not optimal;
 * component variants are treated as their plain item. An intermediate is never made from the item the plan is
 * for (vault -> silo -> vault makes no vault). Headless; client thread only.
 */
public final class IntermediatePlanner {
    /** One crafting step: run {@code recipe} {@code times} times. */
    public record Step(int recipe, int times) {
    }

    private static final int MAX_ITEMS_TRIED = 8;
    private static final int MAX_PRODUCERS_TRIED = 3;

    private final RecipeIndex index;
    private final CraftabilityState state;
    private final ExactMatcher matcher;
    private final int[] stationRecipes;
    private final long[] fits;
    private final Map<Integer, int[]> producers = new HashMap<>();
    private int depth;

    // reachable types (cheap candidates)
    private final CraftabilityState reach;
    private long reachAtTypes = Long.MIN_VALUE;
    private int reachDepth = -1;
    private int[] reachIds = new int[64];
    private int[] reachOnes = new int[64];
    private final int[] reachMark;
    private int reachGen;

    // exact plans, cached per recipe until the counts change
    private final byte[] cache;
    private final int[] cacheStamp;
    private int stamp = 1;
    private long cacheVersion = Long.MIN_VALUE;
    private int cacheDepth = -1;

    // simulated inventory for one plan
    private final int[] avail;
    private final int[] availStamp;
    private int availGen;
    private int[] journalItem = new int[64];
    private int[] journalOld = new int[64];
    private int journalSize;
    private final List<Step> steps = new ArrayList<>();
    private final List<Integer> onStack = new ArrayList<>();

    /**
     * @param stationRecipes the station's recipes in base order (the book's universe)
     * @param fits           recipes that fit the station's grid (2x2 inventory), null = all
     */
    public IntermediatePlanner(RecipeIndex index, CraftabilityState state, ExactMatcher matcher,
                               int[] stationRecipes, long[] fits, int depth) {
        this.index = index;
        this.state = state;
        this.matcher = matcher;
        this.stationRecipes = stationRecipes;
        this.fits = fits;
        this.depth = depth;
        this.reach = new CraftabilityState(index);
        this.reachMark = new int[index.itemCount];
        this.cache = new byte[index.recipeCount];
        this.cacheStamp = new int[index.recipeCount];
        this.avail = new int[index.itemCount];
        this.availStamp = new int[index.itemCount];
        indexProducers();
    }

    public boolean isFor(CraftabilityState st, int[] universe, long[] fitsMask) {
        return st == state && universe == stationRecipes && fitsMask == fits;
    }

    /** True if this planner works on the given craftability state (the state of one index). */
    public boolean usesState(CraftabilityState st) {
        return st == state;
    }

    public void setDepth(int depth) {
        this.depth = Math.max(0, depth);
    }

    public int depth() {
        return depth;
    }

    /** Producers per result item: by preference (conversions last), then the station's base order. */
    private void indexProducers() {
        Map<Integer, List<Integer>> lists = new HashMap<>();
        for (int r : stationRecipes) {
            int item = index.recipeResultItem[r];
            if (item < 0 || item >= index.itemCount || index.recipeResultCount[r] <= 0 || !fitsHere(r)) {
                continue;
            }
            lists.computeIfAbsent(item, k -> new ArrayList<>()).add(r);
        }
        lists.forEach((item, list) -> {
            int[] arr = new int[list.size()];
            int n = 0;
            if (list.size() > 1) {
                list.sort(java.util.Comparator.comparingInt(r -> RecipePreference.rank(index, r))); // stable
            }
            for (int r : list) {
                arr[n++] = r;
            }
            producers.put(item, arr);
        });
    }

    private boolean fitsHere(int r) {
        return fits == null || RecipeIndex.bit(fits, r);
    }

    // ------------------------------------------------------------------ cheap candidates

    /** Recomputes the reachable types if the inventory's item types changed. */
    public void refresh() {
        if (reachAtTypes == state.typesVersion() && reachDepth == depth) {
            return;
        }
        reachAtTypes = state.typesVersion();
        reachDepth = depth;
        if (++reachGen == Integer.MAX_VALUE) {
            Arrays.fill(reachMark, 0);
            reachGen = 1;
        }
        int n = 0;
        for (int i = 0; i < state.presentSize(); i++) {
            n = addReach(state.presentItem(i), n);
        }
        reach.update(reachIds, reachOnes, n);
        for (int level = 0; level < depth; level++) {
            int before = n;
            for (int r : stationRecipes) {
                if (reach.isCandidate(r) && fitsHere(r)) {
                    n = addReach(index.recipeResultItem[r], n);
                }
            }
            if (n == before) {
                break;
            }
            reach.update(reachIds, reachOnes, n);
        }
    }

    private int addReach(int item, int n) {
        if (item < 0 || item >= reachMark.length || reachMark[item] == reachGen) {
            return n;
        }
        reachMark[item] = reachGen;
        if (n == reachIds.length) {
            reachIds = Arrays.copyOf(reachIds, n * 2);
            reachOnes = Arrays.copyOf(reachOnes, n * 2);
        }
        reachIds[n] = item;
        reachOnes[n] = 1;
        return n + 1;
    }

    /** Candidate via intermediates: not a candidate on its own, but with the reachable types. */
    public boolean isCandidate(int recipe) {
        return depth > 0 && !state.isCandidate(recipe) && reach.isCandidate(recipe);
    }

    // ------------------------------------------------------------------ exact plans

    /** Exact: craftable here via intermediates (and not directly). Cached until the counts change. */
    public boolean canCraft(int recipe) {
        refresh(); // the producer filter in craftMissing reads the reachable types
        if (depth == 0 || !reach.isCandidate(recipe)) {
            return false;
        }
        if (cacheVersion != state.countsVersion() || cacheDepth != depth) {
            cacheVersion = state.countsVersion();
            cacheDepth = depth;
            if (++stamp == Integer.MAX_VALUE) {
                Arrays.fill(cacheStamp, 0);
                stamp = 1;
            }
        }
        if (cacheStamp[recipe] == stamp) {
            return cache[recipe] == 2;
        }
        boolean ok = !matcher.canCraft(recipe) && plan(recipe, 1) != null;
        cacheStamp[recipe] = stamp;
        cache[recipe] = (byte) (ok ? 2 : 1);
        return ok;
    }

    /**
     * Plan for crafting {@code sets} times: the intermediate steps in execution order, the recipe
     * itself last. Null if not possible within the depth.
     */
    public List<Step> plan(int recipe, int sets) {
        refresh();
        if (++availGen == Integer.MAX_VALUE) {
            Arrays.fill(availStamp, 0);
            availGen = 1;
        }
        journalSize = 0;
        steps.clear();
        onStack.clear();
        if (!need(recipe, sets, depth)) {
            return null;
        }
        return List.copyOf(steps);
    }

    /** Largest number of sets (up to {@code cap}) the plan can produce. */
    public int maxSets(int recipe, int cap) {
        if (plan(recipe, 1) == null) {
            return 0;
        }
        int lo = 1;
        int hi = 1;
        while (hi < cap && plan(recipe, Math.min(cap, hi * 2)) != null) {
            lo = Math.min(cap, hi * 2);
            hi = lo;
        }
        if (hi >= cap) {
            return cap;
        }
        hi = Math.min(cap, hi * 2);
        while (lo < hi - 1) {
            int mid = (lo + hi) >>> 1;
            if (plan(recipe, mid) != null) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    private int availOf(int item) {
        if (availStamp[item] != availGen) {
            availStamp[item] = availGen;
            avail[item] = state.count(item);
        }
        return avail[item];
    }

    private void setAvail(int item, int value) {
        if (journalSize == journalItem.length) {
            journalItem = Arrays.copyOf(journalItem, journalSize * 2);
            journalOld = Arrays.copyOf(journalOld, journalSize * 2);
        }
        journalItem[journalSize] = item;
        journalOld[journalSize] = availOf(item);
        journalSize++;
        avail[item] = value;
    }

    private void undo(int toJournal, int toSteps) {
        while (journalSize > toJournal) {
            journalSize--;
            avail[journalItem[journalSize]] = journalOld[journalSize];
        }
        while (steps.size() > toSteps) {
            steps.remove(steps.size() - 1);
        }
    }

    /** Takes what the inventory has for {@code times} runs of the recipe, crafting the rest. */
    private boolean need(int recipe, int times, int levels) {
        RecipeIndex idx = index;
        int sStart = idx.recipeSlotOffsets[recipe];
        int sEnd = idx.recipeSlotOffsets[recipe + 1];
        onStack.add(recipe);
        try {
            // amounts per distinct ingredient
            int[] ings = new int[sEnd - sStart];
            int[] rem = new int[sEnd - sStart];
            int groups = 0;
            for (int s = sStart; s < sEnd; s++) {
                int ing = idx.recipeSlotIng[s];
                if (idx.ingAlwaysSat[ing] && idx.ingItemOffsets[ing] == idx.ingItemOffsets[ing + 1]) {
                    continue; // nothing to check (fluids etc.)
                }
                int g = 0;
                while (g < groups && ings[g] != ing) g++;
                if (g == groups) {
                    ings[g] = ing;
                    rem[g] = 0;
                    groups++;
                }
                rem[g] += idx.recipeSlotAmount[s] * times;
            }
            // 1) take from the (simulated) inventory
            for (int g = 0; g < groups; g++) {
                rem[g] = take(ings[g], rem[g]);
            }
            // 2) craft what is missing
            for (int g = 0; g < groups; g++) {
                if (rem[g] > 0 && (levels == 0 || !craftMissing(ings[g], rem[g], levels))) {
                    return false;
                }
            }
            steps.add(new Step(recipe, times));
            return true;
        } finally {
            onStack.remove(onStack.size() - 1);
        }
    }

    /** Takes up to {@code amount} of items accepted by the ingredient; returns what is still missing. */
    private int take(int ing, int amount) {
        int from = index.ingItemOffsets[ing];
        int to = index.ingItemOffsets[ing + 1];
        if (to - from <= state.presentSize()) {
            for (int k = from; k < to && amount > 0; k++) {
                amount = takeItem(index.ingItemValues[k], amount);
            }
        } else {
            for (int p = 0; p < state.presentSize() && amount > 0; p++) {
                int item = state.presentItem(p);
                if (index.ingredientContainsItem(ing, item)) {
                    amount = takeItem(item, amount);
                }
            }
        }
        return amount;
    }

    /** True if one of the {@code count} outermost recipes being planned makes this item. */
    private boolean isMadeByOuter(int item, int count) {
        for (int i = 0; i < count; i++) {
            if (index.recipeResultItem[onStack.get(i)] == item) {
                return true;
            }
        }
        return false;
    }

    private int takeItem(int item, int amount) {
        // the recipe itself may use up its own item (a recolored one), an intermediate for it may not
        if (item < 0 || item >= avail.length || isMadeByOuter(item, onStack.size() - 1)) {
            return amount;
        }
        int a = availOf(item);
        if (a <= 0) {
            return amount;
        }
        int t = Math.min(a, amount);
        setAvail(item, a - t);
        if (matcher.hasVariants()) {
            takeVariantShare(item, a, t);
        }
        return amount - t;
    }

    /**
     * The inventory counts a variant stack (a water bottle) under its variant id and under the plain item: taking from
     * one must take from the other, or one bottle would serve "any potion" and "a water bottle" in the same plan.
     * A plain item takes the stacks that are no known variant first, like {@code ExactMatcher.capacity}.
     */
    private void takeVariantShare(int item, int availBefore, int taken) {
        int base = matcher.variantBaseOf(item);
        if (base >= 0) {
            if (base < avail.length) {
                setAvail(base, Math.max(0, availOf(base) - taken));
            }
            return;
        }
        int plainOnly = availBefore;
        for (int p = 0; p < state.presentSize(); p++) {
            int variant = state.presentItem(p);
            if (variant != item && variant < avail.length && matcher.variantBaseOf(variant) == item) {
                plainOnly -= availOf(variant);
            }
        }
        int spill = taken - Math.max(0, plainOnly);
        for (int p = 0; p < state.presentSize() && spill > 0; p++) {
            int variant = state.presentItem(p);
            if (variant != item && variant < avail.length && matcher.variantBaseOf(variant) == item) {
                int d = Math.min(availOf(variant), spill);
                setAvail(variant, availOf(variant) - d);
                spill -= d;
            }
        }
    }

    /**
     * Crafts {@code amount} of some item accepted by the ingredient with a producer at this station.
     * Only producers that can work at all are tried (and counted against the limit): with no level
     * left all their ingredient types must be present, otherwise they must be reachable. Big packs
     * have many recipes for common intermediates (string from wool, cobwebs, essences ...); the one
     * that works with the inventory is often not among the first few.
     */
    private boolean craftMissing(int ing, int amount, int levels) {
        int from = index.ingItemOffsets[ing];
        int to = index.ingItemOffsets[ing + 1];
        int itemsTried = 0;
        for (int k = from; k < to && itemsTried < MAX_ITEMS_TRIED; k++) {
            int item = index.ingItemValues[k];
            int[] makers = producers.get(item);
            if (makers == null || isMadeByOuter(item, onStack.size())) {
                continue;
            }
            boolean any = false;
            int tried = 0;
            // pass 0: producers whose ingredient types are all present; pass 1: reachable via further levels
            for (int pass = 0; pass < 2 && tried < MAX_PRODUCERS_TRIED; pass++) {
                if (pass == 1 && levels <= 1) {
                    break; // no level left for intermediates of the intermediate
                }
                for (int p : makers) {
                    if (tried >= MAX_PRODUCERS_TRIED) {
                        break;
                    }
                    boolean direct = state.isCandidate(p);
                    if (pass == 0 ? !direct : direct || !reach.isCandidate(p)) {
                        continue;
                    }
                    if (onStack.contains(p)) {
                        continue; // a cycle (block -> ingot -> block)
                    }
                    any = true;
                    tried++;
                    int per = index.recipeResultCount[p];
                    int crafts = (amount + per - 1) / per;
                    int journalMark = journalSize;
                    int stepsMark = steps.size();
                    if (need(p, crafts, levels - 1)) {
                        // the leftovers stay in the simulated inventory for later ingredients
                        setAvail(item, availOf(item) + crafts * per - amount);
                        return true;
                    }
                    undo(journalMark, stepsMark);
                }
            }
            if (any) {
                itemsTried++;
            }
        }
        return false;
    }
}
