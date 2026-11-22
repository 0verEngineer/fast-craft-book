package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.overengineer.fastcraftbook.DiagnosticsReport;

/**
 * The "copy diagnostics" button next to "regenerate recipe data" at the end of the settings: puts
 * {@link DiagnosticsReport} on the clipboard for a bug report.
 */
public final class DiagnosticsButton {
    public static final String LABEL = "fastcraftbook.configuration.diagnostics";
    public static final String BUTTON = "fastcraftbook.configuration.diagnostics.button";
    public static final String DONE = "fastcraftbook.configuration.diagnostics.done";
    public static final String TOOLTIP = "fastcraftbook.configuration.diagnostics.tooltip";

    private DiagnosticsButton() {
    }

    public static Button create() {
        return Button.builder(Component.translatable(BUTTON), b -> {
                    DiagnosticsReport.copy();
                    b.setMessage(Component.translatable(DONE));
                })
                .width(Button.DEFAULT_WIDTH)
                .tooltip(Tooltip.create(Component.translatable(TOOLTIP)))
                .build();
    }
}
