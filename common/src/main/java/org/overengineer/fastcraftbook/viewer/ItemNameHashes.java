package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import org.overengineer.fastcraftbook.index.CategoryHashes;

/**
 * A 64-bit hash of every item's registry name, by numeric id. The cache key and the category
 * hashes hash items by name: numeric ids are not stable between starts in packs whose mods
 * register items in a nondeterministic order (ATM10: 594 of 62,932 ids changed per login).
 * Built once per index build on the index thread (~60k names).
 */
public final class ItemNameHashes {
    private final long[] hashes;
    private final long setHash;

    public ItemNameHashes() {
        int n = BuiltInRegistries.ITEM.size();
        hashes = new long[n];
        long sum = 0;
        for (int i = 0; i < n; i++) {
            hashes[i] = CategoryHashes.hash(BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(i)).toString());
            sum += CategoryHashes.mix(hashes[i]);
        }
        setHash = sum;
    }

    public int size() {
        return hashes.length;
    }

    /** The name hash of an item id (an id outside the registry hashes as itself). */
    public long of(int id) {
        return id >= 0 && id < hashes.length ? hashes[id] : CategoryHashes.mix(0x51ED270B27F2E4E1L ^ id);
    }

    public long of(Item item) {
        return of(BuiltInRegistries.ITEM.getId(item));
    }

    /** Order-independent hash of the set of item names. */
    public long setHash() {
        return setHash;
    }
}
