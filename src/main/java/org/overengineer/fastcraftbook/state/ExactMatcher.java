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

    public ExactMatcher(CraftabilityState state) {
        this.state = state;
        this.index = state.index;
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

    /** Uncached exact check, ignoring the candidate bitmap. */
    public boolean check(int recipe) {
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
            groupNeed[g] += idx.recipeSlotAmount[s];
        }
        if (groups == 0) {
            return true;
        }

        // 2) narrow to present items; collect the local item set
        int presentSize = state.presentSize;
        int[] present = state.present;
        int items = 0;
        int nodes = 2 + groups + presentSize;
        ensureGraph(nodes);
        int src = 0;
        int sink = nodes - 1;
        int itemBase = 1 + groups;
        for (int i = 0; i < nodes; i++) {
            Arrays.fill(cap[i], 0, nodes, 0);
        }
        if (localItem.length < presentSize) {
            localItem = new int[presentSize];
        }
        int totalNeed = 0;
        for (int g = 0; g < groups; g++) {
            int ing = groupIng[g];
            int available = 0;
            for (int p = 0; p < presentSize; p++) {
                int item = present[p];
                if (idx.ingredientContainsItem(ing, item)) {
                    int local = indexOf(localItem, items, item);
                    if (local < 0) {
                        local = items;
                        localItem[items++] = item;
                    }
                    cap[1 + g][itemBase + local] = Integer.MAX_VALUE;
                    available += state.counts[item];
                }
            }
            if (available < groupNeed[g]) {
                return false; // quick reject: not even enough without competition
            }
            cap[src][1 + g] = groupNeed[g];
            totalNeed += groupNeed[g];
        }
        for (int l = 0; l < items; l++) {
            cap[itemBase + l][sink] = state.counts[localItem[l]];
        }

        // 3) Edmonds-Karp on the tiny graph
        // sink is at nodes-1; item nodes beyond 'items' stay unused (zero capacity)
        return maxFlow(src, sink, nodes, totalNeed) >= totalNeed;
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
