package org.overengineer.fastcraftbook.viewer;

import org.overengineer.fastcraftbook.index.OutputHash;
import org.overengineer.fastcraftbook.index.RecipeInput;

import java.util.function.Supplier;

/**
 * Hashes what an extraction delivered ({@link OutputHash}) with this session's item names and variants. The
 * variants come from a supplier: the background check reads with a table of its own.
 */
public final class OutputHasher {
    private final ItemNameHashes items;
    private final Supplier<ItemVariants> variants;

    public OutputHasher(ItemNameHashes items, Supplier<ItemVariants> variants) {
        this.items = items;
        this.variants = variants;
    }

    public long element(RecipeInput in) {
        return OutputHash.element(in, this::item);
    }

    private long item(int id) {
        return id < items.size() ? items.of(id) : variants.get().stableHash(id, items);
    }
}
