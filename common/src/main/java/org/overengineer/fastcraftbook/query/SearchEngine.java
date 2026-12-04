package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.SearchQuery.Field;
import org.overengineer.fastcraftbook.query.SearchQuery.Mode;
import org.overengineer.fastcraftbook.query.SearchQuery.Syntax;
import org.overengineer.fastcraftbook.query.SearchQuery.Term;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Recipe search with the syntax of the recipe viewers ({@link SearchQuery}).
 *
 * <p>Cost per query: every term that depends only on the result item (tag, tooltip, id, creative
 * tab) is resolved once to a bitmap over item ids ({@link ItemLookup}); a mod term once to the set
 * of matching mods. Per recipe that leaves a bit test, a small array lookup and, for words, the
 * name comparison. When the new query extends the previous one and both are monotone (no
 * exclusion, no alternatives), only the previous result is filtered (prefix reuse).
 */
public final class SearchEngine {
    /** Item ids whose field matches a text, as a bitmap over item ids; null while not available yet. */
    public interface ItemLookup {
        long[] items(Field field, String text);
    }

    /** Mod matching: the mod's display name or its id contains the text. */
    public interface ModLookup {
        boolean matches(String modId, String text);
    }

    /** Optional extra name matching, e.g. pinyin. */
    public interface NameMatcher {
        boolean matches(int recipe, String token);
    }

    private final ItemLookup items;
    private final ModLookup mods;
    private NameMatcher extraNames;
    private Syntax syntax = Syntax.JEI;
    private Mode[] modes = defaultModes();

    private int[] lastUniverse;
    private RecipeIndex lastIndex;
    private SearchQuery lastQuery;
    private int[] lastResult;
    private int lastResultSize;
    private long[] lastBits;
    private boolean lastPending;

    // per index: recipe -> mod ordinal
    private RecipeIndex modIndex;
    private int[] recipeMod;
    private String[] modIds;

    public SearchEngine(ItemLookup items, ModLookup mods) {
        this.items = items;
        this.mods = mods;
    }

    /** JEI's defaults, except the tooltip, which is only searched with its prefix. */
    public static Mode[] defaultModes() {
        Mode[] m = new Mode[Field.values().length];
        m[Field.MOD.ordinal()] = Mode.REQUIRE_PREFIX;
        m[Field.TAG.ordinal()] = Mode.REQUIRE_PREFIX;
        m[Field.TOOLTIP.ordinal()] = Mode.REQUIRE_PREFIX;
        m[Field.ID.ordinal()] = Mode.DISABLED;
        m[Field.TAB.ordinal()] = Mode.DISABLED;
        return m;
    }

    public void setExtraNameMatcher(NameMatcher matcher) {
        this.extraNames = matcher;
        invalidate();
    }

    /** Prefix characters and modes; a change drops cached results. */
    public void configure(Syntax syntax, Mode[] modes) {
        if (!syntax.equals(this.syntax) || !Arrays.equals(modes, this.modes)) {
            this.syntax = syntax;
            this.modes = modes.clone();
            invalidate();
        }
    }

    public Syntax syntax() {
        return syntax;
    }

    public Mode mode(Field f) {
        return modes[f.ordinal()];
    }

    public SearchQuery parse(String raw) {
        return SearchQuery.parse(raw, syntax, modes);
    }

    public void invalidate() {
        lastUniverse = null;
        lastResult = null;
        lastBits = null;
        lastQuery = null; // the mod ordinals stay: they belong to their index
    }

    /**
     * The index changed or is gone: also forget the old index (kept by {@link #invalidate} so that its
     * mod ordinals survive a settings change), so that it can be freed.
     */
    public void releaseIndex() {
        invalidate();
        lastIndex = null;
        modIndex = null;
        recipeMod = null;
        modIds = null;
    }

    /** True if the last search had a term whose items were not available yet (see {@link ItemLookup}). */
    public boolean lastPending() {
        return lastPending;
    }

    public static String normalize(String query) {
        return SearchQuery.normalize(query);
    }

    /**
     * @param universe recipe ids to search in (identity is used for prefix reuse)
     * @return bitmap over recipe ids of matches, or null if the query is empty (= everything);
     *         callers must not modify it (the same bitmap is returned for a repeated query)
     */
    public long[] search(RecipeIndex index, int[] universe, String rawQuery) {
        SearchQuery query = parse(rawQuery);
        if (query.isEmpty()) {
            lastPending = false;
            return null;
        }
        boolean sameBase = lastBits != null && lastUniverse == universe && lastIndex == index && lastQuery != null;
        if (sameBase && query.normalized.equals(lastQuery.normalized) && !lastPending) {
            return lastBits; // same query again (reopened screen, list rebuilt after an inventory change)
        }
        int[] source;
        int sourceSize;
        if (sameBase && !lastPending && query.monotone && lastQuery.monotone
                && query.normalized.startsWith(lastQuery.normalized)) {
            source = lastResult;
            sourceSize = lastResultSize;
        } else {
            source = universe;
            sourceSize = universe.length;
        }
        Compiled c = compile(index, query);
        int[] out = new int[Math.max(16, Math.min(sourceSize, 4096))];
        int n = 0;
        for (int i = 0; i < sourceSize; i++) {
            int r = source[i];
            if (c.matches(index, r)) {
                if (n == out.length) {
                    out = Arrays.copyOf(out, n * 2);
                }
                out[n++] = r;
            }
        }
        lastUniverse = universe;
        lastIndex = index;
        lastQuery = query;
        lastResult = out;
        lastResultSize = n;
        lastPending = c.pending;

        long[] bits = RecipeIndex.newBitmap(index.recipeCount);
        for (int i = 0; i < n; i++) {
            RecipeIndex.setBit(bits, out[i]);
        }
        lastBits = bits;
        return bits;
    }

