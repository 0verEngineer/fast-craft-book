package org.overengineer.fastcraftbook.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.compat.NetworkStock;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookSettingsScreen;
import org.overengineer.fastcraftbook.ui.Keys;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * {@link Platform} on Fabric. The container's position comes from fields that the access
 * widener ({@code fastcraftbook.accesswidener}) opens; key modifiers do not exist on Fabric, so a
 * Shift or Ctrl mapping checks the modifier by hand.
 */
final class FabricPlatform implements Platform {
    private final java.util.Map<KeyMapping, Modifier> modifierKeys = new IdentityHashMap<>();

    @Override
    public String loader() {
        return "fabric";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public @Nullable String modName(String modId) {
        return FabricLoader.getInstance().getModContainer(modId).map(c -> c.getMetadata().getName()).orElse(null);
    }

    @Override
    public List<String> modVersions() {
        return FabricLoader.getInstance().getAllMods().stream()
                .map(m -> m.getMetadata().getId() + "@" + m.getMetadata().getVersion().getFriendlyString())
                .toList();
    }

    @Override
    public Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public KeyMapping keyMapping(String name, int defaultKey, Modifier modifier, String category) {
        KeyMapping key = new KeyMapping(name, InputConstants.Type.KEYSYM, defaultKey, category);
        if (modifier != Modifier.NONE) {
            modifierKeys.put(key, modifier);
        }
        return key;
    }

    @Override
    public boolean keyMatches(KeyMapping key, int keyCode, int scanCode, int modifiers) {
        if (!key.matches(keyCode, scanCode)) {
            return false;
        }
        return Keys.held(modifierKeys.getOrDefault(key, Modifier.NONE), modifiers);
    }

    @Override
    public InputConstants.Key boundKey(KeyMapping key) {
        return KeyBindingHelper.getBoundKeyOf(key);
    }

    @Override
    public int guiLeft(AbstractContainerScreen<?> screen) {
        return screen.leftPos;
    }

    @Override
    public int guiTop(AbstractContainerScreen<?> screen) {
        return screen.topPos;
    }

    @Override
    public int guiWidth(AbstractContainerScreen<?> screen) {
        return screen.imageWidth;
    }

    @Override
    public boolean isCustomIngredient(Ingredient ingredient) {
        return ingredient.getCustomIngredient() != null;
    }

    @Override
    public void openConfigScreen(Screen parent) {
        // Forge Config API Port 8 (1.20.1) has no generic config screen: the book's own one (config file, regenerate)
        Minecraft.getInstance().setScreen(new BookSettingsScreen(parent));
    }

    @Override
    public List<NetworkStock> storageAdapters() {
        List<NetworkStock> list = new ArrayList<>();
        // of the storage mods only AE2 has a Fabric version for 1.20.1
        if (isModLoaded("ae2")) {
            try {
                list.add(new org.overengineer.fastcraftbook.fabric.compat.Ae2Stock());
            } catch (LinkageError e) {
                // a version with a different API: the integration is simply off
            }
        }
        return list;
    }
}
