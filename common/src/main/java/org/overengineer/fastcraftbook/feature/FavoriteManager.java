package org.overengineer.fastcraftbook.feature;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Favorites, per result item: every recipe of a favorite item counts as favorite and the book
 * lists them as one entry at the top. Stored as item ids ("minecraft:stick") in the order they were
 * added, in {@link PersistentState} under {@code pins}, so they survive sessions and index
 * rebuilds.
 *
 * <p>The book had pins per recipe before ("category|recipe id" in the same set). Such an entry is
 * replaced by its recipe's result item the first time an index that has the recipe is there, so
 * existing pins become favorites of their item. JEI's bookmarks cannot be enumerated and are not
 * used (see the CHANGELOG of 0.1.0).
 */
public final class FavoriteManager {
    private static RecipeIndex resolvedFor;
    private static int[] resolved = new int[0];
    private static long version;

    private FavoriteManager() {
    }

    /** Changes whenever the set of favorites changes. */
    public static long version() {
        return version;
    }

    public static boolean isFavorite(RecipeIndex idx, int recipe) {
        int item = idx.recipeResultItem[recipe];
        if (item < 0) {
            return false;
        }
        for (int f : favoriteItems(idx)) {
            if (f == item) {
                return true;
            }
        }
        return false;
    }

    /** Adds or removes the result item of a recipe. */
    public static void toggle(RecipeIndex idx, int recipe) {
        int item = idx.recipeResultItem[recipe];
        if (item < 0) {
            return;
        }
        favoriteItems(idx); // old recipe pins converted first
        String key = BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(item)).toString();
        Set<String> favorites = PersistentState.get().pins;
        if (!favorites.remove(key)) {
            favorites.add(key);
        }
        PersistentState.save();
        resolvedFor = null;
        version++;
    }

    /** Favorite item ids in the order they were added. O(recipes) once per index if old pins need converting. */
    public static int[] favoriteItems(RecipeIndex idx) {
        if (resolvedFor == idx) {
            return resolved;
        }
        Set<String> favorites = PersistentState.get().pins;
        convertPins(idx, favorites);
        int[] out = new int[favorites.size()];
        int n = 0;
        for (String key : favorites) {
            ResourceLocation id = key.indexOf('|') >= 0 ? null : ResourceLocation.tryParse(key);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                int item = BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(id));
                if (item >= 0 && Arrays.stream(out, 0, n).noneMatch(x -> x == item)) {
                    out[n++] = item;
                }
            }
        }
        resolved = Arrays.copyOf(out, n);
        resolvedFor = idx;
        return resolved;
    }

    /** Replaces recipe keys of old pins by their result item, keeping the order. */
    private static void convertPins(RecipeIndex idx, Set<String> favorites) {
        List<String> old = new ArrayList<>();
        for (String key : favorites) {
            if (key.indexOf('|') >= 0) {
                old.add(key);
            }
        }
        if (old.isEmpty()) {
            return;
        }
        Map<String, Integer> found = new HashMap<>();
        Set<String> wanted = new java.util.HashSet<>(old);
        for (int r = 0; r < idx.recipeCount; r++) {
            String k = idx.recipeKey[r];
            if (k != null && wanted.contains(k)) {
                found.putIfAbsent(k, r);
            }
        }
        if (found.isEmpty()) {
            return; // recipes of a mod that is gone: keep the keys, a later index may have them
        }
        Set<String> converted = new LinkedHashSet<>();
        for (String key : favorites) {
            Integer r = found.get(key);
            if (r == null) {
                converted.add(key);
            } else if (idx.recipeResultItem[r] >= 0) {
                converted.add(BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(idx.recipeResultItem[r])).toString());
            }
        }
        favorites.clear();
        favorites.addAll(converted);
        PersistentState.save();
    }

    public static void onIndexChanged() {
        resolvedFor = null;
        version++;
    }
}
