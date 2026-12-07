package org.overengineer.fastcraftbook.index;

import org.jetbrains.annotations.Nullable;

import java.util.function.IntToLongFunction;

/**
 * Hash of what the extraction of a recipe delivered ({@link RecipeInput}), as opposed to the hash of the recipe
 * objects ({@link CategoryHashes}): the disk cache keeps one per category and compares it in the background
 * after a load, because no hash over the recipe objects covers recipe classes that do not expose their
 * ingredients (about 130k of ATM10's 286k recipes). Headless.
 *
 * <p>Items are hashed through the caller's function (registry names, component variants by their saved form),
 * never by numeric id. A recipe's slots and the alternatives of a slot count as sets: the order a viewer lists
 * them in can change between starts without changing what can be crafted. A recipe is its key, its slots
 * (alternatives, amount, whether the slot is unreliable), its result (item, count) and its flags.
 */
public final class OutputHash {
    private static final long NO_RESULT = 0x7B1E57A5CA5E6D01L;
    private static final long SKIPPED = 0x5C19ED0FFA11ED05L;

    private OutputHash() {
    }

    /** The element of a recipe the extraction delivered. {@code item} hashes an item id or a variant id. */
    public static long element(RecipeInput in, IntToLongFunction item) {
        long h = in.key() == null ? 0x1F3D5B79L : CategoryHashes.hash(in.key());
        long slots = 0;
        int[][] slotItems = in.slotItems();
        for (int s = 0; s < slotItems.length; s++) {
            long slot = 17;
            int[] ids = slotItems[s];
            if (ids == null) {
                slot += 0x2545F4914F6CDD1DL;
            } else {
                for (int id : ids) {
                    slot += CategoryHashes.mix(item.applyAsLong(id));
                }
                slot += ids.length;
            }
            boolean always = in.slotAlwaysSat() != null && s < in.slotAlwaysSat().length && in.slotAlwaysSat()[s];
            int amount = in.slotAmounts() != null && s < in.slotAmounts().length ? in.slotAmounts()[s] : 1;
            slots += CategoryHashes.mix(slot * 31 + amount * 2 + (always ? 1 : 0));
        }
        h = h * 31 + slots;
        h = h * 31 + slotItems.length;
        long result = in.resultItem() == RecipeIndex.NO_ITEM ? NO_RESULT : item.applyAsLong(in.resultItem());
        h = h * 31 + CategoryHashes.mix(result * 31 + in.resultCount());
        // not the result key: it hashes the result's components, and mods put session-varying values into them (ATM10: Artifacts' eternal steak)
        h = h * 31 + (in.fits2x2() ? 1 : 0) + (in.fits3x3() ? 2 : 0) + (in.approximated() ? 4 : 0);
        return h;
    }

    /** The element of a recipe the extraction left out (it threw, or describes nothing usable). */
    public static long skipped(@Nullable String key) {
        return CategoryHashes.mix(SKIPPED + (key == null ? 0 : CategoryHashes.hash(key)));
    }
}
