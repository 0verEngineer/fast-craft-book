package org.overengineer.fastcraftbook.index;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Deduplicates ingredients by their resolved, sorted item-id set.
 *
 * <p>{@code Ingredient.equals()} is not reliable for custom NeoForge ingredients, so identity is
 * defined purely by "which items satisfy this slot". Two ingredients with the same item set
 * collapse to the same id, which is what makes the inverted index small.
 *
 * <p>Ingredients that cannot be reduced reliably to item ids are interned separately as
 * "always satisfied" (see {@link RecipeIndex#ingAlwaysSat}). They keep their (possibly empty)
 * item list for the exact check but never take part in the cascade.
 *
 * <p>Not thread-safe; used by a single builder thread.
 */
public final class IngredientInterner {
    private final Map<Key, Integer> exact = new HashMap<>();
    private final Map<Key, Integer> alwaysSat = new HashMap<>();
    private final List<int[]> items = new ArrayList<>();
    private final List<Boolean> always = new ArrayList<>();

    /**
     * @param itemIds   item ids accepted by the slot, any order, may contain duplicates
     * @param alwaysSat true if the item list is not a reliable description of the ingredient
     * @return interned ingredient id
     */
    public int intern(int[] itemIds, boolean alwaysSat) {
        int[] normalized = normalize(itemIds);
        // An empty item list may be a dynamic mod ingredient: never treat it as unsatisfiable.
        boolean sat = alwaysSat || normalized.length == 0;
        Map<Key, Integer> map = sat ? this.alwaysSat : this.exact;
        Key key = new Key(normalized);
        Integer existing = map.get(key);
        if (existing != null) {
            return existing;
        }
        int id = items.size();
        items.add(normalized);
        always.add(sat);
        map.put(key, id);
        return id;
    }

    public int size() {
        return items.size();
    }

    int[] itemsOf(int ingredient) {
        return items.get(ingredient);
    }

    boolean isAlwaysSat(int ingredient) {
        return always.get(ingredient);
    }

    static int[] normalize(int[] itemIds) {
        if (itemIds == null || itemIds.length == 0) {
            return new int[0];
        }
        int[] copy = itemIds.clone();
        Arrays.sort(copy);
        int n = 0;
        for (int i = 0; i < copy.length; i++) {
            if (copy[i] < 0) {
                continue;
            }
            if (n == 0 || copy[n - 1] != copy[i]) {
                copy[n++] = copy[i];
            }
        }
        return n == copy.length ? copy : Arrays.copyOf(copy, n);
    }

    private record Key(int[] ids, int hash) {
        Key(int[] ids) {
            this(ids, Arrays.hashCode(ids));
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.hash == hash && Arrays.equals(k.ids, ids);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
