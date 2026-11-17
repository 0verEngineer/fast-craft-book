package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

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
 * <p>Built on the index thread, read-only afterwards (published together with the index).
 */
public final class ItemVariants {
    private final int base = BuiltInRegistries.ITEM.size();
    private final Map<Key, Integer> ids = new HashMap<>();
    private int restoredSize;

    /** Id to use for a recipe slot stack: variant id if it carries components, else the item id. */
    public int idForRecipe(ItemStack stack) {
        if (org.overengineer.fastcraftbook.viewer.ItemStacks.plain(stack)) {
            return BuiltInRegistries.ITEM.getId(stack.getItem());
        }
        return ids.computeIfAbsent(new Key(stack.copyWithCount(1)), k -> base + ids.size());
    }

    /** Variant id of an inventory stack, or -1 if no recipe asks for this exact variant. */
    public int variantOf(ItemStack stack) {
        if (ids.isEmpty() || org.overengineer.fastcraftbook.viewer.ItemStacks.plain(stack)) {
            return -1;
        }
        Integer id = ids.get(new Key(stack));
        return id == null ? -1 : id;
    }

    /** Id of the first variant (= item registry size). */
    public int firstId() {
        return base;
    }

    /** Plain item id of each variant (index = variant id - {@link #firstId()}), -1 if unknown. */
    public int[] baseItems() {
        int[] out = new int[size()];
        java.util.Arrays.fill(out, -1);
        ids.forEach((k, id) -> out[id - base] = BuiltInRegistries.ITEM.getId(k.stack.getItem()));
        return out;
    }

    public int size() {
        return Math.max(ids.size(), restoredSize);
    }

    /** Variant stacks in id order (id = item registry size + position), for the disk cache. */
    public java.util.List<ItemStack> stacksInOrder() {
        ItemStack[] out = new ItemStack[ids.size()];
        ids.forEach((k, id) -> out[id - base] = k.stack);
        return java.util.List.of(out);
    }

    /**
     * Restores a table written by {@link #stacksInOrder()}. An empty stack stands for a variant
     * that could not be saved: its id stays reserved, but no inventory stack maps to it.
     */
    public static ItemVariants restore(java.util.List<ItemStack> stacks) {
        ItemVariants v = new ItemVariants();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack s = stacks.get(i);
            if (!s.isEmpty()) {
                v.ids.put(new Key(s), v.base + i);
            }
        }
        v.restoredSize = stacks.size();
        return v;
    }

    /** Stack identity by item + components, ignoring the count. */
    private static final class Key {
        final ItemStack stack;
        final int hash;

        Key(ItemStack stack) {
            this.stack = stack;
            this.hash = org.overengineer.fastcraftbook.viewer.ItemStacks.hashItemAndTag(stack);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.hash == hash && org.overengineer.fastcraftbook.viewer.ItemStacks.sameItemSameTag(k.stack, stack);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
