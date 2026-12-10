package org.overengineer.fastcraftbook.feature;

import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.ResultStacks;

/**
 * Is the stack in the result slot the one the clicked entry promises? Same item, and every tag the recipe's
 * expected result declares is there with an equal value (expected is a subset of actual). A subset, not equality: many
 * recipes add components in {@code assemble} (dyeing, copied data, fireworks, shulker boxes) and those must pass.
 * Two recipes with the same result item and different declared components (BettaCraft's tank styles) are told apart.
 */
public final class ResultCheck {
    /** Test client: replaces the expected stack of the next lookups (null: use the recipe's). */
    public static @Nullable ItemStack debugExpected;

    private ResultCheck() {
    }

    /** The result the book promises for a recipe of the index. */
    public static ItemStack expected(RecipeIndex idx, int recipe) {
        ItemStack forced = debugExpected;
        return forced != null ? forced : ResultStacks.resolve(idx, recipe);
    }

    public static boolean matches(ItemStack expected, ItemStack actual) {
        if (expected.isEmpty() || actual.isEmpty()) {
            return expected.isEmpty() == actual.isEmpty();
        }
        if (expected.getItem() != actual.getItem()) {
            return false;
        }
        // NBT instead of components: every tag the expected result declares is in the actual one (lists compared
        // loosely, like Forge's and Fabric's partial NBT ingredients do)
        return NbtUtils.compareNbt(expected.getTag(), actual.getTag(), true);
    }
}
