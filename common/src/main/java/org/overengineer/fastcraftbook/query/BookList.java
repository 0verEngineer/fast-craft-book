package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.Arrays;

/**
 * The display list of the book for one station (plan 5.4).
 *
 * <p>Sorting "craftable first" is a partition, not a sort: one pass over the base order with
 * one bitmap test per recipe sorts the entries into the order favorites (one entry per result
 * item), verified craftable, a "second queue" (front entries that failed the exact check, and
 * the middle section of entries craftable via intermediates, split into those and the failed
 * ones), then the rest. Only entries that are actually looked at (the visible page) get the
 * exact check; front entries that fail it move to the second queue before they are ever
 * returned. Nothing here is O(recipes) except the single bitmap pass in {@link #build}.
 *
 * <p>Entries are groups of alternative recipes (same result), stored flat: entry {@code e} has
 * members {@code members[entryStart[e] .. entryStart[e] + entryLen[e])}.
 *
 * <p>Headless; client thread only.
 */
public final class BookList {
    public enum Split {
        /** Every recipe is its own entry. */
        FULL,
        /** Groups by result; craftable members are additionally copied into their own entry in front. */
        SELECTIVE,
        /** Groups by result, never split. */
        OFF
    }

    /** What to list. All bitmaps are over recipe ids except {@link #tabItems} (item ids). */
    public static final class Request {
        public int[] categories = new int[0];
        public long[] fits;
        /**
         * Recipes that can be crafted at this station at all; others are listed but never count as
         * craftable (e.g. 3x3 recipes shown in the 2x2 inventory). Null = all.
         */
        public long[] craftableMask;
        public long[] allowed;
        public long[] search;
        public long[] tabItems;
        public Split split = Split.SELECTIVE;
        public boolean merge;
        public boolean partition = true;
        /**
         * List only entries that pass the exact check (favorites included). Needs
         * {@link #partition}: the whole front half is verified, the back half is never shown.
         */
        public boolean craftableOnly;
        /**
         * With {@link #craftableOnly} and a {@link #sticky} order: entries shown as craftable (directly or via
         * intermediates) while the screen is open stay in place when they stop being craftable, until the
         * sticky order is new (screen reopened, Sort). Without it the filter is applied on every change.
         */
        public boolean keepNotCraftable;
        /**
         * Favorite result items (item ids) in the order they were added. All recipes of such an item
         * that pass the filters form one entry at the top, and are not listed again further down.
         */
        public int[] favoriteItems = new int[0];
        /** List only the favorites (the favorites tab); recipes outside {@link #craftableMask} are left out. */
        public boolean favoritesOnly;
        /** Keeps craftable entries where they were first shown (one per open screen), null = base order. */
        public StickyOrder sticky;
        /** Crafting intermediates at this station, null = off. */
        public IntermediatePlanner intermediates;

        public Request copy() {
            Request r = new Request();
            r.categories = categories;
            r.fits = fits;
            r.craftableMask = craftableMask;
            r.allowed = allowed;
            r.search = search;
            r.tabItems = tabItems;
            r.split = split;
            r.merge = merge;
            r.partition = partition;
            r.craftableOnly = craftableOnly;
            r.keepNotCraftable = keepNotCraftable;
            r.favoriteItems = favoriteItems;
            r.favoritesOnly = favoritesOnly;
            r.sticky = sticky;
            r.intermediates = intermediates;
            return r;
        }
    }

    /**
     * The order in which recipes were first shown as craftable (directly or via intermediates).
     * Crafting one item often makes dozens of recipes craftable at once (planks: sticks, buttons,
     * slabs...); sorted in base order they would be inserted in front of what the player is
     * looking at and push it pages away, and a recipe whose ingredients were used up would drop
     * out of the craftable part and pull everything behind it forward. With this, entries already
     * shown as craftable keep their place in their section (drawn as not craftable once they are
     * not) and new ones are appended to it, until the screen is opened again. Ranks are only given
     * to verified entries, i.e. ones actually looked at.
     */
    public static final class StickyOrder {
        static final byte CRAFTABLE = 1;
        static final byte VIA = 2;
        /** Checked and not craftable (right behind the craftable ones), not kept in craftable only mode. */
        static final byte FAILED = 3;
        private int[] rank = new int[0]; // per recipe, 0 = not shown as craftable yet
        private byte[] section = new byte[0];
        private int[] claimed = new int[0]; // per recipe: build stamp of the entry that took it
        private int stamp;
        private int next = 1;
        // favorite items in the order they were first shown
        private int[] favorites = new int[0];
        private boolean favoritesKnown;
        // favorite items shown in craftable only mode so far (they stay while the screen is open)
        private int[] favoritesShown = new int[0];

