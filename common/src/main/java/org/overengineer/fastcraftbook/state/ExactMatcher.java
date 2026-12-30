package org.overengineer.fastcraftbook.state;

import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Arrays;

/**
 * Exact craftability check for single recipes (plan section 5.3).
 *
 * <p>The cascade only proves "every ingredient has at least one present item type". This check
 * additionally verifies amounts and the assignment constraint (two slots want the same item,
 * you have it once) by solving a small max-flow problem:
 * source -> ingredient group (capacity = summed slot amounts) -> present item (if accepted)
 * -> sink (capacity = amount in inventory).
 *
 * <p>Candidate lists are narrowed to the items actually present (at most a few dozen), never the
 * full item list of a tag. Results are cached per recipe until the inventory counts change.
 *
 * <p>Ingredients that are always satisfied and have no item list cannot be checked and are
 * assumed satisfied (over-approximation, plan 11.1).
 *
 * <p>Component variants (a water bottle) are reported by the inventory under their variant id
 * and under the plain item id. In the flow graph a variant stack is one node; the plain item's
 * node only holds the stacks that are no known variant, and an ingredient accepting the plain
 * item also reaches its variants. So one stack never counts twice.
 */
public final class ExactMatcher {
    private final CraftabilityState state;
    private final RecipeIndex index;

    // per-recipe cache: 0 = unknown, 1 = no, 2 = yes; valid while cacheVersion == countsVersion
    private final byte[] cache;
    private final int[] cacheStamp;
    private int stamp = 1;
    private long cacheVersion = Long.MIN_VALUE;
    /** Number of uncached checks so far (diagnostics). */
    public long checks;
    /** Time spent in uncached checks (diagnostics). */
    public long checkNanos;

    // scratch
    private int[] groupIng = new int[16];
    private int[] groupNeed = new int[16];
    private int[] localItem = new int[64];
    private int[][] cap = new int[0][];
    private int[] parent = new int[0];
    private int[] queue = new int[0];

    // component variants: ids >= firstVariant, variantBase[id - firstVariant] = plain item id or -1
    private final int firstVariant;
    private final int[] variantBase;
    // scratch: edges group -> local item, collected before the graph is sized
    private int[] edgeGroup = new int[64];
    private int[] edgeLocal = new int[64];
    private int[] localCap = new int[64];
    private int[] localSeen = new int[64];
    private int seenStamp;
    private int items;
    private int edges;
    // amounts to ignore during checkWithout, else null
    private int[] minus;
    /** Crafts a check asks for at once ({@link #maxCrafts}), else 1. */
    private int times = 1;
    // ingredient groups of the last check (assignment reads its graph)
    private int lastGroups;

    public ExactMatcher(CraftabilityState state) {
        this(state, Integer.MAX_VALUE, new int[0]);
    }

    public ExactMatcher(CraftabilityState state, int firstVariant, int[] variantBase) {
        this.state = state;
        this.index = state.index;
        this.firstVariant = firstVariant;
        this.variantBase = variantBase;
        this.cache = new byte[index.recipeCount];
        this.cacheStamp = new int[index.recipeCount];
    }

    /** Cached exact check. */
    public boolean canCraft(int recipe) {
        if (cacheVersion != state.countsVersion) {
            cacheVersion = state.countsVersion;
            if (++stamp == Integer.MAX_VALUE) {
                Arrays.fill(cacheStamp, 0);
                stamp = 1;
            }
        }
        if (cacheStamp[recipe] == stamp) {
            return cache[recipe] == 2;
        }
        checks++;
        long t0 = System.nanoTime();
        boolean result = state.isCandidate(recipe) && check(recipe);
        checkNanos += System.nanoTime() - t0;
        cacheStamp[recipe] = stamp;
        cache[recipe] = (byte) (result ? 2 : 1);
        return result;
    }

    /** An ingredient of a recipe (all its slots together) of which {@code missing} of {@code need} items are not there. */
    public record Missing(int ingredient, int need, int missing) {
    }

    /**
     * What is missing for one craft, in the order of the recipe's slots; empty if it can be crafted. Ingredients that cannot
     * be checked (no item list) are left out. When two ingredients compete for the same items, which of them is named is
     * arbitrary, the total is right. Uncached; meant for a single hovered recipe.
     */
    public java.util.List<Missing> missing(int recipe) {
        java.util.List<Missing> out = new java.util.ArrayList<>();
        if (!check(recipe, true)) {
            for (int g = 0; g < lastGroups; g++) {
                int left = cap[0][1 + g]; // what the flow from the source could not cover
                if (left > 0) {
                    out.add(new Missing(groupIng[g], groupNeed[g], left));
                }
            }
        }
        return out;
    }

    /** How often the recipe can be crafted with what is there, up to {@code cap}. Uncached; meant for a single hovered recipe. */
    public int maxCrafts(int recipe, int cap) {
        int lo = 0;
        int hi = cap;
        try {
            while (lo < hi) {
                int mid = (lo + hi + 1) >>> 1;
                times = mid;
                if (check(recipe)) {
                    lo = mid;
                } else {
                    hi = mid - 1;
                }
            }
        } finally {
            times = 1;
        }
        return lo;
    }

