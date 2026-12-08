package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * The "reset all layouts" button of the settings: forgets the position and size that the move and size buttons of
 * the book gave to individual screen types (kept in the state file), so every screen uses the panel options again.
 */
public final class LayoutResetButton {
    public static final String LABEL = "fastcraftbook.configuration.layouts";
    public static final String BUTTON = "fastcraftbook.configuration.layouts.button";
    public static final String DONE = "fastcraftbook.configuration.layouts.done";
    public static final String TOOLTIP = "fastcraftbook.configuration.layouts.tooltip";

    private LayoutResetButton() {
    }

    public static Button create() {
        return Button.builder(Component.translatable(BUTTON), b -> {
                    BookPanel.resetAllLayouts();
                    b.setMessage(Component.translatable(DONE));
                    b.active = false;
                })
                .width(Button.DEFAULT_WIDTH)
                .tooltip(Tooltip.create(Component.translatable(TOOLTIP)))
                .build();
    }
}
