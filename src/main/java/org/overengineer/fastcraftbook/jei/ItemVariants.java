package org.overengineer.fastcraftbook.jei;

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

    /** Id to use for a recipe slot stack: variant id if it carries components, else the item id. */
    int idForRecipe(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty()) {
            return BuiltInRegistries.ITEM.getId(stack.getItem());
        }
        return ids.computeIfAbsent(new Key(stack.copyWithCount(1)), k -> base + ids.size());
    }

    /** Variant id of an inventory stack, or -1 if no recipe asks for this exact variant. */
    public int variantOf(ItemStack stack) {
        if (ids.isEmpty() || stack.getComponentsPatch().isEmpty()) {
            return -1;
        }
        Integer id = ids.get(new Key(stack));
        return id == null ? -1 : id;
    }

    public int size() {
        return ids.size();
    }

    /** Variant stacks in id order (id = item registry size + position), for the disk cache. */
    public java.util.List<ItemStack> stacksInOrder() {
        ItemStack[] out = new ItemStack[ids.size()];
        ids.forEach((k, id) -> out[id - base] = k.stack);
        return java.util.List.of(out);
    }

    /** Restores a table written by {@link #stacksInOrder()}. */
    public static ItemVariants restore(java.util.List<ItemStack> stacks) {
        ItemVariants v = new ItemVariants();
        for (ItemStack s : stacks) {
            v.ids.put(new Key(s), v.base + v.ids.size());
        }
        return v;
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