    /** Uncached exact check, ignoring the candidate bitmap. */
    public boolean check(int recipe) {
        return check(recipe, false);
    }

    /** {@code full}: assigns what is there also when it is clear early that something is missing. */
    private boolean check(int recipe, boolean full) {
        RecipeIndex idx = index;
        int sStart = idx.recipeSlotOffsets[recipe];
        int sEnd = idx.recipeSlotOffsets[recipe + 1];

        // 1) group slots by ingredient, summing amounts
        int groups = 0;
        for (int s = sStart; s < sEnd; s++) {
            int ing = idx.recipeSlotIng[s];
            if (idx.ingAlwaysSat[ing] && idx.ingItemOffsets[ing] == idx.ingItemOffsets[ing + 1]) {
                continue; // nothing we can check
            }
            int g = 0;
            while (g < groups && groupIng[g] != ing) {
                g++;
            }
            if (g == groups) {
                if (groups == groupIng.length) {
                    groupIng = Arrays.copyOf(groupIng, groups * 2);
                    groupNeed = Arrays.copyOf(groupNeed, groups * 2);
                }
                groupIng[g] = ing;
                groupNeed[g] = 0;
                groups++;
            }
            groupNeed[g] += idx.recipeSlotAmount[s] * times;
        }
        lastGroups = groups;
        if (groups == 0) {
            return true;
        }

        // 2) narrow to present items, collect the local items and the edges; the graph is sized
        //    by the items this recipe can use, not by everything in the inventory. With few item
        //    types the present list is scanned; with many (a storage network) the ingredient's
        //    own item list is, whichever is shorter.
        int presentSize = state.presentSize;
        int[] present = state.present;
        items = 0;
        edges = 0;
        if (localItem.length < presentSize) {
            localItem = new int[presentSize];
            localCap = new int[presentSize];
            localSeen = new int[presentSize];
        }
        int totalNeed = 0;
        for (int g = 0; g < groups; g++) {
            int ing = groupIng[g];
            seenStamp++;
            int available = 0;
            int ingFrom = idx.ingItemOffsets[ing];
            int ingTo = idx.ingItemOffsets[ing + 1];
            if (ingTo - ingFrom < presentSize) {
                for (int k = ingFrom; k < ingTo; k++) {
                    int item = idx.ingItemValues[k];
                    if (item >= 0 && item < state.counts.length && state.counts[item] > 0) {
                        available += addEdge(g, item, present, presentSize);
                    }
                }
                if (variantBase.length > 0) {
                    // variants of accepted plain items (a water bottle for "any potion")
                    for (int p = 0; p < presentSize; p++) {
                        int item = present[p];
                        int base = variantBaseOf(item);
                        if (base >= 0 && !idx.ingredientContainsItem(ing, item) && idx.ingredientContainsItem(ing, base)) {
                            available += addEdge(g, item, present, presentSize);
                        }
                    }
                }
            } else {
                for (int p = 0; p < presentSize; p++) {
                    int item = present[p];
                    if (accepts(idx, ing, item)) {
                        available += addEdge(g, item, present, presentSize);
                    }
                }
            }
            if (!full && available < groupNeed[g]) {
                return false; // quick reject: not even enough without competition
            }
            totalNeed += groupNeed[g];
        }

        int nodes = 2 + groups + items;
        ensureGraph(nodes);
        int src = 0;
        int sink = nodes - 1;
        int itemBase = 1 + groups;
        for (int i = 0; i < nodes; i++) {
            Arrays.fill(cap[i], 0, nodes, 0);
        }
        for (int g = 0; g < groups; g++) {
            cap[src][1 + g] = groupNeed[g];
        }
        for (int e = 0; e < edges; e++) {
            cap[1 + edgeGroup[e]][itemBase + edgeLocal[e]] = Integer.MAX_VALUE;
        }
        for (int l = 0; l < items; l++) {
            cap[itemBase + l][sink] = localCap[l];
        }

        // 3) Edmonds-Karp on the tiny graph
        return maxFlow(src, sink, nodes, totalNeed) >= totalNeed;
    }

    /** Adds the edge group -> item (once per group); returns the capacity it adds to the group. */
    private int addEdge(int g, int item, int[] present, int presentSize) {
        int local = indexOf(localItem, items, item);
        if (local < 0) {
            local = items;
            localItem[items] = item;
            localCap[items] = capacity(item, present, presentSize);
            localSeen[items] = 0;
            items++;
        }
        if (localSeen[local] == seenStamp) {
            return 0;
        }
        localSeen[local] = seenStamp;
        if (edges == edgeGroup.length) {
            edgeGroup = Arrays.copyOf(edgeGroup, edges * 2);
            edgeLocal = Arrays.copyOf(edgeLocal, edges * 2);
        }
        edgeGroup[edges] = g;
        edgeLocal[edges] = local;
        edges++;
        return localCap[local];
    }

