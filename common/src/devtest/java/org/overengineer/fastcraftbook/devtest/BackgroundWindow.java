package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_Rect;
import org.overengineer.fastcraftbook.Diagnostics;

/**
 * Dev only: keeps the automated test client out of the way of the person at the computer.
 *
 * <ul>
 *   <li>The window is moved to a secondary monitor as soon as it exists; without one it is
 *       moved off the desktop ({@code -Dfastcraftbook.devtest.window=minimize} minimizes it
 *       instead, {@code =keep} leaves the window alone). Not minimized by default: since 1.21.2 a
 *       minimized game runs at 10 fps, and its window size is 0, so the scenario's hover (a GUI
 *       position scaled by the window size) cannot work there.</li>
 *   <li>The window gives the focus back and always counts as inactive, so Minecraft never
 *       captures the mouse; the scenario clicks through events, not the real mouse.</li>
 *   <li>The game keeps running without focus ({@code pauseOnLostFocus=false}).</li>
 * </ul>
 * Screenshots read the game's own framebuffer and work on any monitor.
 */
public final class BackgroundWindow {
    private static final String MODE = System.getProperty("fastcraftbook.devtest.window", "auto");
    private static boolean placed;

    private BackgroundWindow() {
    }

    /** Before every frame (the loader glue calls this). */
    public static void onFrame() {
        if (DevTest.SCENARIO == null) {
            return;
        }
        // Minecraft grabs the mouse only while its window is active: keep it inactive
        setInactive(Minecraft.getInstance());
        if (placed) {
            return;
        }
        placed = true;
        Minecraft mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (MODE.equals("keep")) {
            return;
        }
        long window = mc.getWindow().handle();
        if (!MODE.equals("minimize") && moveToSecondaryMonitor(window)) {
            giveFocusBack(window);
            return;
        }
        if (!MODE.equals("minimize")) {
            SDLVideo.SDL_SetWindowPosition(window, OFF_DESKTOP, OFF_DESKTOP);
            giveFocusBack(window);
            Diagnostics.LOG.info("[devtest] no secondary monitor, test window moved off the desktop");
            return;
        }
        SDLVideo.SDL_MinimizeWindow(window);
        Diagnostics.LOG.info("[devtest] test window minimized");
    }

    // far outside any monitor arrangement, but not -32000 (where Windows parks minimized windows)
    private static final int OFF_DESKTOP = -20000;

    /**
     * The window took the focus when it was created. Hiding it hands the focus back to the
     * previously active window; a window that is not focusable does not take it again when shown.
     * (26.3: the window is an SDL3 window, no longer GLFW.)
     */
    private static void giveFocusBack(long window) {
        SDLVideo.SDL_SetWindowFocusable(window, false);
        SDLVideo.SDL_HideWindow(window);
        SDLVideo.SDL_ShowWindow(window);
    }

    private static boolean moveToSecondaryMonitor(long window) {
        int primary = SDLVideo.SDL_GetPrimaryDisplay();
        java.nio.IntBuffer displays = SDLVideo.SDL_GetDisplays();
        if (displays == null) {
            return false;
        }
        try (SDL_Rect bounds = SDL_Rect.malloc()) {
            for (int i = 0; i < displays.limit(); i++) {
                int display = displays.get(i);
                if (display == primary || !SDLVideo.SDL_GetDisplayBounds(display, bounds)) {
                    continue;
                }
                SDLVideo.SDL_SetWindowPosition(window, bounds.x() + 40, bounds.y() + 60);
                Diagnostics.LOG.info("[devtest] test window moved to monitor {} at {},{}", i, bounds.x(), bounds.y());
                return true;
            }
        }
        return false;
    }

    /** Never hold the mouse: Minecraft grabs it whenever no screen is open and the window is active. */
    /** End of every client tick. */
    public static void onTick() {
        if (DevTest.SCENARIO == null) {
            return;
        }
        release();
    }

    /** Start of every client tick. */
    public static void onTickPre() {
        if (DevTest.SCENARIO != null) {
            release();
        }
    }

    private static java.lang.reflect.Field focusedField;

    /**
     * Minecraft grabs the mouse only while its window is focused. 26.1 has no setWindowActive any more:
     * the window's focus flag (set by GLFW's focus callback) is cleared directly.
     */
    private static void setInactive(Minecraft mc) {
        try {
            if (focusedField == null) {
                focusedField = com.mojang.blaze3d.platform.Window.class.getDeclaredField("focused");
                focusedField.setAccessible(true);
            }
            focusedField.setBoolean(mc.getWindow(), false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot keep the test window inactive", e);
        }
    }

    private static void release() {
        Minecraft mc = Minecraft.getInstance();
        setInactive(mc);
        if (mc.mouseHandler.isMouseGrabbed()) {
            mc.mouseHandler.releaseMouse();
        }
    }
}
