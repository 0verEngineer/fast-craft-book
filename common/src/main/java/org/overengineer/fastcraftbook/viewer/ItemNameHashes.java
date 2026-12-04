package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.world.item.Item;
import org.overengineer.fastcraftbook.index.CategoryHashes;

/**
 * A 64-bit hash of every item's registry name, by numeric id. The cache key and the category
 * hashes hash items by name: numeric ids are not stable between starts in packs whose mods
 * register items in a nondeterministic order (ATM10: 594 of 62,932 ids changed per login).
 * Built once per index build on the index thread (~60k names).
 *
 * <p>Also a hash of every item's translated name in the current language: the index bakes the
 * localized names in (search), so a changed language, resource pack or language file must not
 * find the file of the old names.
 */
public final class ItemNameHashes {
    private final long[] hashes;
    private final long setHash;
    private final long translationHash;

    public ItemNameHashes() {
        int n = BuiltInRegistries.ITEM.size();
        hashes = new long[n];
        long sum = 0;
        long names = 0;
        Language language = Language.getInstance();
        for (int i = 0; i < n; i++) {
            Item item = BuiltInRegistries.ITEM.byId(i);
            hashes[i] = CategoryHashes.hash(BuiltInRegistries.ITEM.getKey(item).toString());
            sum += CategoryHashes.mix(hashes[i]);
            String name;
            try {
                name = language.getOrDefault(item.getDescriptionId());
            } catch (RuntimeException e) {
                name = "";
            }
            names += CategoryHashes.mix(hashes[i] * 31 + CategoryHashes.hash(name));
        }
        setHash = sum;
        translationHash = names;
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

    /** Order-independent hash of the items' translated names (the current language's). */
    public long translationHash() {
        return translationHash;
    }
}
