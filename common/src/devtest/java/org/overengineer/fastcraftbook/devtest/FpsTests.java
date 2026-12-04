package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.function.Consumer;

/**
 * Frame time at a crafting table with the book closed, open and fullscreen, batched drawing on
 * and off (logged, not checked: the numbers vary with what else runs on the machine). Frame
 * limit and vsync are lifted for the measurement, and so is the inactivity limit (since 1.21.2
 * the game drops to 30 fps a minute after the last real input, and the test client never gets
 * any: that was the "fullscreen at 30 fps" seen on 1.21.11). The throttle reason is logged with
 * every number; a minimized window is always held at 10 fps. "book draws" is the GPU-synced time of the
 * screen's normal-priority render listeners (the book, and JEI's overlay outside fullscreen).
 */
final class FpsTests {
    private FpsTests() {
    }

    static void add(Scenario s) {
        int[] limit = {0};
        boolean[] vsync = {false};
        Object[] inactivity = {null};
        s.run("fps: setup", mc -> {
            mc.player.closeContainer();
            limit[0] = mc.options.framerateLimit().get();
            vsync[0] = mc.options.enableVsync().get();
            mc.options.framerateLimit().set(260);
            // no Window.updateVsync here (gone in 26.2): setting the option applies it; an fps run measures ~960 fps, not 60
            mc.options.enableVsync().set(false);
            inactivity[0] = mc.options.inactivityFpsLimit().get();
            mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
        });
        s.sleep(5);
        s.run("fps: open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("fps: crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        measure(s, "closed", mc -> Scenarios.panel().debugSetOpen(false));
        measure(s, "open", mc -> Scenarios.panel().debugSetOpen(true));
        measure(s, "fullscreen", mc -> Scenarios.panel().debugSetFullscreen(true));
        s.run("fps: reset", mc -> Scenarios.panel().debugSetFullscreen(false));
        s.run("fps: done", mc -> {
            mc.options.framerateLimit().set(limit[0]);
            mc.options.enableVsync().set(vsync[0]);
            mc.options.inactivityFpsLimit().set((net.minecraft.client.InactivityFpsLimit) inactivity[0]);
            mc.player.closeContainer();
        });
        s.sleep(5);
    }

    private static void measure(Scenario s, String name, Consumer<Minecraft> setup) {
        long[] start = new long[2];
        s.run("fps: " + name, setup);
        s.sleep(10);
        s.run("fps: start " + name, mc -> {
            start[0] = DevTest.frames;
            start[1] = System.nanoTime();
        });
        s.sleep(80);
        s.run("fps: sample " + name, mc -> {
            long frames = DevTest.frames - start[0];
            double ms = (System.nanoTime() - start[1]) / 1e6 / Math.max(1, frames);
            DevTest.bookNanos = 0;
            DevTest.bookFrames = 0;
            DevTest.measureBook = true;
            s.log(String.format(java.util.Locale.ROOT, "fps: %-16s %6.1f fps %6.2f ms/frame (throttle %s)", name, 1000 / ms, ms,
                    mc.getFramerateLimitTracker().getThrottleReason()));
        });
        s.sleep(40);
        s.run("fps: book time " + name, mc -> {
            DevTest.measureBook = false;
            s.log(String.format(java.util.Locale.ROOT, "fps: %-16s book draws %.3f ms/frame (GPU-synced, %d frames)", name,
                    DevTest.bookNanos / 1e6 / Math.max(1, DevTest.bookFrames), DevTest.bookFrames));
        });
    }
}
