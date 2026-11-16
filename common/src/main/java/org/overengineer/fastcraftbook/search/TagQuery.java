package org.overengineer.fastcraftbook.search;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.query.SearchEngine;

import java.util.HashMap;
import java.util.Map;

/** Resolves {@code #tag} search tokens to item bitmaps (plan 7.5). Cached per token. */
public final class TagQuery implements SearchEngine.TagLookup {
    private final Map<String, long[]> cache = new HashMap<>();

    @Override
    public long[] itemsWithTagMatching(String token) {
        return cache.computeIfAbsent(token, t -> {
            long[] bits = RecipeIndex.newBitmap(BuiltInRegistries.ITEM.size());
            BuiltInRegistries.ITEM.getTags().forEach(pair -> {
                if (pair.getFirst().location().toString().contains(t)) {
                    for (Holder<?> h : pair.getSecond()) {
                        h.unwrapKey().ifPresent(key -> {
                            int id = BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(key.location()));
                            if (id >= 0) {
                                RecipeIndex.setBit(bits, id);
                            }
                        });
                    }
                }
            });
            return bits;
        });
    }

    public void clear() {
        cache.clear();
    }
}
