package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.overengineer.fastcraftbook.platform.Platform;

/**
 * Key bindings (plan 6.2, 7.3, 7.4, 7.7). All live in the GUI context. R and U are JEI's
 * defaults; we only react to them while hovering a book entry, so there is no conflict.
 * F8 toggles the book, Shift+F8 the fullscreen mode (both rebindable).
 */
public final class Keys {
    /** Shown as "key.category.fastcraftbook.main" (since 1.21.9 categories are ids registered by the loader). */
    public static final KeyMapping.Category CATEGORY = Platform.get().keyCategory(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("fastcraftbook", "main"));

    public static final KeyMapping TOGGLE_BOOK = Platform.get().keyMapping("key.fastcraftbook.toggle", InputConstants.KEY_F8, false, CATEGORY);
    public static final KeyMapping FULLSCREEN = Platform.get().keyMapping("key.fastcraftbook.fullscreen", InputConstants.KEY_F8, true, CATEGORY);
    /** Id "pin" from the time favorites were pins: keeps existing bindings. */
    public static final KeyMapping FAVORITE = Platform.get().keyMapping("key.fastcraftbook.pin", InputConstants.KEY_A, false, CATEGORY);
    public static final KeyMapping CYCLE_LOCK = Platform.get().keyMapping("key.fastcraftbook.cycle_lock", InputConstants.KEY_LALT, false, CATEGORY);
    public static final KeyMapping RECIPE_VIEW = Platform.get().keyMapping("key.fastcraftbook.recipe_view", InputConstants.KEY_R, false, CATEGORY);
    public static final KeyMapping USAGE_VIEW = Platform.get().keyMapping("key.fastcraftbook.usage_view", InputConstants.KEY_U, false, CATEGORY);
    /** Ctrl+F by default; the key can be rebound, the modifier is Ctrl on Fabric (checked by hand), any on NeoForge. */
    public static final KeyMapping FOCUS_SEARCH = Platform.get().keyMapping("key.fastcraftbook.focus_search", InputConstants.KEY_F, Platform.Modifier.CONTROL, CATEGORY);

    private Keys() {
    }

    /** All mappings, for the loader to register. */
    public static java.util.List<KeyMapping> all() {
        return java.util.List.of(TOGGLE_BOOK, FULLSCREEN, FAVORITE, CYCLE_LOCK, RECIPE_VIEW, USAGE_VIEW, FOCUS_SEARCH);
    }

    public static boolean matches(KeyMapping key, int keyCode, int scanCode, int modifiers) {
        return Platform.get().keyMatches(key, keyCode, scanCode, modifiers);
    }

    /** Whether the modifier bits of an event include the modifier (Minecraft's own check: Cmd instead of Ctrl on macOS). */
    public static boolean held(Platform.Modifier modifier, int modifiers) {
        net.minecraft.client.input.KeyEvent event = new net.minecraft.client.input.KeyEvent(0, 0, modifiers);
        return switch (modifier) {
            case NONE -> true;
            case SHIFT -> event.hasShiftDown();
            case CONTROL -> event.hasControlDown();
        };
    }
}