    /**
     * The items a craft would take: per slot of the recipe (index order) the item id (or variant id) the exact
     * check assigned to it, -1 for a slot it cannot check (no item list); null if the recipe cannot be crafted.
     * Uncached; meant for the few entries of the visible page (the shown result of a recipe whose result depends
     * on its ingredients).
     */
    public int[] assignment(int recipe) {
        if (!check(recipe)) {
            return null;
        }
        RecipeIndex idx = index;
        int sStart = idx.recipeSlotOffsets[recipe];
        int sEnd = idx.recipeSlotOffsets[recipe + 1];
        int[] out = new int[sEnd - sStart];
        Arrays.fill(out, -1);
        // check() left the residual graph: the flow group -> item is the reverse edge's capacity (no graph when
        // no slot can be checked)
        int groups = lastGroups;
        if (groups == 0) {
            return out;
        }
        int itemBase = 1 + groups;
        for (int s = sStart; s < sEnd; s++) {
            int g = indexOf(groupIng, groups, idx.recipeSlotIng[s]);
            if (g < 0) {
                continue;
            }
            int need = idx.recipeSlotAmount[s];
            for (int l = 0; l < items && need > 0; l++) {
                int flow = cap[itemBase + l][1 + g];
                if (flow > 0) {
                    if (out[s - sStart] < 0) {
                        out[s - sStart] = localItem[l];
                    }
                    int take = Math.min(flow, need);
                    cap[itemBase + l][1 + g] -= take;
                    need -= take;
                }
            }
        }
        return out;
    }

    /**
     * Exact check that ignores the given amounts (e.g. what comes from a storage network):
     * "could this be crafted without them?". Uncached; meant for a single hovered recipe.
     */
    public boolean checkWithout(int recipe, int[] minusCounts) {
        minus = minusCounts;
        try {
            return check(recipe);
        } finally {
            minus = null;
        }
    }

    private int effective(int item) {
        int c = state.counts[item];
        return minus == null || item >= minus.length ? c : c - minus[item];
    }

    /** The ingredient takes the item itself, or, for a variant, its plain item. */
    private boolean accepts(RecipeIndex idx, int ing, int item) {
        if (idx.ingredientContainsItem(ing, item)) {
            return true;
        }
        int base = variantBaseOf(item);
        return base >= 0 && idx.ingredientContainsItem(ing, base);
    }

    /** True if the item ids contain component variants (a water bottle). */
    public boolean hasVariants() {
        return variantBase.length > 0;
    }

    /** The plain item a component variant id belongs to, -1 for any other id. */
    public int variantBaseOf(int item) {
        int v = item - firstVariant;
        return v >= 0 && v < variantBase.length ? variantBase[v] : -1;
    }

    /** Stacks only this node may use: a plain item without the stacks counted as its variants. */
    private int capacity(int item, int[] present, int presentSize) {
        int c = effective(item);
        if (variantBase.length == 0 || item >= firstVariant) {
            return Math.max(0, c);
        }
        for (int p = 0; p < presentSize; p++) {
            if (variantBaseOf(present[p]) == item) {
                c -= effective(present[p]);
            }
        }
        return Math.max(0, c);
    }

    private int maxFlow(int src, int sink, int n, int target) {
        int flow = 0;
        while (flow < target) {
            Arrays.fill(parent, 0, n, -1);
            parent[src] = src;
            int head = 0;
            int tail = 0;
            queue[tail++] = src;
            while (head < tail && parent[sink] < 0) {
                int u = queue[head++];
                int[] row = cap[u];
                for (int v = 0; v < n; v++) {
                    if (parent[v] < 0 && row[v] > 0) {
                        parent[v] = u;
                        queue[tail++] = v;
                    }
                }
            }
            if (parent[sink] < 0) {
                break;
            }
            int bottleneck = Integer.MAX_VALUE;
            for (int v = sink; v != src; v = parent[v]) {
                bottleneck = Math.min(bottleneck, cap[parent[v]][v]);
            }
            for (int v = sink; v != src; v = parent[v]) {
                int u = parent[v];
                if (cap[u][v] != Integer.MAX_VALUE) {
                    cap[u][v] -= bottleneck;
                }
                if (cap[v][u] != Integer.MAX_VALUE) {
                    cap[v][u] += bottleneck;
                }
            }
            flow += bottleneck;
        }
        return flow;
    }

    private void ensureGraph(int nodes) {
        if (cap.length < nodes) {
            int n = Math.max(nodes, cap.length * 2);
            cap = new int[n][n];
            parent = new int[n];
            queue = new int[n];
        }
    }

    private static int indexOf(int[] arr, int size, int v) {
        for (int i = 0; i < size; i++) {
            if (arr[i] == v) {
                return i;
            }
        }
        return -1;
    }
}
