package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.overengineer.fastcraftbook.FastCraftBookClient;

/**
 * The "regenerate recipe data" button at the end of the settings: drops the index and its disk
 * cache and builds them again from the recipe viewer. The settings screens are the loaders' own
 * (NeoForge's, or Forge Config API Port's on Fabric); their section screen subclass adds this one.
 */
public final class RegenerateButton {
    public static final String LABEL = "fastcraftbook.configuration.regenerate";
    public static final String BUTTON = "fastcraftbook.configuration.regenerate.button";
    public static final String DONE = "fastcraftbook.configuration.regenerate.done";
    public static final String TOOLTIP = "fastcraftbook.configuration.regenerate.tooltip";

    private RegenerateButton() {
    }

    public static Button create() {
        return Button.builder(Component.translatable(BUTTON), b -> {
                    FastCraftBookClient.regenerateRecipes();
                    b.setMessage(Component.translatable(DONE));
                    b.active = false;
                })
                .width(Button.DEFAULT_WIDTH)
                .tooltip(Tooltip.create(Component.translatable(TOOLTIP)))
                .build();
    }
}
