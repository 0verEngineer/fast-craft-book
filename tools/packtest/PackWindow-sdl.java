package org.overengineer.fastcraftbook.devtest;

import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_Rect;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;

/**
 * Throwaway pack-test driver for 26.3 (SDL3 windows instead of GLFW): keeps the game window on the secondary monitor
 * (see WindowMixin). Unlike the GLFW variant it cannot create the window hidden: the game creates it in its own code
 * and the driver only moves it right after the constructor, so it may show on the primary monitor for a moment
 * (the window guard's abort watch would stop the run). Not yet run in a real pack.
 */
public final class PackWindow {
    // far outside any monitor arrangement, but not -32000 (where Windows parks minimized windows)
    private static final int OFF_DESKTOP = -20000;
    private static int frames;

    private PackWindow() {
    }

    /** The GLFW variant sets window hints here; an SDL3 window has none to set before it exists. */
    public static void hints() {
        System.out.println("[fcbpack] SDL3 window: no hints, the window is placed after it is created");
    }

    /** End of the window's constructor. */
    public static void placeAndShow(long window) {
        if (window == 0) {
            System.out.println("[fcbpack] no window at constructor end");
            return;
        }
        place(window);
        // the window took the focus when it was created: a window that is not focusable does not take it again when shown
        SDLVideo.SDL_SetWindowFocusable(window, false);
        SDLVideo.SDL_HideWindow(window);
        place(window);
        SDLVideo.SDL_ShowWindow(window);
        System.out.println("[fcbpack] window placed and shown");
    }

    /** Puts the window on the first non-primary display, or far off the desktop without one. */
    public static void place(long window) {
        int primary = SDLVideo.SDL_GetPrimaryDisplay();
        IntBuffer displays = SDLVideo.SDL_GetDisplays();
        if (displays != null) {
            try (SDL_Rect bounds = SDL_Rect.malloc()) {
                for (int i = 0; i < displays.limit(); i++) {
                    int display = displays.get(i);
                    if (display == primary || !SDLVideo.SDL_GetDisplayBounds(display, bounds)) {
                        continue;
                    }
                    SDLVideo.SDL_SetWindowPosition(window, bounds.x() + 60, bounds.y() + 80);
                    System.out.println("[fcbpack] window moved to display " + i + " at " + (bounds.x() + 60) + "," + (bounds.y() + 80));
                    return;
                }
            }
        }
        SDLVideo.SDL_SetWindowPosition(window, OFF_DESKTOP, OFF_DESKTOP);
        System.out.println("[fcbpack] no secondary display, window parked off the desktop");
    }

    /** Every frame: if anything moved the window back onto the primary display, move it away again. */
    public static void recheck(long window) {
        if (window == 0 || ++frames % 10 != 0) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush(); SDL_Rect bounds = SDL_Rect.malloc()) {
            if (!SDLVideo.SDL_GetDisplayBounds(SDLVideo.SDL_GetPrimaryDisplay(), bounds)) {
                return;
            }
            IntBuffer x = stack.mallocInt(1);
            IntBuffer y = stack.mallocInt(1);
            IntBuffer w = stack.mallocInt(1);
            IntBuffer h = stack.mallocInt(1);
            SDLVideo.SDL_GetWindowPosition(window, x, y);
            SDLVideo.SDL_GetWindowSize(window, w, h);
            int cx = x.get(0) + w.get(0) / 2;
            int cy = y.get(0) + h.get(0) / 2;
            if (cx >= bounds.x() && cx < bounds.x() + bounds.w() && cy >= bounds.y() && cy < bounds.y() + bounds.h()) {
                System.out.println("[fcbpack] window was back on the primary display at " + x.get(0) + "," + y.get(0));
                place(window);
            }
        }
    }
}