    // ------------------------------------------------------------------ evaluation

    private Compiled compile(RecipeIndex index, SearchQuery query) {
        Compiled c = new Compiled();
        c.alts = new CTerm[query.alternatives.size()][];
        Map<String, long[]> itemCache = new HashMap<>();
        for (int a = 0; a < c.alts.length; a++) {
            Term[] terms = query.alternatives.get(a);
            CTerm[] out = new CTerm[terms.length];
            for (int t = 0; t < terms.length; t++) {
                out[t] = compileTerm(index, terms[t], c, itemCache);
            }
            c.alts[a] = out;
        }
        return c;
    }

    private CTerm compileTerm(RecipeIndex index, Term term, Compiled c, Map<String, long[]> itemCache) {
        CTerm ct = new CTerm();
        ct.negated = term.negated();
        ct.text = term.text();
        if (term.field() == null) {
            ct.name = true;
            if (modes[Field.MOD.ordinal()] == Mode.ENABLED) {
                ct.mods = modsMatching(index, term.text());
            }
            for (Field f : Field.values()) {
                if (f != Field.MOD && modes[f.ordinal()] == Mode.ENABLED) {
                    ct.items = or(ct.items, itemsFor(f, term.text(), c, itemCache));
                }
            }
        } else if (term.field() == Field.MOD) {
            ct.mods = modsMatching(index, term.text());
            if (ct.mods == null) {
                ct.mods = new boolean[0];
            }
        } else {
            ct.items = itemsFor(term.field(), term.text(), c, itemCache);
            if (ct.items == null) {
                ct.items = new long[0];
            }
        }
        return ct;
    }

    private long[] itemsFor(Field f, String text, Compiled c, Map<String, long[]> cache) {
        String key = f.ordinal() + ":" + text;
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        long[] bits = items.items(f, text);
        if (bits == null) {
            c.pending = true;
        }
        cache.put(key, bits);
        return bits;
    }

    private static long[] or(long[] a, long[] b) {
        if (b == null) {
            return a;
        }
        if (a == null) {
            return b;
        }
        long[] out = Arrays.copyOf(a.length >= b.length ? a : b, Math.max(a.length, b.length));
        long[] other = a.length >= b.length ? b : a;
        for (int i = 0; i < other.length; i++) {
            out[i] |= other[i];
        }
        return out;
    }

    /** Per mod ordinal of the index: does the mod match the text. */
    private boolean[] modsMatching(RecipeIndex index, String text) {
        if (modIndex != index) {
            modIndex = index;
            Map<String, Integer> ord = new HashMap<>();
            recipeMod = new int[index.recipeCount];
            for (int r = 0; r < index.recipeCount; r++) {
                String m = index.recipeModId[r];
                Integer o = ord.get(m);
                if (o == null) {
                    o = ord.size();
                    ord.put(m, o);
                }
                recipeMod[r] = o;
            }
            modIds = new String[ord.size()];
            ord.forEach((m, o) -> modIds[o] = m);
        }
        boolean[] out = new boolean[modIds.length];
        for (int i = 0; i < modIds.length; i++) {
            out[i] = modIds[i].contains(text) || mods.matches(modIds[i], text);
        }
        return out;
    }

    private final class Compiled {
        CTerm[][] alts;
        boolean pending;

        boolean matches(RecipeIndex index, int r) {
            for (CTerm[] alt : alts) {
                boolean all = true;
                for (int t = 0; t < alt.length && all; t++) {
                    all = alt[t].matches(index, r);
                }
                if (all) {
                    return true;
                }
            }
            return false;
        }
    }

    private final class CTerm {
        boolean negated;
        String text;
        boolean name;
        boolean[] mods;
        long[] items;

        boolean matches(RecipeIndex index, int r) {
            return hit(index, r) != negated;
        }

        private boolean hit(RecipeIndex index, int r) {
            if (name && (index.recipeSearchName[r].contains(text)
                    || (extraNames != null && extraNames.matches(r, text)))) {
                return true;
            }
            if (mods != null) {
                int m = recipeMod[r];
                if (m < mods.length && mods[m]) {
                    return true;
                }
            }
            if (items != null) {
                int item = index.recipeResultItem[r];
                return item >= 0 && (item >>> 6) < items.length && RecipeIndex.bit(items, item);
            }
            return false;
        }
    }
}
