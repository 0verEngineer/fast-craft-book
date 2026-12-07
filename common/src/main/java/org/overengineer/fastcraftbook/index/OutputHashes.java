package org.overengineer.fastcraftbook.index;

/**
 * Per category of a snapshot, the order-independent 128-bit sum over the {@link OutputHash} elements of its
 * recipes, filled while the categories are read (and, for categories taken from the disk cache, from the file).
 * One writer per category at a time (the build reads the categories one after another). Headless.
 */
public final class OutputHashes {
    private final long[] a;
    private final long[] b;
    private final int[] counts;
    private final boolean[] set;
    /** Categories whose hash was taken as it is (from the file): the count is already in it. */
    private final boolean[] stored;

    public OutputHashes(int categories) {
        a = new long[categories];
        b = new long[categories];
        counts = new int[categories];
        set = new boolean[categories];
        stored = new boolean[categories];
    }

    public int size() {
        return a.length;
    }

    /** One recipe of {@code category} (read, or left out). */
    public void add(int category, long element) {
        a[category] += CategoryHashes.mix(element);
        b[category] += CategoryHashes.mix(element * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
        counts[category]++;
        set[category] = true;
    }

    /** Marks a category as read completely (also one without recipes). */
    public void done(int category) {
        set[category] = true;
    }

    /** Takes a stored hash (a category from the file); (0, 0) means the file had none. */
    public void put(int category, long hashA, long hashB) {
        if (hashA == 0 && hashB == 0) {
            return;
        }
        a[category] = hashA;
        b[category] = hashB;
        set[category] = true;
        stored[category] = true;
    }

    /** True if the category has a hash (it was read or taken from the file with one). */
    public boolean has(int category) {
        return set[category];
    }

    /** First half of the hash; the recipe count is mixed in, so a category that lost a recipe differs. */
    public long hashA(int category) {
        return stored[category] ? a[category] : a[category] ^ CategoryHashes.mix(counts[category] + 0x51ED27L);
    }

    public long hashB(int category) {
        return b[category];
    }

    /** True if the category of this object has exactly the given hash. */
    public boolean matches(int category, long hashA, long hashB) {
        return set[category] && hashA(category) == hashA && hashB(category) == hashB;
    }
}
