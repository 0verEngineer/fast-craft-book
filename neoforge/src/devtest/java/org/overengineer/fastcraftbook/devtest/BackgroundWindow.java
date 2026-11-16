package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.overengineer.fastcraftbook.Diagnostics;

/**
 * Dev only: keeps the automated test client out of the way of the person at the computer.
 *
 * <ul>
 *   <li>The window is moved to a secondary monitor as soon as it exists; without one it is
 *       minimized ({@code -Dfastcraftbook.devtest.window=minimize} forces that,
 *       {@code =keep} leaves the window alone).</li>
 *   <li>The window gives the focus back and always counts as inactive, so Minecraft never
 *       captures the mouse; the scenario clicks through events, not the real mouse.</li>
 *   <li>The game keeps running without focus ({@code pauseOnLostFocus=false}).</li>
 * </ul>
 * Screenshots read the game's own framebuffer and work on any monitor.
 */
@EventBusSubscriber(modid = "fastcraftbook_devtest", value = Dist.CLIENT)
public final class BackgroundWindow {
    private static final String MODE = System.getProperty("fastcraftbook.devtest.window", "auto");
    private static boolean placed;

    private BackgroundWindow() {
    }

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre e) {
        if (DevTest.SCENARIO == null) {
            return;
        }
        // Minecraft grabs the mouse only while its window is active: keep it inactive
        Minecraft.getInstance().setWindowActive(false);
        if (placed) {
            return;
        }
        placed = true;
        Minecraft mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (MODE.equals("keep")) {
            return;
        }
        long window = mc.getWindow().getWindow();
        if (!MODE.equals("minimize") && moveToSecondaryMonitor(window)) {
            giveFocusBack(window);
            return;
        }
        GLFW.glfwIconifyWindow(window);
        Diagnostics.LOG.info("[devtest] no secondary monitor, test window minimized");
    }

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
    @SubscribeEvent
    static void onTick(ClientTickEvent.Post e) {
        if (DevTest.SCENARIO == null) {
            return;
        }
        release();
    }

    @SubscribeEvent
    static void onTickPre(ClientTickEvent.Pre e) {
        if (DevTest.SCENARIO != null) {
            release();
        }
    }

    private static void release() {
        Minecraft mc = Minecraft.getInstance();
        mc.setWindowActive(false);
        if (mc.mouseHandler.isMouseGrabbed()) {
            mc.mouseHandler.releaseMouse();
        }
    }
}