        boolean favoriteShown(int item) {
            for (int f : favoritesShown) {
                if (f == item) return true;
            }
            return false;
        }

        void favoriteWasShown(int item) {
            if (!favoriteShown(item)) {
                favoritesShown = Arrays.copyOf(favoritesShown, favoritesShown.length + 1);
                favoritesShown[favoritesShown.length - 1] = item;
            }
        }

        int of(int recipe) {
            return recipe < rank.length ? rank[recipe] : 0;
        }

        void assign(int recipe, int recipeCount, byte sec) {
            if (rank.length < recipeCount) {
                rank = Arrays.copyOf(rank, recipeCount);
                section = Arrays.copyOf(section, recipeCount);
            }
            // FAILED entries are not kept in craftable only mode, so they get checked there again:
            // one that turned craftable moves into its new section from then on
            if (rank[recipe] == 0 || (section[recipe] == FAILED && sec != FAILED)) {
                rank[recipe] = next++;
                section[recipe] = sec;
            }
        }

        boolean isEmpty() {
            return next == 1;
        }

        /**
         * The order of {@code from} (built for {@code oldIndex}) for {@code newIndex}, the index that replaced it with
         * the same viewer and mostly the same recipes: an entry keeps its place, found by its recipe key. Favorite
         * items stay while they are registry items (ids below {@code registryItems}, the same in both indexes);
         * a variant's id means nothing in the new index. Cost: the entries that were shown (ranked), not the recipes;
         * a recipe that did not keep its id is looked up in its category (one map per category with such a recipe).
         */
        public static StickyOrder carryOver(StickyOrder from, RecipeIndex oldIndex, RecipeIndex newIndex, int registryItems) {
            StickyOrder out = new StickyOrder();
            if (!Arrays.equals(oldIndex.categoryUid, newIndex.categoryUid)) {
                return out; // other categories (another viewer, a changed pack): the ids mean nothing
            }
            out.favoritesKnown = from.favoritesKnown;
            out.favorites = keepRegistry(from.favorites, registryItems);
            out.favoritesShown = keepRegistry(from.favoritesShown, registryItems);
            if (from.isEmpty()) {
                return out;
            }
            out.rank = new int[newIndex.recipeCount];
            out.section = new byte[newIndex.recipeCount];
            java.util.Map<Integer, java.util.Map<String, Integer>> byKey = new java.util.HashMap<>();
            int n = Math.min(from.rank.length, oldIndex.recipeCount);
            for (int r = 0; r < n; r++) {
                if (from.rank[r] == 0) {
                    continue;
                }
                String key = oldIndex.recipeKey[r];
                int target = -1;
                if (key != null && r < newIndex.recipeCount && key.equals(newIndex.recipeKey[r])) {
                    target = r;
                } else if (key != null) {
                    int category = oldIndex.recipeCategoryId[r];
                    java.util.Map<String, Integer> keys = byKey.computeIfAbsent(category, c -> {
                        java.util.Map<String, Integer> m = new java.util.HashMap<>();
                        if (c < newIndex.categoryCount()) {
                            for (int nr : newIndex.categoryOrder[c]) {
                                if (newIndex.recipeKey[nr] != null) {
                                    m.put(newIndex.recipeKey[nr], nr);
                                }
                            }
                        }
                        return m;
                    });
                    target = keys.getOrDefault(key, -1);
                }
                if (target >= 0 && out.rank[target] == 0) {
                    out.rank[target] = from.rank[r];
                    out.section[target] = from.section[r];
                }
            }
            out.next = from.next;
            return out;
        }

        private static int[] keepRegistry(int[] items, int registryItems) {
            return Arrays.stream(items).filter(i -> i >= 0 && i < registryItems).toArray();
        }
    }

    public static final int FLAG_FAVORITE = 1;
    public static final int FLAG_FRONT = 2;
    /** Internal: the entry moved into the sticky lists after it was shown as craftable (craftable only, keepNotCraftable). */
    private static final int FLAG_PINNED = 4;

    private final RecipeIndex index;
    private final CraftabilityState state;
    private final ExactMatcher matcher;

