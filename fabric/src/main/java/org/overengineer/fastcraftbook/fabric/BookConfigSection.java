package org.overengineer.fastcraftbook.fabric;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import org.overengineer.fastcraftbook.ui.DiagnosticsButton;
import org.overengineer.fastcraftbook.ui.LayoutResetButton;
import org.overengineer.fastcraftbook.ui.RegenerateButton;

import java.util.Collection;
import java.util.List;

/** The book's settings page: Forge Config API Port's generated one plus the regenerate and copy diagnostics buttons at the end. */
final class BookConfigSection extends ConfigurationScreen.ConfigurationSectionScreen {
    BookConfigSection(Screen parent, ModConfig.Type type, ModConfig modConfig, Component title) {
        super(parent, type, modConfig, title);
    }

    @Override
    protected Collection<? extends Element> createSyntheticValues() {
        return List.of(new Element(Component.translatable(RegenerateButton.LABEL),
                        Component.translatable(RegenerateButton.TOOLTIP), RegenerateButton.create(), false),
                new Element(Component.translatable(LayoutResetButton.LABEL),
                        Component.translatable(LayoutResetButton.TOOLTIP), LayoutResetButton.create(), false),
                new Element(Component.translatable(DiagnosticsButton.LABEL),
                        Component.translatable(DiagnosticsButton.TOOLTIP), DiagnosticsButton.create(), false));
    }
}
