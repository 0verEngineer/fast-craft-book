package org.overengineer.fastcraftbook.index;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the disk cache compares per category: an order-independent 128-bit hash over the
 * category's recipes (each recipe contributes one 64-bit element hash: its name and, where known,
 * its content) plus the recipe count, and per position the recipe's key, used to map cached
 * recipes back to the viewer's current objects.
 *
 * <p>Order-independent because viewers hand some categories over in a different order on every
 * start (hash maps); the index' base order does not depend on the viewer's order anyway
 * ({@link RecipeIndexBuilder#byResult}). Headless.
 */
public final class CategoryHashes {
    private final String[] uids;
    private final long[] a;
    private final long[] b;
    private final int[] counts;
    private final String[][] keys;
    private final boolean[] duplicate;
    /** Time spent hashing each category (diagnostics only). */
    private final long[] nanos;

    private CategoryHashes(String[] uids, long[] a, long[] b, int[] counts, String[][] keys, boolean[] duplicate,
                           long[] nanos) {
        this.uids = uids;
        this.a = a;
        this.b = b;
        this.counts = counts;
        this.keys = keys;
        this.duplicate = duplicate;
        this.nanos = nanos;
    }

    public int size() {
        return uids.length;
    }

    public String uid(int category) {
        return uids[category];
    }

    public long hashA(int category) {
        return a[category];
    }

    public long hashB(int category) {
        return b[category];
    }

    public int count(int category) {
        return counts[category];
    }

    /**
     * The {@code n} categories that took longest to hash, as "uid recipes ms" (diagnostics, one line).
     */
    public String slowest(int n) {
        Integer[] order = new Integer[uids.length];
        for (int c = 0; c < order.length; c++) {
            order[c] = c;
        }
        java.util.Arrays.sort(order, (x, y) -> Long.compare(nanos[y], nanos[x]));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, order.length); i++) {
            int c = order[i];
            sb.append(i == 0 ? "" : ", ").append(uids[c]).append(' ').append(counts[c]).append(" recipes ")
                    .append(String.format(java.util.Locale.ROOT, "%.1f", nanos[c] / 1e6)).append("ms");
        }
        return sb.toString();
    }

    /** Per position the recipe's key (as the index stores it) or null for a recipe without a name. */
    public String[] keys(int category) {
        return keys[category];
    }

    /** True if another category of the same snapshot has the same uid (never taken from the cache). */
    public boolean duplicate(int category) {
        return duplicate[category];
    }

    /** True if the category has the given saved hash. */
    public boolean matches(int category, long hashA, long hashB, int count) {
        return !duplicate[category] && a[category] == hashA && b[category] == hashB && counts[category] == count;
    }

    /** In-game test: makes the category look changed, so the next build reads it again. */
    public void salt(String uid) {
        for (int c = 0; c < uids.length; c++) {
            if (uids[c].equals(uid)) {
                a[c] ^= 0x5DEECE66DL;
            }
        }
    }

    /**
     * Marks a category as read on the client thread (config {@code mainThreadCategories}): the same
     * recipes can give other data there, so the hash differs from a background read's, and adding or
     * removing the category from the option makes only this category read again.
     */
    public void saltClientThread(String uid) {
        for (int c = 0; c < uids.length; c++) {
            if (uids[c].equals(uid)) {
                b[c] ^= 0x2545F4914F6CDD1DL;
            }
        }
    }

    /** Spreads a value's bits (murmur3 finalizer), so that sums of many values stay well distributed. */
    public static long mix(long h) {
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        return h ^ (h >>> 33);
    }

    /** 64-bit hash of a string's characters (FNV-1a, then {@link #mix}). */
    public static long hash(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h = (h ^ s.charAt(i)) * 0x100000001B3L;
        }
        return mix(h ^ s.length());
    }

    /** Collects the hashes of one snapshot, category by category, recipe by recipe. */
    public static final class Builder {
        private final List<String> uids = new ArrayList<>();
        private final List<long[]> sums = new ArrayList<>();
        private final List<String[]> keys = new ArrayList<>();
        private final List<Long> nanos = new ArrayList<>();
        private long started;
        private String[] current;
        private long sumA;
        private long sumB;

        /** Starts a category with {@code count} recipes. */
        public void begin(String uid, int count) {
            uids.add(uid);
            current = new String[count];
            keys.add(current);
            sumA = 0;
            sumB = 0;
            started = System.nanoTime();
        }

        /** One recipe of the current category: its key (or null) and its element hash. */
        public void recipe(int position, String key, long element) {
            current[position] = key;
            sumA += mix(element);
            sumB += mix(element * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
        }

        public void end() {
            end(System.nanoTime() - started);
        }

        /** Ends the category with the time it took (when the caller measured it itself). */
        public void end(long tookNanos) {
            sums.add(new long[]{sumA, sumB});
            nanos.add(tookNanos);
        }

        public CategoryHashes build() {
            int n = uids.size();
            long[] a = new long[n];
            long[] b = new long[n];
            int[] counts = new int[n];
            boolean[] duplicate = new boolean[n];
            long[] took = new long[n];
            Map<String, Integer> seen = new HashMap<>();
            for (int c = 0; c < n; c++) {
                a[c] = sums.get(c)[0];
                b[c] = sums.get(c)[1];
                counts[c] = keys.get(c).length;
                took[c] = nanos.get(c);
                Integer other = seen.putIfAbsent(uids.get(c), c);
                if (other != null) {
                    duplicate[c] = true;
                    duplicate[other] = true;
                }
            }
            return new CategoryHashes(uids.toArray(new String[0]), a, b, counts, keys.toArray(new String[0][]), duplicate,
                    took);
        }
    }
}
