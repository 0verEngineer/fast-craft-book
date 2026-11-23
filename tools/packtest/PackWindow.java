package org.overengineer.fastcraftbook.devtest;

import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

/** Throwaway pack-test driver: keeps the game window on the secondary monitor (see WindowMixin). */
public final class PackWindow {
    private static int frames;

    private PackWindow() {
    }

    /** Right before the window is created. */
    public static void hints() {
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
        System.out.println("[fcbpack] window hints: hidden, unfocused");
    }

    /** End of the window's constructor. */
    public static void placeAndShow(long window) {
        if (window == 0) {
            System.out.println("[fcbpack] no current window at constructor end");
            return;
        }
        GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
        place(window);
        GLFW.glfwShowWindow(window);
        System.out.println("[fcbpack] window placed and shown");
    }

    /** Puts the window on the first non-primary monitor, or far off-screen without one. */
    public static void place(long window) {
        long primary = GLFW.glfwGetPrimaryMonitor();
        PointerBuffer monitors = GLFW.glfwGetMonitors();
        if (monitors != null) {
            for (int i = 0; i < monitors.limit(); i++) {
                long m = monitors.get(i);
                if (m == primary) continue;
                int[] x = new int[1], y = new int[1];
                GLFW.glfwGetMonitorPos(m, x, y);
                GLFW.glfwSetWindowPos(window, x[0] + 60, y[0] + 80);
                System.out.println("[fcbpack] window moved to monitor " + i + " at " + (x[0] + 60) + "," + (y[0] + 80));
                return;
            }
        }
        GLFW.glfwSetWindowPos(window, -30000, -30000);
        System.out.println("[fcbpack] no secondary monitor, window parked off-screen");
    }

    /** Every frame: if anything moved the window back onto the primary monitor, move it away again. */
    public static void recheck(long window) {
        if (window == 0 || ++frames % 10 != 0) return;
        long primary = GLFW.glfwGetPrimaryMonitor();
        if (primary == 0) return;
        GLFWVidMode mode = GLFW.glfwGetVideoMode(primary);
        if (mode == null) return;
        int[] px = new int[1], py = new int[1], wx = new int[1], wy = new int[1], ww = new int[1], wh = new int[1];
        GLFW.glfwGetMonitorPos(primary, px, py);
        GLFW.glfwGetWindowPos(window, wx, wy);
        GLFW.glfwGetWindowSize(window, ww, wh);
        int cx = wx[0] + ww[0] / 2, cy = wy[0] + wh[0] / 2;
        if (cx >= px[0] && cx < px[0] + mode.width() && cy >= py[0] && cy < py[0] + mode.height()) {
            System.out.println("[fcbpack] window was back on the primary monitor at " + wx[0] + "," + wy[0]);
            place(window);
        }
    }
}
