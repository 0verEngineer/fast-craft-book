package org.overengineer.fastcraftbook.search;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import org.overengineer.fastcraftbook.index.RecipeIndex;

/** Resolves a tag search text to the items of every tag whose id contains it (plan 7.5). */
final class TagQuery {
    private TagQuery() {
    }

    static long[] itemsWithTagMatching(String text) {
        long[] bits = RecipeIndex.newBitmap(BuiltInRegistries.ITEM.size());
        BuiltInRegistries.ITEM.getTags().forEach(pair -> {
            if (pair.getFirst().location().toString().contains(text)) {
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
    }
}
