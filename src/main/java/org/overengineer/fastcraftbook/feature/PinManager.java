package org.overengineer.fastcraftbook.feature;

import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Pinned recipes (plan 7.3). Persisted by stable recipe key (category uid + registry name) in
 * {@link PersistentState}, so pins survive sessions and index rebuilds.
 *
 * <p>JEI's {@code IBookmarkManager} was evaluated: it can add/remove/contains recipe bookmarks
 * but cannot enumerate them, so it cannot be the source of the pinned section; mirroring into
 * it would only clutter JEI's bookmark bar. Recipes without a stable key can be pinned for the
 * current session only.
 */
public final class PinManager {
    private static RecipeIndex resolvedFor;
    private static int[] resolved = new int[0];
    private static final Set<Integer> sessionPins = new HashSet<>();
    private static long version;

    private PinManager() {
    }

    public static boolean isPinned(RecipeIndex idx, int recipe) {
        for (int r : pinned(idx)) {
            if (r == recipe) {
                return true;
            }
        }
        return false;
    }

    public static void toggle(RecipeIndex idx, int recipe) {
        String key = idx.recipeKey[recipe];
        Set<String> pins = PersistentState.get().pins;
        if (key != null) {
            if (!pins.remove(key)) {
                pins.add(key);
            }
            PersistentState.save();
        } else if (!sessionPins.remove(recipe)) {
            sessionPins.add(recipe);
        }
        resolvedFor = null;
        version++;
    }

    /** Changes whenever the pin set changes. */
    public static long version() {
        return version;
    }

    /** Pinned recipe ids in pin order. Resolution is O(recipes) once per index and pin change. */
    public static int[] pinned(RecipeIndex idx) {
        if (resolvedFor == idx) {
            return resolved;
        }
        Set<String> pins = PersistentState.get().pins;
        int[] out = new int[pins.size() + sessionPins.size()];
        int n = 0;
        if (!pins.isEmpty()) {
            java.util.Map<String, Integer> found = new java.util.HashMap<>();
            for (int r = 0; r < idx.recipeCount; r++) {
                String k = idx.recipeKey[r];
                if (k != null && pins.contains(k)) {
                    found.putIfAbsent(k, r);
                }
            }
            for (String k : pins) {
                Integer r = found.get(k);
                if (r != null) {
                    out[n++] = r;
                }
            }
        }
        for (int r : sessionPins) {
            if (r < idx.recipeCount) {
                out[n++] = r;
            }
        }
        resolved = Arrays.copyOf(out, n);
        resolvedFor = idx;
        return resolved;
    }

    /** Session pins refer to recipe ids of one index; drop them when the index changes. */
    public static void onIndexChanged() {
        sessionPins.clear();
        resolvedFor = null;
        version++;
    }
}
