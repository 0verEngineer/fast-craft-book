package org.overengineer.fastcraftbook.testutil;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.index.RecipeIndexBuilder;
import org.overengineer.fastcraftbook.index.RecipeInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Generates a synthetic recipe universe resembling a large modpack: a few "hot" tag
 * ingredients (planks, ingots), a long tail of single-item ingredients, 1-9 slots per recipe,
 * occasional unresolvable ingredients and multi-count slots.
 */
public final class SyntheticRecipes {
    public final int itemCount;
    final List<int[][]> slots = new ArrayList<>();
    final List<int[]> amounts = new ArrayList<>();
    final List<boolean[]> always = new ArrayList<>();
    public final RecipeIndex index;

    public SyntheticRecipes(long seed, int recipes, int itemCount) {
        this.itemCount = itemCount;
        Random rnd = new Random(seed);
        int tagCount = Math.max(4, itemCount / 50);
        int[][] tags = new int[tagCount][];
        for (int t = 0; t < tagCount; t++) {
            int size = t < 3 ? 40 + rnd.nextInt(200) : 2 + rnd.nextInt(10);
            tags[t] = new int[size];
            for (int i = 0; i < size; i++) {
                tags[t][i] = rnd.nextInt(itemCount);
            }
        }
        RecipeIndexBuilder b = new RecipeIndexBuilder();
        int[] cats = {b.category("crafting"), b.category("smelting"), b.category("machine")};
        for (int r = 0; r < recipes; r++) {
            int cat = cats[rnd.nextInt(cats.length)];
            int n = cat == cats[1] ? 1 : 1 + rnd.nextInt(9);
            int[][] s = new int[n][];
            int[] a = new int[n];
            boolean[] al = new boolean[n];
            for (int k = 0; k < n; k++) {
                double roll = rnd.nextDouble();
                if (roll < 0.01) {
                    s[k] = null; // unresolvable
                } else if (roll < 0.35) {
                    // hot tags get picked a lot (skewed)
                    int t = rnd.nextDouble() < 0.6 ? rnd.nextInt(3) : rnd.nextInt(tagCount);
                    s[k] = tags[t];
                } else {
                    s[k] = new int[]{skewedItem(rnd, itemCount)};
                }
                a[k] = rnd.nextDouble() < 0.1 ? 1 + rnd.nextInt(4) : 1;
                al[k] = rnd.nextDouble() < 0.005; // custom ingredient
            }
            slots.add(s);
            amounts.add(a);
            always.add(al);
            b.add(new RecipeInput(cat, s, al, a, rnd.nextInt(itemCount), 1, r, "recipe " + r, "mod" + (r % 7),
                    "k" + r, null, n <= 4, true, false));
        }
        index = b.build(itemCount);
    }

    private static int skewedItem(Random rnd, int itemCount) {
        // power-law-ish: low ids are popular
        double x = rnd.nextDouble();
        return (int) (Math.pow(x, 3) * itemCount);
    }

    /** Brute-force candidate test: every reliable ingredient has some present item. */
    public boolean bruteCandidate(int r, int[] counts) {
        int[][] s = slots.get(r);
        boolean[] al = always.get(r);
        for (int k = 0; k < s.length; k++) {
            if (s[k] == null || s[k].length == 0 || al[k]) {
                continue;
            }
            boolean any = false;
            for (int item : s[k]) {
                if (counts[item] > 0) {
                    any = true;
                    break;
                }
            }
            if (!any) {
                return false;
            }
        }
        return true;
    }

    /** Brute-force exact test by backtracking over slot units. */
    public boolean bruteExact(int r, int[] counts) {
        int[][] s = slots.get(r);
        int[] a = amounts.get(r);
        int[] remaining = counts.clone();
        return assign(s, a, 0, a.length > 0 ? a[0] : 0, remaining);
    }

    private boolean assign(int[][] s, int[] a, int slot, int left, int[] remaining) {
        if (slot == s.length) {
            return true;
        }
        if (s[slot] == null || s[slot].length == 0 || left == 0) {
            int next = slot + 1;
            return assign(s, a, next, next < a.length ? a[next] : 0, remaining);
        }
        // distinct items of this slot
        int[] options = java.util.Arrays.stream(s[slot]).distinct().toArray();
        for (int item : options) {
            if (remaining[item] > 0) {
                remaining[item]--;
                boolean ok = assign(s, a, slot, left - 1, remaining);
                remaining[item]++;
                if (ok) {
                    return true;
                }
            }
        }
        return false;
    }
}
