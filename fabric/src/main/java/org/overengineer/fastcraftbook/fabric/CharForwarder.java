package org.overengineer.fastcraftbook.fabric;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.overengineer.fastcraftbook.ui.BookController;

/**
 * Fabric API has no event for typed characters (NeoForge has {@code ScreenEvent.CharacterTyped}).
 * Without mixins, the book's search field gets them through this invisible, zero-size child of the
 * host screen: a click into the book focuses it, and the screen hands it the characters while it
 * is focused. Clicking another widget of the host screen takes the focus away as usual.
 */
final class CharForwarder extends AbstractWidget {
    private final Screen screen;

    CharForwarder(Screen screen) {
        super(0, 0, 0, 0, Component.empty());
        this.screen = screen;
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        return BookController.onChar(screen, event.codepoint(), 0);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        return false; // Enter and Space must not "click" this widget (a sound); the book gets keys from the screen event
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // invisible
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        // nothing to narrate
    }
}
