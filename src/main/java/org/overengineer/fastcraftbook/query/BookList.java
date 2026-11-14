package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.state.CraftabilityState;
import org.overengineer.fastcraftbook.state.ExactMatcher;

import java.util.Arrays;

/**
 * The display list of the book for one station (plan 5.4).
 *
 * <p>Sorting "craftable first" is a partition, not a sort: one pass over the base order with
 * one bitmap test per recipe puts candidate entries into the front half and everything else
 * into the back half. Only entries that are actually looked at (the visible page) get the exact
 * check; front entries that fail it are demoted to the start of the back half before they are
 * ever returned. Nothing here is O(recipes) except the single bitmap pass in {@link #build}.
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
         * List only entries that pass the exact check (pinned ones included). Needs
         * {@link #partition}: the whole front half is verified, the back half is never shown.
         */
        public boolean craftableOnly;
        public int[] pinned = new int[0];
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
            r.pinned = pinned;
            r.sticky = sticky;
            r.intermediates = intermediates;
            return r;
        }
    }

    /**
     * The order in which recipes were first shown as craftable. Crafting one item often makes
     * dozens of recipes craftable at once (planks: sticks, buttons, slabs...); sorted in base
     * order they would be inserted in front of what the player is looking at and push it pages
     * away. With this, entries already shown keep their order and new ones are appended to the
     * craftable section. Ranks are only given to verified entries, i.e. ones actually looked at.
     */
    public static final class StickyOrder {
        private int[] rank = new int[0]; // per recipe, 0 = not shown as craftable yet
        private int next = 1;

        int of(int recipe) {
            return recipe < rank.length ? rank[recipe] : 0;
        }

        void assign(int recipe, int recipeCount) {
            if (rank.length < recipeCount) {
                rank = Arrays.copyOf(rank, recipeCount);
            }
            if (rank[recipe] == 0) {
                rank[recipe] = next++;
            }
        }
    }

    public static final int FLAG_PINNED = 1;
    public static final int FLAG_FRONT = 2;

    private final RecipeIndex index;
    private final CraftabilityState state;
    private final ExactMatcher matcher;

    private long[] craftableMask;
    private boolean craftableOnly;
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
    private int[] pinnedAll = new int[0];
    private int[] pinnedList = new int[0]; // shown: all pinned, or only craftable ones
    private int[] front = new int[0];
    private int frontSize;
    private int[] middle = new int[0]; // candidates via intermediates
    private int middleSize;
    private int[] back = new int[0];
    private int backSize;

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
        this.intermediates = req.partition ? req.intermediates : null;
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
            if (accepts(req, r)) {
                pass[passSize++] = r;
            }
        }

        // 2) pinned entries
        pinnedAll = new int[req.pinned.length];
        int pinnedSize = 0;
        for (int r : req.pinned) {
            if (r >= 0 && r < index.recipeCount && inCategories(req.categories, index.recipeCategoryId[r])
                    && (req.fits == null || RecipeIndex.bit(req.fits, r))) {
                pinnedAll[pinnedSize++] = addEntry(new int[]{r}, 0, 1, FLAG_PINNED);
            }
        }
        pinnedAll = Arrays.copyOf(pinnedAll, pinnedSize);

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
        if (sticky != null) {
            applySticky();
        }
        resetVerification();
    }

    /** Front half: entries already shown as craftable first (by rank), then the rest in base order. */
    private void applySticky() {
        long[] ranked = new long[frontSize];
        int n = 0;
        for (int i = 0; i < frontSize; i++) {
            int r = entryRank(front[i]);
            if (r > 0) {
                ranked[n++] = ((long) r << 32) | i;
            }
        }
        if (n == 0) {
            return;
        }
        Arrays.sort(ranked, 0, n);
        int[] out = new int[front.length];
        boolean[] taken = new boolean[frontSize];
        for (int k = 0; k < n; k++) {
            int i = (int) ranked[k];
            out[k] = front[i];
            taken[i] = true;
        }
        int m = n;
        for (int i = 0; i < frontSize; i++) {
            if (!taken[i]) {
                out[m++] = front[i];
            }
        }
        front = out;
    }

    private int entryRank(int entry) {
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

    private static boolean inCategories(int[] cats, int c) {
        for (int x : cats) {
            if (x == c) return true;
        }
        return false;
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

    private void resetVerification() {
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
        if (!craftableOnly) {
            pinnedList = pinnedAll;
            return;
        }
        // craftable only: the size must be exact, so verify the whole front half and the second
        // queue now. Bounded by the candidates, which is what paging to the end verifies anyway.
        verifyUpTo(frontSize);
        verifySecondUpTo(second);
        int n = 0;
        int[] shown = new int[pinnedAll.length];
        for (int e : pinnedAll) {
            if (isEntryCraftable(e) || isEntryViaIntermediates(e)) {
                shown[n++] = e;
            }
        }
        pinnedList = Arrays.copyOf(shown, n);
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
            if (isEntryViaIntermediates(e)) {
                viaVerified[viaVerifiedSize++] = e;
            } else {
                viaFailed[viaFailedSize++] = e;
            }
        }
    }

    private void verifyUpTo(int count) {
        while (verifiedSize < count && frontPointer < frontSize) {
            int e = front[frontPointer++];
            if (isEntryCraftable(e)) {
                verified[verifiedSize++] = e;
                if (sticky != null) {
                    int s = entryStart[e];
                    for (int k = 0; k < entryLen[e]; k++) {
                        sticky.assign(members[s + k], index.recipeCount);
                    }
                }
            } else {
                demoted[demotedSize++] = e;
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
        if (craftableOnly) {
            sync();
            return pinnedList.length + verifiedSize + viaVerifiedSize;
        }
        return pinnedList.length + frontSize + middleSize + backSize;
    }

    public int[] universe() {
        return universe;
    }

    /** Returns the entry at display position i, verifying the front half up to i on demand. */
    public int entryAt(int i) {
        sync();
        if (i < pinnedList.length) {
            return pinnedList[i];
        }
        i -= pinnedList.length;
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
        // second queue: craftable via intermediates first, then what failed
        if (intermediates == null) {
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

    public int[] membersOf(int entry) {
        return Arrays.copyOfRange(members, entryStart[entry], entryStart[entry] + entryLen[entry]);
    }

    /** Number of entries that passed the exact check so far (diagnostics). */
    public int verifiedCount() {
        return verifiedSize;
    }

    public int frontSize() {
        return frontSize;
    }
}
