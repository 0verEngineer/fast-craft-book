package org.overengineer.fastcraftbook.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.Nullable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.feature.GhostRecipeFiller;

import java.util.List;

/**
 * Glue between the loader's screen events and the {@link BookPanel} (plan 6.2). The loader modules
 * call the {@code on*} hooks; a hook returning true means the event is consumed (cancelled). Attaches to every
 * {@link AbstractContainerScreen} through events only: no mixin, no widget inside the host
 * screen, no change to its position. Input over the panel is consumed and cancelled so the
 * host never sees it (e.g. no item drop when clicking outside the host GUI).
 */
public final class BookController {
    private static @Nullable BookPanel panel;
    // the last mouse press went to the panel: its release and drags belong to the panel too
    private static boolean pressConsumed;
    // frames the current panel's screen rendered (devtest: frames in which the book could have drawn)
    private static int hostFrames;
    // for the diagnostics report: what the book did on the last container screen
    private static String lastScreen = "no container screen yet";

    private BookController() {
    }

    public static @Nullable BookPanel panel() {
        return panel;
    }

    /** JEI keeps its overlay out of these areas. */
    public static List<Rect2i> exclusionAreas() {
        BookPanel p = panel;
        return p == null || p.screen() != Minecraft.getInstance().gui.screen() ? List.of() : p.exclusionAreas();
    }

    private static boolean applicable(Screen screen) {
        return screen instanceof AbstractContainerScreen<?>
                && !(screen instanceof CreativeModeInventoryScreen)
                && FastCraftBookConfig.bool(FastCraftBookConfig.ENABLE_BOOK);
    }

    /** After a screen was initialised (also on resize). */
    public static void onInit(Screen screen) {
        if (!applicable(screen)) {
            if (!(screen instanceof AbstractContainerScreen<?>)) {
                return; // e.g. JEI's recipe screen on top keeps the panel for when we come back
            }
            lastScreen = screen.getClass().getName() + ": no book, "
                    + (FastCraftBookConfig.bool(FastCraftBookConfig.ENABLE_BOOK) ? "creative inventory" : "enableBook=false");
            if (org.overengineer.fastcraftbook.Diagnostics.trace()) {
                org.overengineer.fastcraftbook.Diagnostics.traceThrottled("screen " + screen.getClass().getName(),
                        "screen {} opened: no book ({})", screen.getClass().getName(),
                        FastCraftBookConfig.bool(FastCraftBookConfig.ENABLE_BOOK) ? "creative inventory" : "enableBook=false");
            }
            panel = null;
            return;
        }
        AbstractContainerScreen<?> acs = (AbstractContainerScreen<?>) screen;
        BookPanel p = panel;
        if (p != null && p.screen() == acs) {
            // resize, or back from JEI / the settings screen where options may have changed
            p.ensureLayout();
            p.invalidate();
            return;
        }
        if (org.overengineer.fastcraftbook.Diagnostics.trace()) {
            org.overengineer.fastcraftbook.Diagnostics.traceThrottled("screen " + screen.getClass().getName(),
                    "screen {} opened (menu {}): book attached", screen.getClass().getName(), acs.getMenu().getClass().getName());
        }
        panel = new BookPanel(acs);
        hostFrames = 0;
    }

    /** The panel of this screen, or null; also null where the book has nothing (no station): no drawing, no input. */
    private static @Nullable BookPanel current(Screen screen) {
        BookPanel p = panel;
        if (p == null || p.screen() != screen || !p.hasStation()) {
            return null;
        }
        p.ensureLayout();
        return p;
    }

    /** For the diagnostics report: what is, or was, of the book on the last container screen and why. */
    public static String describeLast() {
        BookPanel p = panel;
        return p != null ? p.describe() : lastScreen;
    }

    /**
     * After the screen's background, before its contents: the side panel draws here, so the
     * host's slots, the item on the cursor and every tooltip (their own strata) stay above it.
     */
    public static void onRenderBackground(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        BookPanel p = current(screen);
        if (p != null) {
            p.render(g, mouseX, mouseY, false);
        }
    }

    /** After the screen rendered: the fullscreen book draws here, above everything. */
    public static void onRender(Screen screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        BookPanel p = panel;
        Minecraft mc = Minecraft.getInstance();
        if ((p == null || p.screen() != screen) && mc.gui.screen() == screen && mc.player != null && applicable(screen)) {
            onInit(screen); // a screen whose initialisation never reached us
            p = panel;
        }
        if (p != null && p.screen() == screen) {
            hostFrames++;
        }
        p = current(screen);
        if (p != null) {
            p.render(g, mouseX, mouseY, true);
        }
    }

    /** Frames the current panel's screen rendered since it opened, book or not (devtest). */
    public static int debugHostFrames() {
        return hostFrames;
    }

    /** Before the screen handles a mouse press; true = consumed. */
    public static boolean onMousePressed(Screen screen, double mouseX, double mouseY, int button) {
        org.overengineer.fastcraftbook.feature.InstantCraftManager.playerInput();
        BookPanel p = current(screen);
        pressConsumed = p != null && p.mouseClicked(mouseX, mouseY, button);
        if (!pressConsumed) {
            org.overengineer.fastcraftbook.feature.StackCrafter.hostPressed();
        }
        return pressConsumed;
    }

    /** Before the screen handles a mouse release; true = consumed (the press went to the book). */
    public static boolean onMouseReleased(Screen screen) {
        BookPanel p = current(screen);
        if (pressConsumed && p != null) {
            p.mouseReleased();
            return true;
        }
        pressConsumed = false;
        return false;
    }

    /** Before the screen handles a drag; true = consumed. */
    public static boolean onMouseDragged(Screen screen) {
        if (pressConsumed && current(screen) != null) {
            return true;
        }
        return false;
    }

    /** Before the screen handles a scroll; true = consumed. */
    public static boolean onScroll(Screen screen, double mouseX, double mouseY, double deltaY) {
        BookPanel p = current(screen);
        if (p != null && p.mouseScrolled(mouseX, mouseY, deltaY)) {
            return true;
        }
        return false;
    }

    /** Before the screen handles a key press; true = consumed. */
    public static boolean onKey(Screen screen, int keyCode, int scanCode, int modifiers) {
        org.overengineer.fastcraftbook.feature.InstantCraftManager.playerInput();
        BookPanel p = current(screen);
        if (p != null && p.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return false;
    }

    /**
     * Whether the book's search field of this screen has the keyboard focus. Fabric's loader glue focuses its
     * character forwarder while it does (after the search key and after the screen was initialised again), because
     * Fabric API has no event for typed characters.
     */
    public static boolean searchFocused(Screen screen) {
        BookPanel p = current(screen);
        return p != null && p.searchFocused();
    }

    /** Before the screen handles a typed character; true = consumed. */
    public static boolean onChar(Screen screen, int codePoint, int modifiers) {
        BookPanel p = current(screen);
        if (p != null && p.charTyped(codePoint, modifiers)) {
            return true;
        }
        return false;
    }

    /** A screen is about to close. */
    public static void onClosing(Screen screen) {
        BookPanel p = panel;
        if (p != null && p.screen() == screen) {
            lastScreen = p.describe();
        }
        p = current(screen);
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
        Platform.get().openConfigScreen(parent);
    }

    /** Client tick: back in the game, the panel and its screen, menu and level can go. */
    public static void tick(Minecraft mc) {
        if (mc.gui.screen() == null && panel != null) {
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
