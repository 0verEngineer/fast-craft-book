package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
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
            GLFW.glfwSetWindowPos(window, OFF_DESKTOP, OFF_DESKTOP);
            giveFocusBack(window);
            Diagnostics.LOG.info("[devtest] no secondary monitor, test window moved off the desktop");
            return;
        }
        GLFW.glfwIconifyWindow(window);
        Diagnostics.LOG.info("[devtest] test window minimized");
    }

    // far outside any monitor arrangement, but not -32000 (where Windows parks minimized windows)
    private static final int OFF_DESKTOP = -20000;

    /**
     * The window took the focus when it was created. Hiding it hands the focus back to the
     * previously active window; showing it again with FOCUS_ON_SHOW off does not take it again.
     */
    private static void giveFocusBack(long window) {
        GLFW.glfwSetWindowAttrib(window, GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
        GLFW.glfwHideWindow(window);
        GLFW.glfwShowWindow(window);
    }

    private static boolean moveToSecondaryMonitor(long window) {
        long primary = GLFW.glfwGetPrimaryMonitor();
        PointerBuffer monitors = GLFW.glfwGetMonitors();
        if (monitors == null) {
            return false;
        }
        for (int i = 0; i < monitors.limit(); i++) {
            long monitor = monitors.get(i);
            if (monitor == primary) {
                continue;
            }
            int[] mx = new int[1];
            int[] my = new int[1];
            GLFW.glfwGetMonitorPos(monitor, mx, my);
            GLFW.glfwSetWindowPos(window, mx[0] + 40, my[0] + 60);
            Diagnostics.LOG.info("[devtest] test window moved to monitor {} at {},{}", i, mx[0], my[0]);
            return true;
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
