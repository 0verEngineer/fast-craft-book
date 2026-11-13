package org.overengineer.fastcraftbook.query;

import org.overengineer.fastcraftbook.index.RecipeIndex;

import java.util.Arrays;
import java.util.Locale;

/**
 * Recipe search (plan 5.7) over precomputed lowercase strings.
 *
 * <p>Syntax: whitespace separated tokens, all must match.
 * <ul>
 *   <li>{@code word} - output name contains word</li>
 *   <li>{@code @mod} - mod id of the output contains mod</li>
 *   <li>{@code #tag} - output item has a tag whose id contains tag (resolved by {@link TagLookup})</li>
 * </ul>
 * Every token type is monotone (a longer query can only match fewer recipes), so when the new
 * query extends the previous one only the previous result is filtered (prefix reuse).
 */
public final class SearchEngine {
    /** Resolves a tag token to the set of matching item ids (bitmap over item ids). */
    public interface TagLookup {
        long[] itemsWithTagMatching(String token);
    }

    /** Optional extra name matching, e.g. pinyin. */
    public interface NameMatcher {
        boolean matches(int recipe, String token);
    }

    private final TagLookup tags;
    private NameMatcher extraNames;

    private int[] lastUniverse;
    private RecipeIndex lastIndex;
    private String lastQuery = "";
    private int[] lastResult;
    private int lastResultSize;
    private long[] lastBits;

    public SearchEngine(TagLookup tags) {
        this.tags = tags;
    }

    public void setExtraNameMatcher(NameMatcher matcher) {
        this.extraNames = matcher;
        invalidate();
    }

    public void invalidate() {
        lastUniverse = null;
        lastResult = null;
        lastBits = null;
    }

    public static String normalize(String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /**
     * @param universe recipe ids to search in (identity is used for prefix reuse)
     * @return bitmap over recipe ids of matches, or null if the query is empty (= everything);
     *         callers must not modify it (the same bitmap is returned for a repeated query)
     */
    public long[] search(RecipeIndex index, int[] universe, String rawQuery) {
        String query = normalize(rawQuery);
        if (query.isEmpty()) {
            return null;
        }
        if (lastBits != null && lastUniverse == universe && lastIndex == index && query.equals(lastQuery)) {
            return lastBits; // same query again (reopened screen, list rebuilt after an inventory change)
        }
        int[] source;
        int sourceSize;
        if (lastResult != null && lastUniverse == universe && lastIndex == index && query.startsWith(lastQuery)) {
            source = lastResult;
            sourceSize = lastResultSize;
        } else {
            source = universe;
            sourceSize = universe.length;
        }
        String[] tokens = query.split(" ");
        long[][] tagItems = new long[tokens.length][];
        for (int t = 0; t < tokens.length; t++) {
            if (tokens[t].startsWith("#") && tokens[t].length() > 1) {
                tagItems[t] = tags.itemsWithTagMatching(tokens[t].substring(1));
            }
        }
        int[] out = new int[Math.max(16, Math.min(sourceSize, 4096))];
        int n = 0;
        for (int i = 0; i < sourceSize; i++) {
            int r = source[i];
            if (matches(index, r, tokens, tagItems)) {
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

        long[] bits = RecipeIndex.newBitmap(index.recipeCount);
        for (int i = 0; i < n; i++) {
            RecipeIndex.setBit(bits, out[i]);
        }
        lastBits = bits;
        return bits;
    }

    private boolean matches(RecipeIndex index, int r, String[] tokens, long[][] tagItems) {
        for (int t = 0; t < tokens.length; t++) {
            String tok = tokens[t];
            if (tok.startsWith("@")) {
                if (!index.recipeModId[r].contains(tok.substring(1))) {
                    return false;
                }
            } else if (tok.startsWith("#")) {
                long[] items = tagItems[t];
                if (items == null) {
                    continue; // bare '#'
                }
                int item = index.recipeResultItem[r];
                if (item < 0 || (item >>> 6) >= items.length || !RecipeIndex.bit(items, item)) {
                    return false;
                }
            } else if (!index.recipeSearchName[r].contains(tok)
                    && (extraNames == null || !extraNames.matches(r, tok))) {
                return false;
            }
        }
        return true;
    }
}
