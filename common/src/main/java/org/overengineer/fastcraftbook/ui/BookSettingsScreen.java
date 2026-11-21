package org.overengineer.fastcraftbook.ui;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.platform.Platform;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The book's own settings screen on 1.20.1, where neither Forge nor Forge Config API Port 8 has a
 * generic one: the options stay in the config file (a button opens it), and at the bottom the
 * "regenerate recipe data" button.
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

        Button regenerate = RegenerateButton.create();
        int labelWidth = font.width(Component.translatable(RegenerateButton.LABEL));
        int rowWidth = labelWidth + 10 + regenerate.getWidth();
        regenerate.setPosition(width / 2 - rowWidth / 2 + labelWidth + 10, height - 56);
        addRenderableWidget(regenerate);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - Button.DEFAULT_WIDTH / 2, height - 28, Button.DEFAULT_WIDTH, Button.DEFAULT_HEIGHT)
                .build());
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
        Component label = Component.translatable(RegenerateButton.LABEL);
        int labelWidth = font.width(label);
        int rowWidth = labelWidth + 10 + Button.DEFAULT_WIDTH;
        g.drawString(font, label, width / 2 - rowWidth / 2, height - 56 + (Button.DEFAULT_HEIGHT - font.lineHeight) / 2 + 1, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
