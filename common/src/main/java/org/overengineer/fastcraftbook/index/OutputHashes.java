package org.overengineer.fastcraftbook.index;

/**
 * Per category of a snapshot, the order-independent 128-bit sum over the {@link OutputHash} elements of its
 * recipes, filled while the categories are read (and, for categories taken from the disk cache, from the file).
 * One writer per category at a time (the build reads the categories one after another). Headless.
 */
public final class OutputHashes {
    /**
     * A category that the check found different this many times is volatile: its recipes change from session to session
     * (generated examples with random enchantments or camo, ATM10: crafting, anvil, 41 of 646 categories) and are not
     * checked any more, or every login would replace the index. Cleared by a fresh read of the category.
     */
    public static final int VOLATILE_STRIKES = 2;

    private final long[] a;
    private final long[] b;
    private final int[] counts;
    private final boolean[] set;
    /** Categories whose hash was taken as it is (from the file): the count is already in it. */
    private final boolean[] stored;
    /** Per category how many background checks found it different (kept in the file, see {@link #VOLATILE_STRIKES}). */
    private final int[] strikes;
    /** Diagnostics only: per category recipe key -> {element, description}, when recording was asked for. */
    private final java.util.Map<String, Object[]>[] detail;

    public OutputHashes(int categories) {
        a = new long[categories];
        b = new long[categories];
        counts = new int[categories];
        set = new boolean[categories];
        stored = new boolean[categories];
        strikes = new int[categories];
        detail = new java.util.Map[categories];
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

    /** Diagnostics only (DEBUG check of nondeterministic categories): keeps what each recipe of {@code category} gave. */
    public void record(int category, String key, long element, String description) {
        if (detail[category] == null) {
            detail[category] = new java.util.HashMap<>();
        }
        detail[category].put(key, new Object[]{element, description});
    }


    /** Diagnostics only: recipes of the category whose recorded element differs from {@code other}'s, as examples. */
    public java.util.List<String> differences(OutputHashes other, int category, int otherCategory, int max) {
        java.util.List<String> out = new java.util.ArrayList<>();
        java.util.Map<String, Object[]> a = detail[category];
        java.util.Map<String, Object[]> b = other.detail[otherCategory];
        if (a == null || b == null) {
            return out;
        }
        int total = 0;
        for (var e : a.entrySet()) {
            Object[] o = b.get(e.getKey());
            if (o == null || !o[0].equals(e.getValue()[0])) {
                if (total++ < max) {
                    out.add(e.getKey() + " A: " + e.getValue()[1] + (o == null ? " | B: missing" : " | B: " + o[1]));
                }
            }
        }
        for (String k : b.keySet()) {
            if (!a.containsKey(k)) {
                total++;
                if (out.size() < max) {
                    out.add(k + " A: missing | B: " + b.get(k)[1]);
                }
            }
        }
        out.add(0, total + " recipe(s) differ (A " + a.size() + ", B " + b.size() + " recipes)");
        return out;
    }

    public int strikes(int category) {
        return strikes[category];
    }

    public void setStrikes(int category, int n) {
        strikes[category] = n;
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
