package org.overengineer.fastcraftbook.platform;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.compat.NetworkStock;

import java.nio.file.Path;
import java.util.List;

/**
 * What the common code needs from the mod loader (NeoForge or Fabric). Each loader module has
 * one implementation and installs it with {@link #set} before anything else runs. Events go the
 * other way: the loader module subscribes to its own events and calls {@code FastCraftBookClient}
 * and {@code BookController}.
 */
public interface Platform {
    /** "forge" or "fabric". */
    String loader();

    boolean isModLoaded(String modId);

    /** Display name of a mod, or null if it is not loaded. */
    @Nullable String modName(String modId);

    /** "modid@version" of every loaded mod (part of the index cache key). */
    List<String> modVersions();

    Path gameDir();

    Path configDir();

    /** A modifier a key mapping can need held. */
    enum Modifier {
        NONE, SHIFT, CONTROL
    }

    /**
     * A key mapping that is active in GUIs only, with a default modifier (NeoForge's key modifier;
     * Fabric has none and checks Shift and Ctrl by hand in {@link #keyMatches}).
     */
    KeyMapping keyMapping(String name, int defaultKey, Modifier modifier, String category);

    default KeyMapping keyMapping(String name, int defaultKey, boolean shift, String category) {
        return keyMapping(name, defaultKey, shift ? Modifier.SHIFT : Modifier.NONE, category);
    }

    /**
     * True if the key event matches the mapping, its modifier and its context. {@code modifiers}
     * are the GLFW modifier bits of the event (not the keyboard's state now: the same for a real
     * key and for the test client's synthetic one).
     */
    boolean keyMatches(KeyMapping key, int keyCode, int scanCode, int modifiers);

    /** The key a mapping is bound to now (the player may have changed it). */
    InputConstants.Key boundKey(KeyMapping key);

    /** Left edge of the container's background (vanilla keeps it protected). */
    int guiLeft(AbstractContainerScreen<?> screen);

    /** Top edge of the container's background. */
    int guiTop(AbstractContainerScreen<?> screen);

    /** Width of the container's background. */
    int guiWidth(AbstractContainerScreen<?> screen);

    /** True for a loader's custom ingredient type, whose item list may not be complete. */
    boolean isCustomIngredient(Ingredient ingredient);

    /** False if there is no settings screen (the book then has no settings button). */
    default boolean hasConfigScreen() {
        return true;
    }

    /** Opens the mod's settings screen, or does nothing if the loader has none. */
    void openConfigScreen(Screen parent);

    /** Adapters for the storage mods that are loaded (AE2, Refined Storage, ...). */
    List<NetworkStock> storageAdapters();

    // ---- holder

    final class Holder {
        private static @Nullable Platform instance;

        private Holder() {
        }
    }

    static void set(Platform platform) {
        Holder.instance = platform;
    }

    static Platform get() {
        Platform p = Holder.instance;
        if (p == null) {
            throw new IllegalStateException("Fast Craft Book: no platform installed");
        }
        return p;
    }

    /** True once a loader module installed its platform (false in headless unit tests). */
    static boolean installed() {
        return Holder.instance != null;
    }
}
