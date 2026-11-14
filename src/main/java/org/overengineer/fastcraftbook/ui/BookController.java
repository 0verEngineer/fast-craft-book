package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.FastCraftBook;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.feature.GhostRecipeFiller;

import java.util.List;

/**
 * Glue between NeoForge screen events and the {@link BookPanel} (plan 6.2). Attaches to every
 * {@link AbstractContainerScreen} through events only: no mixin, no widget inside the host
 * screen, no change to its position. Input over the panel is consumed and cancelled so the
 * host never sees it (e.g. no item drop when clicking outside the host GUI).
 */
public final class BookController {
    private static @Nullable BookPanel panel;
    // the last mouse press went to the panel: its release and drags belong to the panel too
    private static boolean pressConsumed;

    private BookController() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(BookController::onInit);
        NeoForge.EVENT_BUS.addListener(BookController::onRender);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BookController::onMouse);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BookController::onMouseReleased);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BookController::onMouseDragged);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BookController::onScroll);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BookController::onKey);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BookController::onChar);
        NeoForge.EVENT_BUS.addListener(BookController::onClosing);
    }

    public static @Nullable BookPanel panel() {
        return panel;
    }

    /** JEI keeps its overlay out of these areas. */
    public static List<Rect2i> exclusionAreas() {
        BookPanel p = panel;
        return p == null || p.screen() != Minecraft.getInstance().screen ? List.of() : p.exclusionAreas();
    }

    private static boolean applicable(Screen screen) {
        return screen instanceof AbstractContainerScreen<?>
                && !(screen instanceof CreativeModeInventoryScreen)
                && FastCraftBookConfig.bool(FastCraftBookConfig.ENABLE_BOOK);
    }

    private static void onInit(ScreenEvent.Init.Post e) {
        Screen screen = e.getScreen();
        if (!applicable(screen)) {
            if (!(screen instanceof AbstractContainerScreen<?>)) {
                return; // e.g. JEI's recipe screen on top keeps the panel for when we come back
            }
            panel = null;
            return;
        }
        AbstractContainerScreen<?> acs = (AbstractContainerScreen<?>) screen;
        BookPanel p = panel;
        if (p != null && p.screen() == acs) {
            // resize, or back from JEI / the settings screen where options may have changed
            p.invalidate();
            return;
        }
        panel = new BookPanel(acs);
    }

    private static @Nullable BookPanel current(Screen screen) {
        BookPanel p = panel;
        return p != null && p.screen() == screen ? p : null;
    }

    private static void onRender(ScreenEvent.Render.Post e) {
        BookPanel p = current(e.getScreen());
        if (p != null) {
            p.render(e.getGuiGraphics(), e.getMouseX(), e.getMouseY());
        }
    }

    private static void onMouse(ScreenEvent.MouseButtonPressed.Pre e) {
        BookPanel p = current(e.getScreen());
        pressConsumed = p != null && p.mouseClicked(e.getMouseX(), e.getMouseY(), e.getButton());
        if (pressConsumed) {
            e.setCanceled(true);
        }
    }

    private static void onMouseReleased(ScreenEvent.MouseButtonReleased.Pre e) {
        if (pressConsumed && current(e.getScreen()) != null) {
            e.setCanceled(true);
        }
        pressConsumed = false;
    }

    private static void onMouseDragged(ScreenEvent.MouseDragged.Pre e) {
        if (pressConsumed && current(e.getScreen()) != null) {
            e.setCanceled(true);
        }
    }

    private static void onScroll(ScreenEvent.MouseScrolled.Pre e) {
        BookPanel p = current(e.getScreen());
        if (p != null && p.mouseScrolled(e.getMouseX(), e.getMouseY(), e.getScrollDeltaY())) {
            e.setCanceled(true);
        }
    }

    private static void onKey(ScreenEvent.KeyPressed.Pre e) {
        BookPanel p = current(e.getScreen());
        if (p != null && p.keyPressed(e.getKeyCode(), e.getScanCode(), e.getModifiers())) {
            e.setCanceled(true);
        }
    }

    private static void onChar(ScreenEvent.CharacterTyped.Pre e) {
        BookPanel p = current(e.getScreen());
        if (p != null && p.charTyped(e.getCodePoint(), e.getModifiers())) {
            e.setCanceled(true);
        }
    }

    private static void onClosing(ScreenEvent.Closing e) {
        BookPanel p = current(e.getScreen());
        if (p != null) {
            p.savePosition();
            GhostRecipeFiller.clear();
            Minecraft mc = Minecraft.getInstance();
            // keep the panel object if a non-container screen (JEI, settings) opens on top;
            // a new container screen replaces it in onInit
            if (mc.player == null) {
                panel = null;
            }
        }
    }

    static void openSettings(AbstractContainerScreen<?> parent) {
        ModList.get().getModContainerById(FastCraftBook.MOD_ID).ifPresent(container ->
                Minecraft.getInstance().setScreen(new ConfigurationScreen(container, parent)));
    }

    /** Client tick: back in the game, the panel and its screen, menu and level can go. */
    public static void tick(Minecraft mc) {
        if (mc.screen == null && panel != null) {
            panel = null;
            pressConsumed = false;
        }
    }

    /** Disconnect: drop the panel and with it the reference to the last screen. */
    public static void reset() {
        panel = null;
    }

    /** Called when the index changed or config was reloaded. */
    public static void invalidate() {
        BookPanel p = panel;
        if (p != null) {
            p.invalidate();
        }
    }
}
