package org.overengineer.fastcraftbook.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.compat.NetworkStock;
import org.overengineer.fastcraftbook.neoforge.compat.SophisticatedStock;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.Keys;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** {@link Platform} on NeoForge. */
final class NeoForgePlatform implements Platform {
    private final ModContainer container;

    NeoForgePlatform(ModContainer container) {
        this.container = container;
    }

    @Override
    public String loader() {
        return "neoforge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get() != null && ModList.get().isLoaded(modId);
    }

    @Override
    public @Nullable String modName(String modId) {
        return ModList.get().getModContainerById(modId).map(c -> c.getModInfo().getDisplayName()).orElse(null);
    }

    @Override
    public List<String> modVersions() {
        return ModList.get().getMods().stream().map(m -> m.getModId() + "@" + m.getVersion()).toList();
    }

    @Override
    public Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public KeyMapping.Category keyCategory(net.minecraft.resources.Identifier id) {
        return new KeyMapping.Category(id); // registered in RegisterKeyMappingsEvent
    }

    @Override
    public KeyMapping keyMapping(String name, int defaultKey, Modifier modifier, KeyMapping.Category category) {
        KeyModifier km = switch (modifier) {
            case NONE -> KeyModifier.NONE;
            case SHIFT -> KeyModifier.SHIFT;
            case CONTROL -> KeyModifier.CONTROL;
        };
        return new KeyMapping(name, KeyConflictContext.GUI, km, InputConstants.Type.KEYBOARD, defaultKey, category);
    }

    @Override
    public boolean keyMatches(KeyMapping key, int keyCode, int scanCode, int modifiers) {
        InputConstants.Key pressed = InputConstants.getKey(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0));
        KeyModifier needed = key.getKeyModifier();
        if (needed == KeyModifier.NONE) {
            return key.isActiveAndMatches(pressed);
        }
        // the event's own modifier bits, not the keyboard's state now (the test client's keys are synthetic)
        Modifier m = needed == KeyModifier.CONTROL ? Modifier.CONTROL : Modifier.SHIFT;
        return key.getKey().equals(pressed) && key.getKeyConflictContext().isActive() && Keys.held(m, modifiers);
    }

    @Override
    public InputConstants.Key boundKey(KeyMapping key) {
        return key.getKey();
    }

    @Override
    public int guiLeft(AbstractContainerScreen<?> screen) {
        return screen.getLeftPos();
    }

    @Override
    public int guiTop(AbstractContainerScreen<?> screen) {
        return screen.getTopPos();
    }

    @Override
    public int guiWidth(AbstractContainerScreen<?> screen) {
        return screen.getImageWidth();
    }

    @Override
    public boolean isCustomIngredient(Ingredient ingredient) {
        return ingredient.isCustom();
    }

    @Override
    public void openConfigScreen(Screen parent) {
        Minecraft.getInstance().gui.setScreen(new ConfigurationScreen(container, parent, BookConfigSection::new));
    }

    @Override
    public List<NetworkStock> storageAdapters() {
        List<NetworkStock> list = new ArrayList<>();
        // Mekanism has no 26.1.2 build
        add(list, "ae2", () -> new org.overengineer.fastcraftbook.neoforge.compat.Ae2Stock());
        add(list, "refinedstorage", () -> new org.overengineer.fastcraftbook.compat.RefinedStorageStock());
        add(list, "sophisticatedcore", () -> new SophisticatedStock());
        add(list, "travelersbackpack", () -> new org.overengineer.fastcraftbook.neoforge.compat.TravelersBackpackStock());
        return list;
    }

    private void add(List<NetworkStock> list, String modId, Supplier<NetworkStock> factory) {
        if (isModLoaded(modId)) {
            try {
                list.add(factory.get());
            } catch (LinkageError e) {
                // a version with a different API: the integration is simply off
            }
        }
    }
}