    private long[] craftableMask;
    private boolean craftableOnly;
    /**
     * A sticky order and, with craftable only, keepNotCraftable: what was shown as craftable stays where it is
     * on a count change (M32.6: without craftable only too).
     */
    private boolean keepShown;
    private StickyOrder sticky;
    private IntermediatePlanner intermediates;

    // universe (base order of the station, before search) for prefix-reusing search
    private int[] universe = new int[0];

    // entries
    private int[] members = new int[256];
    private int memberCount;
    private int[] entryStart = new int[64];
    private int[] entryLen = new int[64];
    private int[] entryFlags = new int[64];
    private int entryCount;

    // ordered lists of entry ids
    private int[] favoriteAll = new int[0]; // one entry per favorite item, in add order
    private int[] favoriteItemOf = new int[0]; // item of each favoriteAll entry
    private int[] favoriteList = new int[0]; // shown: ordered, in craftable only mode only craftable ones
    private boolean favoritesOnly;
    private int[] front = new int[0];
    private int frontSize;
    private int[] middle = new int[0]; // candidates via intermediates
    private int middleSize;
    private int[] back = new int[0];
    private int backSize;
    // entries shown as craftable / via intermediates earlier while this screen is open, by rank
    private int[] stickyFront = new int[0];
    private int[] stickyVia = new int[0];
    private int[] stickyFailed = new int[0];
    // craftable only without keepNotCraftable: stickyFront / stickyVia are these two, minus what is not craftable now
    private int[] stickyFrontBuilt = new int[0];
    private int[] stickyViaBuilt = new int[0];

    // lazy verification of the front half
    private int[] verified = new int[0];
    private int verifiedSize;
    private int[] demoted = new int[0];
    private int demotedSize;
    private int frontPointer;
    // lazy check of the second queue (front entries that failed, then the middle) via intermediates
    private int[] viaVerified = new int[0];
    private int viaVerifiedSize;
    private int[] viaFailed = new int[0];
    private int viaFailedSize;
    private int secondPointer;
    private long verifiedAtCounts = Long.MIN_VALUE;
    private long builtAtTypes = Long.MIN_VALUE;

    // scratch for grouping
    private int[] groupStamp = new int[0];
    private int[] groupLocal = new int[0];
    private int stamp;

    public BookList(RecipeIndex index, CraftabilityState state, ExactMatcher matcher) {
        this.index = index;
        this.state = state;
        this.matcher = matcher;
    }

    /** Base order of the requested categories before search/tab filters (search universe). */
    public static int[] universe(RecipeIndex index, int[] categories) {
        int total = 0;
        for (int c : categories) {
            total += index.categoryOrder[c].length;
        }
        int[] u = new int[total];
        int n = 0;
        for (int c : categories) {
            int[] order = index.categoryOrder[c];
            System.arraycopy(order, 0, u, n, order.length);
            n += order.length;
        }
        return u;
    }

    /** Rebuilds the list. O(universe) with one bitmap test per recipe. */
    public void build(Request req, int[] universe) {
        this.universe = universe;
        this.craftableMask = req.craftableMask;
        this.craftableOnly = req.craftableOnly && req.partition;
        this.sticky = req.sticky;
        this.keepShown = req.sticky != null && (!craftableOnly || req.keepNotCraftable);
        this.intermediates = req.partition ? req.intermediates : null;
        this.favoritesOnly = req.favoritesOnly;
        builtAtTypes = state.typesVersion();
        memberCount = 0;
        entryCount = 0;
        frontSize = 0;
        middleSize = 0;
        backSize = 0;

        // 1) filter in base order
        int[] pass = new int[universe.length];
        int passSize = 0;
        for (int r : universe) {
            if (accepts(req, r) && (!req.favoritesOnly || req.craftableMask == null || RecipeIndex.bit(req.craftableMask, r))) {
                pass[passSize++] = r;
            }
        }

        // 2) favorites: all recipes of a favorite item in one entry, taken out of the rest
        passSize = extractFavorites(req.favoriteItems, pass, passSize);
        if (req.favoritesOnly) {
            passSize = 0;
        }

        // 3) group and partition
        if (req.split == Split.FULL) {
            for (int i = 0; i < passSize; i++) {
                int r = pass[i];
                boolean cand = req.partition && isCandidate(r);
                place(addEntry(pass, i, 1, cand ? FLAG_FRONT : 0), cand ? FRONT : isViaCandidate(r) ? MIDDLE : BACK);
            }
        } else {
            groupInto(pass, passSize, req);
        }
        stickyFront = new int[0];
        stickyVia = new int[0];
        stickyFailed = new int[0];
        if (sticky != null && !sticky.isEmpty()) {
            extractSticky();
        }
        stickyFrontBuilt = stickyFront;
        stickyViaBuilt = stickyVia;
        verifiedSize = 0; // a new build starts from nothing shown (resetVerification would pin these otherwise)
        viaVerifiedSize = 0;
        resetVerification();
    }

