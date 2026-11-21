package org.overengineer.fastcraftbook.viewer.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Path 3 of the plan: a recording {@link IRecipeLayoutBuilder} handed to
 * {@code IRecipeCategory.setRecipe(builder, recipe, emptyFocusGroup)}. This is the same
 * mechanism JEI itself uses for {@code getRecipeIngredients}, but it keeps the slot structure.
 *
 * <p>Implemented as dynamic proxies so that every fluent builder call (positions, renderers,
 * tooltips, ...) is swallowed generically and new builder methods in later JEI versions do not
 * break us. Only ingredient-adding calls are interpreted.
 */
final class SlotCapture {
    /** One captured slot. */
    static final class Slot {
        final RecipeIngredientRole role;
        final List<ItemStack> stacks = new ArrayList<>(4);
        boolean nonItem;

        Slot(RecipeIngredientRole role) {
            this.role = role;
        }

        boolean isEmpty() {
            return stacks.isEmpty() && !nonItem;
        }
    }

    final List<Slot> slots = new ArrayList<>(10);
    boolean shapeless;

    private static final ClassLoader LOADER = IRecipeLayoutBuilder.class.getClassLoader();
    private static final Class<?>[] LAYOUT_IFACE = {IRecipeLayoutBuilder.class};
    private static final Class<?>[] SLOT_IFACE = {IRecipeSlotBuilder.class};

    IRecipeLayoutBuilder builder() {
        return (IRecipeLayoutBuilder) Proxy.newProxyInstance(LOADER, LAYOUT_IFACE, new LayoutHandler());
    }

    private Object newSlot(RecipeIngredientRole role) {
        Slot slot = new Slot(role);
        slots.add(slot);
        return Proxy.newProxyInstance(LOADER, SLOT_IFACE, new SlotHandler(slot));
    }

    private final class LayoutHandler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            switch (name) {
                case "addSlot", "addSlotToWidget", "addInvisibleIngredients" -> {
                    return newSlot(roleArg(args, RecipeIngredientRole.INPUT));
                }
                case "addInputSlot" -> {
                    return newSlot(RecipeIngredientRole.INPUT);
                }
                case "addOutputSlot" -> {
                    return newSlot(RecipeIngredientRole.OUTPUT);
                }
                case "setShapeless" -> {
                    shapeless = true;
                    return null;
                }
                default -> {
                    return fallback(proxy, method, args);
                }
            }
        }
    }

    private static final class SlotHandler implements InvocationHandler {
        private final Slot slot;

        SlotHandler(Slot slot) {
            this.slot = slot;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if (name.startsWith("addFluidStack")) {
                slot.nonItem = true;
            } else if (name.startsWith("add") && !name.contains("Tooltip") && args != null) {
                for (Object arg : args) {
                    collect(slot, arg, 0);
                }
            }
            return fallback(proxy, method, args);
        }
    }

    private static void collect(Slot slot, Object o, int depth) {
        if (o == null || depth > 4) {
            return;
        }
        if (o instanceof ItemStack stack) {
            if (!stack.isEmpty()) {
                slot.stacks.add(stack);
            }
        } else if (o instanceof ITypedIngredient<?> typed) {
            Optional<ItemStack> stack = typed.getItemStack();
            if (stack.isPresent()) {
                collect(slot, stack.get(), depth + 1);
            } else {
                slot.nonItem = true;
            }
        } else if (o instanceof net.minecraft.world.item.crafting.display.SlotDisplay display) {
            // JEI 27+ (1.21.2+ recipe displays): resolve the vanilla slot display to its stacks
            var level = net.minecraft.client.Minecraft.getInstance().level;
            if (level == null) {
                slot.nonItem = true;
                return;
            }
            var stacks = display.resolveForStacks(net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(level));
            if (stacks.isEmpty() && !(display instanceof net.minecraft.world.item.crafting.display.SlotDisplay.Empty)) {
                slot.nonItem = true; // something that is not an item (an empty display is a blank grid position)
            }
            for (ItemStack stack : stacks) {
                collect(slot, stack, depth + 1);
            }
        } else if (o instanceof Ingredient ingredient) {
            ingredient.items().forEach(h -> collect(slot, new ItemStack(h), depth + 1));
        } else if (o instanceof ItemLike like) {
            collect(slot, new ItemStack(like), depth + 1);
        } else if (o instanceof Optional<?> opt) {
            opt.ifPresent(v -> collect(slot, v, depth + 1));
        } else if (o instanceof Collection<?> list) {
            for (Object v : list) {
                collect(slot, v, depth + 1);
            }
        } else if (o instanceof IIngredientType<?> || o instanceof Number || o instanceof DataComponentPatch
                || o instanceof Boolean || o instanceof CharSequence) {
            // metadata, not an ingredient
        } else {
            // fluids, chemicals, any custom ingredient type: not an item we can count
            slot.nonItem = true;
        }
    }

    private static RecipeIngredientRole roleArg(Object[] args, RecipeIngredientRole fallback) {
        if (args != null) {
            for (Object a : args) {
                if (a instanceof RecipeIngredientRole role) {
                    return role;
                }
            }
        }
        return fallback;
    }

    private static Object fallback(Object proxy, Method method, Object[] args) {
        Class<?> ret = method.getReturnType();
        String name = method.getName();
        if (method.getDeclaringClass() == Object.class) {
            return switch (name) {
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> args != null && args.length == 1 && args[0] == proxy;
                case "toString" -> "FastCraftBook$SlotCapture";
                default -> null;
            };
        }
        if (ret == void.class) {
            return null;
        }
        if (ret.isInstance(proxy)) {
            return proxy;
        }
        if (ret == boolean.class) {
            return false;
        }
        if (ret == int.class) {
            return 16;
        }
        if (ret == long.class) {
            return 0L;
        }
        if (ret == float.class) {
            return 0f;
        }
        if (ret == double.class) {
            return 0d;
        }
        return null;
    }
}
