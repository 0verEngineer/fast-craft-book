package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Item ids for component variants (potions, enchanted books, ...).
 *
 * <p>The index works on plain item ids. For recipes whose JEI layout asks for a specific
 * variant (a water bottle, not "any potion") the stack gets its own synthetic id above the item
 * registry range. Only variants that actually occur in recipes get an id. The inventory watcher
 * reports a stack under its plain item id and, if known, additionally under its variant id.
 *
 * <p>Variants taken from the disk cache are kept in their saved form (the stack encoded with
 * count 1) and are not decoded: decoding a few thousand component stacks was most of a cache load
 * (ATM-sized packs, REI 1.21.11: 545 ms). A stack is matched against the saved forms by encoding
 * it instead, once per distinct stack, and only for items that have such a variant.
 *
 * <p>Filled on the index thread; afterwards the client thread looks stacks up (and remembers
 * matches) while the index thread may still write the cache file: all access is synchronized.
 */
public final class ItemVariants {
    /**
     * Remembered misses of {@link #variantOf} before the oldest quarter is forgotten (damaged tools and enchanted
     * books differ per stack). A miss costs ~2.5 us to encode again, ~0.3 us to remember: a network of 12,000
     * distinct component stacks cost 29 ms per 5-tick query with the old limit of 4096 (cleared completely when
     * full), about 4 ms when all of them are remembered.
     */
    private static final int MAX_MISSES = 16384;

    private final int base = BuiltInRegistries.ITEM.size();
    /** Known stacks (count 1) -> variant id. */
    private final Map<Key, Integer> ids = new HashMap<>();
    /** Saved form -> variant id: every variant from the cache, and new ones while a cache is used. */
    private final Map<Tag, Integer> byForm = new HashMap<>();
    /** Stacks known not to be a variant (only while some cached variants are not decoded). */
    private final Map<Key, Boolean> misses = new java.util.LinkedHashMap<>();
    private ItemStack[] stacks = new ItemStack[16];
    private Tag[] forms = new Tag[16];
    private int[] baseItems = new int[16];
    private int size;
    /** Plain item id -> number of cached variants of it not matched to a stack yet. */
    private final Map<Integer, Integer> undecoded = new HashMap<>();
    private @Nullable RegistryOps<Tag> ops;