    private int extractFavorites(int[] favoriteItems, int[] pass, int passSize) {
        favoriteAll = new int[0];
        favoriteItemOf = new int[0];
        if (favoriteItems.length == 0) {
            return passSize;
        }
        long[] isFavorite = RecipeIndex.newBitmap(index.itemCount);
        for (int item : favoriteItems) {
            if (item >= 0 && item < index.itemCount) {
                RecipeIndex.setBit(isFavorite, item);
            }
        }
        int[] favRecipes = new int[16];
        int favCount = 0;
        int kept = 0;
        for (int i = 0; i < passSize; i++) {
            int r = pass[i];
            int item = index.recipeResultItem[r];
            if (item >= 0 && item < index.itemCount && RecipeIndex.bit(isFavorite, item)) {
                if (favCount == favRecipes.length) favRecipes = Arrays.copyOf(favRecipes, favCount * 2);
                favRecipes[favCount++] = r;
            } else {
                pass[kept++] = r;
            }
        }
        if (favCount > 0) {
            int[] group = new int[favCount];
            favoriteAll = new int[favoriteItems.length];
            favoriteItemOf = new int[favoriteItems.length];
            int n = 0;
            for (int item : favoriteItems) {
                int len = 0;
                for (int k = 0; k < favCount; k++) {
                    if (index.recipeResultItem[favRecipes[k]] == item) {
                        group[len++] = favRecipes[k];
                    }
                }
                if (len > 0) {
                    favoriteItemOf[n] = item;
                    favoriteAll[n++] = addEntry(group, 0, len, FLAG_FAVORITE);
                }
            }
            favoriteAll = Arrays.copyOf(favoriteAll, n);
            favoriteItemOf = Arrays.copyOf(favoriteItemOf, n);
        }
        return kept;
    }

