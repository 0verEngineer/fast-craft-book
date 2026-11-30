package org.overengineer.fastcraftbook.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import fuzs.forgeconfigapiport.fabric.api.v5.client.ConfigScreenFactoryRegistry;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.FastCraftBookClient;
import org.overengineer.fastcraftbook.compat.NetworkStock;
import org.overengineer.fastcraftbook.platform.Platform;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * {@link Platform} on Fabric. The container's position comes from fields that the access
 * widener ({@code fastcraftbook.accesswidener}) opens; key modifiers do not exist on Fabric, so a
 * Shift mapping checks Shift by hand.
 */
final class FabricPlatform implements Platform {
    private final Set<KeyMapping> shiftKeys = Collections.newSetFromMap(new IdentityHashMap<>());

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
    public KeyMapping.Category keyCategory(net.minecraft.resources.Identifier id) {
        return KeyMapping.Category.register(id);
    }

    @Override
    public KeyMapping keyMapping(String name, int defaultKey, boolean shift, KeyMapping.Category category) {
        KeyMapping key = new KeyMapping(name, InputConstants.Type.KEYBOARD, defaultKey, category);
        if (shift) {
            shiftKeys.add(key);
        }
        return key;
    }

    @Override
    public boolean keyMatches(KeyMapping key, int keyCode, int scanCode) {
        if (!key.matches(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0))) {
            return false;
        }
        return !shiftKeys.contains(key) || Minecraft.getInstance().hasShiftDown();
    }

    @Override
    public InputConstants.Key boundKey(KeyMapping key) {
        return KeyMappingHelper.getBoundKeyOf(key);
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
        Minecraft.getInstance().gui.setScreen(new ConfigurationScreen(FastCraftBookClient.MOD_ID, parent, BookConfigSection::new));
    }

    /** Registers the settings screen for Mod Menu (through Forge Config API Port's registry). */
    static void registerConfigScreen() {
        ConfigScreenFactoryRegistry.INSTANCE.register(FastCraftBookClient.MOD_ID, (modId, parent) -> new ConfigurationScreen(modId, parent, BookConfigSection::new));
    }

    @Override
    public List<NetworkStock> storageAdapters() {
        List<NetworkStock> list = new ArrayList<>();
        // AE2, Mekanism and Sophisticated have no Fabric build
        if (isModLoaded("refinedstorage")) {
            try {
                list.add(new org.overengineer.fastcraftbook.compat.RefinedStorageStock());
            } catch (LinkageError e) {
                // a version with a different API: the integration is simply off
            }
        }
        if (isModLoaded("travelersbackpack")) {
            try {
                list.add(new org.overengineer.fastcraftbook.fabric.compat.TravelersBackpackStock());
            } catch (LinkageError e) {
                // a version with a different API: the integration is simply off
            }
        }
        return list;
    }
}