    /** Id to use for a recipe slot stack: variant id if it carries components, else the item id. */
    public synchronized int idForRecipe(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty()) {
            return BuiltInRegistries.ITEM.getId(stack.getItem());
        }
        ItemStack one = stack.copyWithCount(1);
        Key key = new Key(one);
        Integer id = ids.get(key);
        if (id != null) {
            return id;
        }
        Tag form = ops == null ? null : encode(one);
        Integer cached = form == null ? null : byForm.get(form);
        int v;
        if (cached != null) {
            v = cached;
            matched(v, one);
        } else {
            v = allocate(one, form, BuiltInRegistries.ITEM.getId(one.getItem()));
            if (form != null) {
                byForm.put(form, v);
            }
        }
        ids.put(key, v);
        return v;
    }

    /**
     * Index thread, before a build that takes categories from the disk cache: new variants get
     * their saved form too, so that one met in a category read from the viewer and the same one
     * from the cache share an id.
     */
    public synchronized void useSavedForms(RegistryOps<Tag> ops) {
        this.ops = ops;
    }

    /**
     * Index thread, cache load: the id of a variant saved in the cache ({@code form}, a stack
     * encoded with count 1), without decoding it. -1 if its item no longer exists.
     */
    public synchronized int fromCache(Tag form) {
        Integer id = byForm.get(form);
        if (id != null) {
            return id;
        }
        int item = itemOf(form);
        if (item < 0) {
            return -1;
        }
        int v = allocate(null, form, item);
        byForm.put(form, v);
        undecoded.merge(item, 1, Integer::sum);
        return v;
    }

    /** Variant id of an inventory stack, or -1 if no recipe asks for this exact variant. */
    public synchronized int variantOf(ItemStack stack) {
        if (size == 0 || stack.getComponentsPatch().isEmpty()) {
            return -1;
        }
        Key key = new Key(stack);
        Integer id = ids.get(key);
        if (id != null) {
            return id;
        }
        if (ops == null || !undecoded.containsKey(BuiltInRegistries.ITEM.getId(stack.getItem())) || misses.containsKey(key)) {
            return -1;
        }
        ItemStack one = stack.copyWithCount(1);
        Tag form = encode(one);
        Integer cached = form == null ? null : byForm.get(form);
        if (cached == null || stacks[cached - base] != null) {
            if (misses.size() >= MAX_MISSES) {
                forgetOldestMisses();
            }
            misses.put(new Key(one), Boolean.TRUE);
            return -1;
        }
        matched(cached, one);
        ids.put(new Key(one), cached);
        return cached;
    }

    /** Drops the oldest quarter of the remembered misses (insertion order), not all of them. */
    private void forgetOldestMisses() {
        var it = misses.keySet().iterator();
        for (int n = MAX_MISSES / 4; n > 0 && it.hasNext(); n--) {
            it.next();
            it.remove();
        }
    }

    /** An item with cached variants not matched to a stack yet, or null (in-game test). */
    public synchronized @Nullable net.minecraft.world.item.Item anUndecodedItem() {
        for (int id : undecoded.keySet()) {
            return BuiltInRegistries.ITEM.byId(id);
        }
        return null;
    }

    /** Remembered misses (in-game test). */
    public synchronized int missCount() {
        return misses.size();
    }

    private final Map<Integer, Long> stableHashes = new HashMap<>();

    /**
     * A hash of variant {@code id} that is the same in every session and for every numbering of the variants: its
     * item's registry name and its saved form (the stack encoded with count 1; Tag hashes depend on the contents
     * only). A variant that cannot be encoded (a direct holder) hashes as its item. For the output hash of the
     * disk cache ({@link org.overengineer.fastcraftbook.index.OutputHash}).
     */
    public synchronized long stableHash(int id, RegistryOps<Tag> ops, ItemNameHashes items) {
        Long known = stableHashes.get(id);
        if (known != null) {
            return known;
        }
        int i = id - base;
        long h;
        if (i < 0 || i >= size) {
            h = org.overengineer.fastcraftbook.index.CategoryHashes.mix(0x3C6EF372FE94F82BL ^ id);
        } else {
            Tag form = forms[i];
            if (form == null && stacks[i] != null) {
                try {
                    form = ItemStack.CODEC.encodeStart(ops, stacks[i].copyWithCount(1)).result().orElse(null);
                } catch (RuntimeException e) {
                    form = null;
                }
            }
            h = items.of(baseItems[i]) * 31 + (form == null ? 0 : org.overengineer.fastcraftbook.index.CategoryHashes.mix(form.hashCode()));
        }
        stableHashes.put(id, h);
        return h;
    }

    /** Id of the first variant (= item registry size). */
    public int firstId() {
        return base;
    }

    /** Plain item id of each variant (index = variant id - {@link #firstId()}), -1 if unknown. */
    public synchronized int[] baseItems() {
        return Arrays.copyOf(baseItems, size);
    }

    public synchronized int size() {
        return size;
    }

    /**
     * A new id no inventory stack maps to: a cached variant that could not be saved (a direct,
     * unregistered holder). A stack from the server always carries registry references, so it
     * could not match such a variant anyway.
     */
    public synchronized int reserve() {
        return allocate(null, null, -1);
    }

    /** What the disk cache writes per variant id: its saved form, else its stack (both null: reserved). */
    public record Entry(@Nullable ItemStack stack, @Nullable Tag form) {
    }

    /** Variants in id order (id = item registry size + position), for the disk cache. */
    public synchronized java.util.List<Entry> entries() {
        Entry[] out = new Entry[size];
        for (int i = 0; i < size; i++) {
            out[i] = new Entry(stacks[i], forms[i]);
        }
        return java.util.List.of(out);
    }

    /** The decoded stack of a variant, or null (not decoded yet, or reserved). In-game test. */
    public synchronized @Nullable ItemStack stack(int id) {
        int i = id - base;
        return i >= 0 && i < size ? stacks[i] : null;
    }

    private int allocate(@Nullable ItemStack stack, @Nullable Tag form, int item) {
        if (size == stacks.length) {
            stacks = Arrays.copyOf(stacks, size * 2);
            forms = Arrays.copyOf(forms, size * 2);
            baseItems = Arrays.copyOf(baseItems, size * 2);
        }
        stacks[size] = stack;
        forms[size] = form;
        baseItems[size] = item;
        return base + size++;
    }

    private void matched(int id, ItemStack stack) {
        int i = id - base;
        if (stacks[i] == null) {
            stacks[i] = stack;
            undecoded.computeIfPresent(baseItems[i], (k, n) -> n > 1 ? n - 1 : null);
        }
    }

    private @Nullable Tag encode(ItemStack one) {
        try {
            return ItemStack.CODEC.encodeStart(ops, one).result().orElse(null);
        } catch (RuntimeException e) {
            return null; // e.g. a direct (unregistered) holder: cannot match a saved form anyway
        }
    }

    private static int itemOf(Tag form) {
        if (!(form instanceof net.minecraft.nbt.CompoundTag tag)) {
            return -1;
        }
        ResourceLocation rl = ResourceLocation.tryParse(tag.getString("id"));
        return rl != null && BuiltInRegistries.ITEM.containsKey(rl) ? BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(rl)) : -1;
    }

    /** Stack identity by item + components, ignoring the count. */
    private static final class Key {
        final ItemStack stack;
        final int hash;

        Key(ItemStack stack) {
            this.stack = stack;
            this.hash = ItemStack.hashItemAndComponents(stack);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.hash == hash && ItemStack.isSameItemSameComponents(k.stack, stack);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
