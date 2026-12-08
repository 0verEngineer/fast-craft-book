package org.overengineer.fastcraftbook.ui;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.FastCraftBookConfig.LogLevel;
import org.overengineer.fastcraftbook.platform.Platform;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The book's own settings screen on 1.20.1, where neither Forge nor Forge Config API Port 8 has a
 * generic one: the options stay in the config file (a button opens it), except the log level (a
 * cycle button, so a bug report does not need the file), and at the bottom the "regenerate recipe
 * data" and "copy diagnostics" buttons.
 */
public final class BookSettingsScreen extends Screen {
    private static final String CONFIG_FILE = "fastcraftbook-client.toml";
    private final @Nullable Screen parent;
    private MultiLineLabel text = MultiLineLabel.EMPTY;

    public BookSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("fastcraftbook.configuration.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        text = MultiLineLabel.create(font, Component.translatable("fastcraftbook.settings.file"), Math.min(width - 40, 320));
        int textBottom = 40 + text.getLineCount() * font.lineHeight;
        addRenderableWidget(Button.builder(Component.translatable("fastcraftbook.settings.open_file"), b -> openConfigFile())
                .bounds(width / 2 - Button.DEFAULT_WIDTH / 2, textBottom + 10, Button.DEFAULT_WIDTH, Button.DEFAULT_HEIGHT)
                .build());
        CycleButton<LogLevel> logLevel = CycleButton.<LogLevel>builder(l -> Component.literal(l.name()))
                .withValues(LogLevel.values())
                .withInitialValue(FastCraftBookConfig.enumValue(FastCraftBookConfig.LOG_LEVEL))
                .create(width / 2 - Button.DEFAULT_WIDTH / 2, textBottom + 34, Button.DEFAULT_WIDTH, Button.DEFAULT_HEIGHT,
                        Component.translatable(LOG_LEVEL), (b, value) -> FastCraftBookConfig.setValue(FastCraftBookConfig.LOG_LEVEL, value));
        logLevel.setTooltip(Tooltip.create(Component.translatable(LOG_LEVEL + ".tooltip")));
        addRenderableWidget(logLevel);

        addRow(LayoutResetButton.LABEL, LayoutResetButton.create(), height - 104);
        addRow(RegenerateButton.LABEL, RegenerateButton.create(), height - 80);
        addRow(DiagnosticsButton.LABEL, DiagnosticsButton.create(), height - 56);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - Button.DEFAULT_WIDTH / 2, height - 28, Button.DEFAULT_WIDTH, Button.DEFAULT_HEIGHT)
                .build());
    }

    private static final String LOG_LEVEL = "fastcraftbook.configuration.logLevel";

    /** Width of the wider row label: both rows share one column of buttons. */
    private int labelColumn() {
        return Math.max(Math.max(font.width(Component.translatable(RegenerateButton.LABEL)),
                font.width(Component.translatable(LayoutResetButton.LABEL))), font.width(Component.translatable(DiagnosticsButton.LABEL)));
    }

    /** A button with its label to the left; the rows are centred together, the label is drawn in render. */
    private void addRow(String label, Button button, int y) {
        int column = labelColumn();
        button.setPosition(width / 2 - (column + 10 + Button.DEFAULT_WIDTH) / 2 + column + 10, y);
        addRenderableWidget(button);
    }

    /** The label right-aligned before its button. */
    private void drawRowLabel(GuiGraphics g, String key, int y) {
        Component label = Component.translatable(key);
        int column = labelColumn();
        int x = width / 2 - (column + 10 + Button.DEFAULT_WIDTH) / 2 + column - font.width(label);
        g.drawString(font, label, x, y + (Button.DEFAULT_HEIGHT - font.lineHeight) / 2 + 1, 0xFFFFFF);
    }

    private static void openConfigFile() {
        Path dir = Platform.get().configDir();
        Path file = dir.resolve(CONFIG_FILE);
        Util.getPlatform().openFile((Files.isRegularFile(file) ? file : dir).toFile());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
        text.renderCentered(g, width / 2, 40);
        drawRowLabel(g, LayoutResetButton.LABEL, height - 104);
        drawRowLabel(g, RegenerateButton.LABEL, height - 80);
        drawRowLabel(g, DiagnosticsButton.LABEL, height - 56);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