    /**
     * Favorites in display order: craftable ones (directly or via intermediates) first, then the
     * rest, each in the order they were added. With a {@link StickyOrder} the order of the first
     * time is kept while the screen is open; favorites added meanwhile come last.
     */
    private void orderFavorites() {
        int n = favoriteAll.length;
        int[] shown = new int[n];
        int m = 0;
        boolean[] ok = new boolean[n];
        for (int i = 0; i < n; i++) {
            ok[i] = isEntryCraftable(favoriteAll[i]) || isEntryViaIntermediates(favoriteAll[i]);
        }
        StickyOrder so = sticky;
        if (keepShown) {
            // a favorite that was shown as craftable stays listed (as not craftable) while the screen is open
            for (int i = 0; i < n; i++) {
                if (ok[i]) {
                    so.favoriteWasShown(favoriteItemOf[i]);
                } else if (so.favoriteShown(favoriteItemOf[i])) {
                    ok[i] = true;
                }
            }
        }
        if (so != null && so.favoritesKnown) {
            boolean[] placed = new boolean[n];
            for (int item : so.favorites) {
                for (int i = 0; i < n; i++) {
                    if (!placed[i] && favoriteItemOf[i] == item) {
                        placed[i] = true;
                        if (ok[i] || !craftableOnly) shown[m++] = favoriteAll[i];
                    }
                }
            }
            for (int i = 0; i < n; i++) {
                if (!placed[i]) {
                    so.favorites = Arrays.copyOf(so.favorites, so.favorites.length + 1);
                    so.favorites[so.favorites.length - 1] = favoriteItemOf[i];
                    if (ok[i] || !craftableOnly) shown[m++] = favoriteAll[i];
                }
            }
        } else {
            int[] items = new int[n];
            int k = 0;
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < n; i++) {
                    if (ok[i] == (pass == 0)) {
                        items[k++] = favoriteItemOf[i];
                        if (ok[i] || !craftableOnly) shown[m++] = favoriteAll[i];
                    }
                }
            }
            if (so != null && n > 0) {
                so.favorites = items;
                so.favoritesKnown = true;
            }
        }
        favoriteList = Arrays.copyOf(shown, m);
    }

    /**
     * Takes the entries already shown as craftable (or via intermediates) out of the sections
     * they fall into now and keeps them in their old order in front of their section, craftable
     * or not. A recipe goes to the first entry that has it: the craftable copy of a split group
     * (front) before the full group (back).
     */
    private void extractSticky() {
        StickyOrder so = sticky;
        if (so.claimed.length < so.rank.length) {
            so.claimed = new int[so.rank.length];
            so.stamp = 0;
        }
        if (++so.stamp == Integer.MAX_VALUE) {
            Arrays.fill(so.claimed, 0);
            so.stamp = 1;
        }
        long[] crafted = new long[16];
        long[] via = new long[16];
        long[] failed = new long[16];
        int nc = 0;
        int nv = 0;
        int nf = 0;
        boolean[] taken = new boolean[entryCount];
        for (int sec = 0; sec < 3; sec++) {
            int[] list = sec == 0 ? front : sec == 1 ? middle : back;
            int size = sec == 0 ? frontSize : sec == 1 ? middleSize : backSize;
            for (int i = 0; i < size; i++) {
                int e = list[i];
                int best = 0;
                byte bestSection = 0;
                int s = entryStart[e];
                for (int k = 0; k < entryLen[e]; k++) {
                    int r = members[s + k];
                    int rank = so.of(r);
                    if (rank > 0 && so.claimed[r] != so.stamp && (best == 0 || rank < best)) {
                        best = rank;
                        bestSection = so.section[r];
                    }
                }
                if (best == 0 || (bestSection == StickyOrder.FAILED && craftableOnly)) {
                    continue;
                }
                for (int k = 0; k < entryLen[e]; k++) {
                    int r = members[s + k];
                    if (r < so.claimed.length) {
                        so.claimed[r] = so.stamp;
                    }
                }
                taken[e] = true;
                long key = ((long) best << 32) | e;
                if (bestSection == StickyOrder.CRAFTABLE) {
                    if (nc == crafted.length) crafted = Arrays.copyOf(crafted, nc * 2);
                    crafted[nc++] = key;
                } else if (bestSection == StickyOrder.VIA) {
                    if (nv == via.length) via = Arrays.copyOf(via, nv * 2);
                    via[nv++] = key;
                } else {
                    if (nf == failed.length) failed = Arrays.copyOf(failed, nf * 2);
                    failed[nf++] = key;
                }
            }
        }
        if (nc + nv + nf == 0) {
            return;
        }
        stickyFront = byRank(crafted, nc);
        stickyVia = byRank(via, nv);
        stickyFailed = byRank(failed, nf);
        frontSize = without(front, frontSize, taken);
        middleSize = without(middle, middleSize, taken);
        backSize = without(back, backSize, taken);
    }

    private static int[] byRank(long[] keyed, int n) {
        Arrays.sort(keyed, 0, n);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = (int) keyed[i];
        }
        return out;
    }

    private static int without(int[] list, int size, boolean[] taken) {
        int m = 0;
        for (int i = 0; i < size; i++) {
            if (!taken[list[i]]) {
                list[m++] = list[i];
            }
        }
        return m;
    }

    private void groupInto(int[] pass, int passSize, Request req) {
        int[] groupOf = req.merge ? index.recipeMergeGroup : index.recipeGroup;
        int space = req.merge ? index.mergeGroupCount : index.groupCount();
        if (groupStamp.length < space) {
            groupStamp = new int[space];
            groupLocal = new int[space];
            stamp = 0;
        }
        if (++stamp == Integer.MAX_VALUE) {
            Arrays.fill(groupStamp, 0);
            stamp = 1;
        }
        // counting sort by first appearance
        int[] localCount = new int[passSize + 1];
        int[] localFirst = new int[passSize];
        int groups = 0;
        int[] localOfPass = new int[passSize];
        for (int i = 0; i < passSize; i++) {
            int g = groupOf[pass[i]];
            int local;
            if (groupStamp[g] != stamp) {
                groupStamp[g] = stamp;
                local = groups++;
                groupLocal[g] = local;
                localFirst[local] = i;
            } else {
                local = groupLocal[g];
            }
            localOfPass[i] = local;
            localCount[local + 1]++;
        }
        for (int l = 0; l < groups; l++) {
            localCount[l + 1] += localCount[l];
        }
        int[] sorted = new int[passSize];
        int[] cursor = Arrays.copyOf(localCount, groups);
        for (int i = 0; i < passSize; i++) {
            sorted[cursor[localOfPass[i]]++] = pass[i];
        }
        int[] cand = new int[16];
        int[] all = new int[16];
        for (int l = 0; l < groups; l++) {
            int from = localCount[l];
            int to = localCount[l + 1];
            int len = to - from;
            if (cand.length < len) {
                cand = new int[len];
                all = new int[len];
            }
            int c = 0;
            boolean via = false;
            for (int k = from; k < to; k++) {
                if (req.partition && isCandidate(sorted[k])) {
                    cand[c++] = sorted[k];
                } else if (!via && isViaCandidate(sorted[k])) {
                    via = true;
                }
            }
            if (req.split == Split.OFF || c == 0 || c == len) {
                boolean f = c > 0;
                place(addEntry(sorted, from, len, f ? FLAG_FRONT : 0), f ? FRONT : via ? MIDDLE : BACK);
            } else {
                // SELECTIVE: craftable members copied into their own entry in front, the full group stays
                place(addEntry(cand, 0, c, FLAG_FRONT), FRONT);
                place(addEntry(sorted, from, len, 0), BACK);
            }
        }
    }

    /** True if any recipe of the universe passes the request's filters (craftability ignored). */
    public boolean anyAccepted(Request req, int[] universe) {
        for (int r : universe) {
            if (accepts(req, r)) {
                return true;
            }
        }
        return false;
    }

    /** Bitmap over the result item ids of all recipes passing the request's filters. */
    public long[] acceptedResults(Request req, int[] universe) {
        long[] bits = RecipeIndex.newBitmap(index.itemCount);
        for (int r : universe) {
            int item = index.recipeResultItem[r];
            if (item >= 0 && item < index.itemCount && accepts(req, r)) {
                RecipeIndex.setBit(bits, item);
            }
        }
        return bits;
    }

    private boolean isCandidate(int r) {
        return state.isCandidate(r) && (craftableMask == null || RecipeIndex.bit(craftableMask, r));
    }

    private boolean isViaCandidate(int r) {
        return intermediates != null && intermediates.isCandidate(r)
                && (craftableMask == null || RecipeIndex.bit(craftableMask, r));
    }

    /** Exact: craftable here via intermediates (and not directly), respecting the station's craftable mask. */
    public boolean isRecipeViaIntermediates(int recipe) {
        return intermediates != null && (craftableMask == null || RecipeIndex.bit(craftableMask, recipe))
                && intermediates.canCraft(recipe);
    }

    /** Exact: some member craftable via intermediates. */
    public boolean isEntryViaIntermediates(int entry) {
        if (intermediates == null) {
            return false;
        }
        int s = entryStart[entry];
        for (int k = 0; k < entryLen[entry]; k++) {
            if (isRecipeViaIntermediates(members[s + k])) {
                return true;
            }
        }
        return false;
    }

    /** Exact check of a single recipe, respecting the station's craftable mask. */
    public boolean isRecipeCraftable(int recipe) {
        return (craftableMask == null || RecipeIndex.bit(craftableMask, recipe)) && matcher.canCraft(recipe);
    }

    private boolean accepts(Request req, int r) {
        if (req.fits != null && !RecipeIndex.bit(req.fits, r)) return false;
        if (req.allowed != null && !RecipeIndex.bit(req.allowed, r)) return false;
        if (req.search != null && !RecipeIndex.bit(req.search, r)) return false;
        if (req.tabItems != null) {
            int item = index.recipeResultItem[r];
            if (item < 0 || (item >>> 6) >= req.tabItems.length || !RecipeIndex.bit(req.tabItems, item)) return false;
        }
        return true;
    }

    private int addEntry(int[] src, int from, int len, int flags) {
        if (memberCount + len > members.length) {
            members = Arrays.copyOf(members, Math.max(members.length * 2, memberCount + len));
        }
        System.arraycopy(src, from, members, memberCount, len);
        if (entryCount == entryStart.length) {
            int n = entryCount * 2;
            entryStart = Arrays.copyOf(entryStart, n);
            entryLen = Arrays.copyOf(entryLen, n);
            entryFlags = Arrays.copyOf(entryFlags, n);
        }
        entryStart[entryCount] = memberCount;
        entryLen[entryCount] = len;
        entryFlags[entryCount] = flags;
        memberCount += len;
        return entryCount++;
    }

    private static final int BACK = 0;
    private static final int FRONT = 1;
    private static final int MIDDLE = 2;

    private void place(int entry, int section) {
        if (section == FRONT) {
            if (frontSize == front.length) front = Arrays.copyOf(front, Math.max(64, frontSize * 2));
            front[frontSize++] = entry;
        } else if (section == MIDDLE) {
            if (middleSize == middle.length) middle = Arrays.copyOf(middle, Math.max(64, middleSize * 2));
            middle[middleSize++] = entry;
        } else {
            if (backSize == back.length) back = Arrays.copyOf(back, Math.max(64, backSize * 2));
            back[backSize++] = entry;
        }
    }

    /** Lowest sticky rank of an entry's recipes (0 = none was shown yet). */
    private int rankOf(int entry) {
        int best = 0;
        int s = entryStart[entry];
        for (int k = 0; k < entryLen[entry]; k++) {
            int r = sticky.of(members[s + k]);
            if (r > 0 && (best == 0 || r < best)) {
                best = r;
            }
        }
        return best;
    }

    /**
     * Craftable only with keepNotCraftable, the inventory counts changed: the entries verified so far (all of
     * them shown) move into the sticky lists, merged with the ones already there by rank, so they stay where they
     * are when they are not craftable any more and the verification starts over for the others (newly craftable
     * entries are appended, like a rebuild does). O(shown entries), no rebuild.
     */
    private void pinShown() {
        stickyFront = pinned(stickyFront, verified, verifiedSize);
        stickyVia = pinned(stickyVia, viaVerified, viaVerifiedSize);
        if (!craftableOnly) {
            // the rest of the list is shown too: the pinned entries must not be listed a second time
            boolean[] taken = new boolean[entryCount];
            for (int i = 0; i < verifiedSize; i++) taken[verified[i]] = true;
            for (int i = 0; i < viaVerifiedSize; i++) taken[viaVerified[i]] = true;
            frontSize = without(front, frontSize, taken);
            middleSize = without(middle, middleSize, taken);
        }
    }

    private int[] pinned(int[] sticky, int[] shown, int shownSize) {
        if (shownSize == 0) {
            return sticky;
        }
        long[] keyed = new long[sticky.length + shownSize];
        int n = 0;
        for (int e : sticky) {
            keyed[n++] = ((long) rankOf(e) << 32) | e;
        }
        for (int i = 0; i < shownSize; i++) {
            int e = shown[i];
            entryFlags[e] |= FLAG_PINNED;
            keyed[n++] = ((long) rankOf(e) << 32) | e;
        }
        return byRank(keyed, n);
    }

    private int[] craftableOrVia(int[] entries) {
        int[] out = new int[entries.length];
        int n = 0;
        for (int e : entries) {
            if (isEntryCraftable(e) || isEntryViaIntermediates(e)) {
                out[n++] = e;
            }
        }
        return n == out.length ? out : Arrays.copyOf(out, n);
    }

    private void resetVerification() {
        if (craftableOnly && !keepShown) {
            // the entries kept in their order only stay while they are craftable
            stickyFront = craftableOrVia(stickyFrontBuilt);
            stickyVia = craftableOrVia(stickyViaBuilt);
        }
        if (keepShown && (verifiedSize > 0 || viaVerifiedSize > 0)) {
            pinShown();
        }
        verifiedAtCounts = state.countsVersion();
        if (verified.length < frontSize) {
            verified = new int[frontSize];
            demoted = new int[frontSize];
        }
        verifiedSize = 0;
        demotedSize = 0;
        frontPointer = 0;
        int second = frontSize + middleSize;
        if (viaVerified.length < second) {
            viaVerified = new int[second];
            viaFailed = new int[second];
        }
        viaVerifiedSize = 0;
        viaFailedSize = 0;
        secondPointer = 0;
        orderFavorites(); // few entries: checked right away
        if (!craftableOnly) {
            return;
        }
        // craftable only: the size must be exact, so verify the whole front half and the second
        // queue now. Bounded by the candidates, which is what paging to the end verifies anyway.
        verifyUpTo(frontSize);
        verifySecondUpTo(second);
    }

    /** Second queue: front entries that failed the exact check, then the middle. */
    private int secondEntry(int k) {
        return k < demotedSize ? demoted[k] : middle[k - demotedSize];
    }

    private void verifySecondUpTo(int count) {
        verifyUpTo(frontSize); // the second queue starts after the whole front
        int total = demotedSize + middleSize;
        while (viaVerifiedSize < count && secondPointer < total) {
            int e = secondEntry(secondPointer++);
            if ((entryFlags[e] & FLAG_PINNED) != 0) {
                continue; // already listed in the sticky part
            }
            if (isEntryViaIntermediates(e)) {
                viaVerified[viaVerifiedSize++] = e;
                rank(e, StickyOrder.VIA);
            } else {
                viaFailed[viaFailedSize++] = e;
                if (!craftableOnly) {
                    rank(e, StickyOrder.FAILED);
                }
            }
        }
    }

    private void verifyUpTo(int count) {
        while (verifiedSize < count && frontPointer < frontSize) {
            int e = front[frontPointer++];
            if ((entryFlags[e] & FLAG_PINNED) != 0) {
                continue; // already listed in the sticky part
            }
            if (isEntryCraftable(e)) {
                verified[verifiedSize++] = e;
                rank(e, StickyOrder.CRAFTABLE);
            } else {
                demoted[demotedSize++] = e;
                if (intermediates == null && !craftableOnly) {
                    rank(e, StickyOrder.FAILED); // with intermediates the second queue decides
                }
            }
        }
    }

    private void rank(int entry, byte section) {
        if (sticky != null) {
            int s = entryStart[entry];
            for (int k = 0; k < entryLen[entry]; k++) {
                sticky.assign(members[s + k], index.recipeCount, section);
            }
        }
    }

    private void sync() {
        if (verifiedAtCounts != state.countsVersion()) {
            resetVerification();
        }
    }

    /** True if the item types changed since the last build (the caller should rebuild). */
    public boolean isStale() {
        return builtAtTypes != state.typesVersion();
    }

    public int size() {
        if (favoritesOnly || craftableOnly) {
            sync();
        }
        if (favoritesOnly) {
            return favoriteList.length;
        }
        if (craftableOnly) {
            return favoriteList.length + stickyFront.length + verifiedSize + stickyVia.length + viaVerifiedSize;
        }
        return favoriteList.length + stickyFront.length + frontSize + stickyVia.length + stickyFailed.length + middleSize
                + backSize;
    }

    /** Number of favorite entries at the top of the list (all of it in favorites only mode). */
    public int favoriteCount() {
        sync();
        return favoriteList.length;
    }

    public int[] universe() {
        return universe;
    }

    /** Returns the entry at display position i, verifying the front half up to i on demand. */
    public int entryAt(int i) {
        sync();
        if (i < favoriteList.length) {
            return favoriteList[i];
        }
        i -= favoriteList.length;
        if (i < stickyFront.length) {
            return stickyFront[i];
        }
        i -= stickyFront.length;
        verifyUpTo(i + 1);
        if (i < verifiedSize) {
            return verified[i];
        }
        i -= verifiedSize;
        int remainingFront = frontSize - frontPointer;
        if (i < remainingFront) {
            return front[frontPointer + i]; // only reachable while verification is incomplete
        }
        i -= remainingFront;
        if (i < stickyVia.length) {
            return stickyVia[i];
        }
        i -= stickyVia.length;
        // second queue: craftable via intermediates first, then what failed
        if (intermediates == null) {
            if (i < stickyFailed.length) {
                return stickyFailed[i];
            }
            i -= stickyFailed.length;
            if (i < demotedSize) {
                return demoted[i];
            }
            i -= demotedSize;
            if (i < middleSize) {
                return middle[i];
            }
            return back[i - middleSize];
        }
        verifySecondUpTo(i + 1);
        if (i < viaVerifiedSize) {
            return viaVerified[i];
        }
        i -= viaVerifiedSize;
        int remainingSecond = demotedSize + middleSize - secondPointer;
        if (i < remainingSecond) {
            return secondEntry(secondPointer + i);
        }
        i -= remainingSecond;
        if (i < stickyFailed.length) {
            return stickyFailed[i]; // the second queue is fully checked here, viaVerified is final
        }
        i -= stickyFailed.length;
        if (i < viaFailedSize) {
            return viaFailed[i];
        }
        i -= viaFailedSize;
        return back[i];
    }

    /** Exact check of an entry: any member craftable. */
    public boolean isEntryCraftable(int entry) {
        int s = entryStart[entry];
        for (int k = 0; k < entryLen[entry]; k++) {
            if (isRecipeCraftable(members[s + k])) {
                return true;
            }
        }
        return false;
    }

    public int entryLength(int entry) {
        return entryLen[entry];
    }

    public int member(int entry, int k) {
        return members[entryStart[entry] + k];
    }

    public int flags(int entry) {
        return entryFlags[entry];
    }
}
