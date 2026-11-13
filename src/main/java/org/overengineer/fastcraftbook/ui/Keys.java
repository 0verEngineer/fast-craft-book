package org.overengineer.fastcraftbook.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/**
 * Key bindings (plan 6.2, 7.3, 7.4, 7.7). All live in the GUI context. R and U are JEI's
 * defaults; we only react to them while hovering a book entry, so there is no conflict.
 * F8 / Shift+F8 are unbound in the pack (F6 is taken by Ars Nouveau).
 */
public final class Keys {
    public static final String CATEGORY = "key.categories.fastcraftbook";

    public static final KeyMapping TOGGLE_BOOK = new KeyMapping("key.fastcraftbook.toggle", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F8, CATEGORY);
    public static final KeyMapping FULLSCREEN = new KeyMapping("key.fastcraftbook.fullscreen", KeyConflictContext.GUI,
            KeyModifier.SHIFT, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F8, CATEGORY);
    public static final KeyMapping PIN = new KeyMapping("key.fastcraftbook.pin", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_A, CATEGORY);
    public static final KeyMapping CYCLE_LOCK = new KeyMapping("key.fastcraftbook.cycle_lock", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY);
    public static final KeyMapping RECIPE_VIEW = new KeyMapping("key.fastcraftbook.recipe_view", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    public static final KeyMapping USAGE_VIEW = new KeyMapping("key.fastcraftbook.usage_view", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);

    private Keys() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_BOOK);
        event.register(FULLSCREEN);
        event.register(PIN);
        event.register(CYCLE_LOCK);
        event.register(RECIPE_VIEW);
        event.register(USAGE_VIEW);
    }

    public static boolean matches(KeyMapping key, int keyCode, int scanCode) {
        return key.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode));
    }
}
