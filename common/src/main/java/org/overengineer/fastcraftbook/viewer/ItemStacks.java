package org.overengineer.fastcraftbook.viewer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/**
 * Item stack identity on 1.20.1, where a stack's extra data is its NBT tag (data components came
 * with 1.20.5). Same role as 1.21's {@code ItemStack.hashItemAndComponents} and
 * {@code isSameItemSameComponents}.
 */
public final class ItemStacks {
    private ItemStacks() {
    }

    /** Hash of item and tag, count ignored; stable across sessions (registry id, tag content). */
    public static int hashItemAndTag(ItemStack stack) {
        return 31 * BuiltInRegistries.ITEM.getId(stack.getItem()) + java.util.Objects.hashCode(stack.getTag());
    }

    public static boolean sameItemSameTag(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameTags(a, b);
    }

    /** True if the stack carries no extra data. */
    public static boolean plain(ItemStack stack) {
        return stack.getTag() == null || stack.getTag().isEmpty();
    }
}
