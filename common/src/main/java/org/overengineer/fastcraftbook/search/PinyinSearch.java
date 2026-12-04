package org.overengineer.fastcraftbook.search;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.SearchEngine;

import java.io.IOException;
import java.io.InputStream;

/**
 * Pinyin search for Chinese item names (plan 7.5), with brbe's language behaviour: the option
 * only applies to zh_* languages, is switched on the first time such a language is used and is
 * forced off for every other language.
 *
 * <p>Full pinyin and initials of every output name are computed once per index, lazily on the
 * first search that needs them. A token matches if it is contained in either.
 */
public final class PinyinSearch {
    private static @Nullable PinyinTable table;
    private static boolean tableFailed;

    private PinyinSearch() {
    }

    public static boolean isChinese() {
        String lang = Minecraft.getInstance().options.languageCode;
        return lang != null && lang.startsWith("zh_");
    }

    /** Applies brbe's rules to the config value and returns whether pinyin search is on. */
    public static boolean isActive() {
        boolean zh = isChinese();
        boolean configured = FastCraftBookConfig.bool(FastCraftBookConfig.PINYIN_SEARCH);
        if (!zh) {
            if (configured) {
                FastCraftBookConfig.set(FastCraftBookConfig.PINYIN_SEARCH, false);
            }
            return false;
        }
        PersistentState.Data state = PersistentState.get();
        if (!state.pinyinDefaulted) {
            state.pinyinDefaulted = true;
            PersistentState.save();
            FastCraftBookConfig.set(FastCraftBookConfig.PINYIN_SEARCH, true);
            return true;
        }
        return configured;
    }

    public static void install(SearchEngine engine, RecipeIndex index) {
        PinyinTable t = isActive() ? table() : null;
        RecipeIndex forIndex = t == null ? null : index;
        if (installed && installedIndex == forIndex && installedEngine == engine) {
            return; // unchanged: keep the engine's cached results
        }
        installed = true;
        installedIndex = forIndex;
        installedEngine = engine;
        engine.setExtraNameMatcher(t == null ? null : new Matcher(t, index));
    }

    /** The index changed or is gone: drop the matcher that holds the old one (installed again on the next frame). */
    public static void release() {
        SearchEngine engine = installedEngine;
        installed = false;
        installedIndex = null;
        installedEngine = null;
        if (engine != null) {
            engine.setExtraNameMatcher(null);
        }
    }

    private static boolean installed;
    private static @Nullable RecipeIndex installedIndex;
    private static @Nullable SearchEngine installedEngine;

    private static @Nullable PinyinTable table() {
        if (table == null && !tableFailed) {
            try (InputStream in = PinyinSearch.class.getResourceAsStream("/assets/fastcraftbook/pinyin.txt")) {
                if (in == null) {
                    throw new IOException("pinyin.txt missing");
                }
                table = PinyinTable.load(in);
            } catch (IOException | RuntimeException e) {
                tableFailed = true;
                Diagnostics.warn("Pinyin table unavailable, pinyin search disabled", e);
            }
        }
        return table;
    }

    private static final class Matcher implements SearchEngine.NameMatcher {
        private final PinyinTable table;
        private final RecipeIndex index;
        private String[] full;
        private String[] initials;

        Matcher(PinyinTable table, RecipeIndex index) {
            this.table = table;
            this.index = index;
        }

        @Override
        public boolean matches(int recipe, String token) {
            if (full == null) {
                full = new String[index.recipeCount];
                initials = new String[index.recipeCount];
                for (int r = 0; r < index.recipeCount; r++) {
                    String name = index.recipeSearchName[r];
                    if (table.hasHanzi(name)) {
                        full[r] = table.full(name);
                        initials[r] = table.initials(name);
                    }
                }
            }
            String f = full[recipe];
            return f != null && (f.contains(token) || initials[recipe].contains(token));
        }
    }
}
