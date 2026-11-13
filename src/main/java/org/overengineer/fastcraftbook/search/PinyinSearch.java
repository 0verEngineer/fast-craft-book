package org.overengineer.fastcraftbook.search;

import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.SearchEngine;

/** Pinyin matching for Chinese item names (plan 7.5). Placeholder until implemented. */
public final class PinyinSearch {
    private PinyinSearch() {
    }

    public static void install(SearchEngine engine, RecipeIndex index) {
        engine.setExtraNameMatcher(null);
    }
}
