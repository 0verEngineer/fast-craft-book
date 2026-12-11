package org.overengineer.fastcraftbook.feature;

import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.ui.ResultStacks;


/**
 * Is the stack in the result slot the one the clicked entry promises? Same item, and every component the recipe's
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
        // 26.3: the patch cannot be iterated any more: what the expected stack declares is what differs from the item's
        // defaults (a default the recipe changes on assembly, a repaired tool's damage, is not a declaration)
        var defaults = expected.getPrototype();
        for (TypedDataComponent<?> component : expected.getComponents()) {
            if (java.util.Objects.equals(component.value(), defaults.get(component.type()))) {
                continue;
            }
            if (!java.util.Objects.equals(component.value(), actual.get(component.type()))) {
                return false;
            }
        }
        return true;
    }
}
