package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.function.Consumer;

/**
 * Frame time at a crafting table with the book closed, open and fullscreen, batched drawing on
 * and off (logged, not checked: the numbers vary with what else runs on the machine). Frame
 * limit and vsync are lifted for the measurement. "book draws" is the GPU-synced time of the
 * screen's normal-priority render listeners (the book, and JEI's overlay outside fullscreen).
 */
final class FpsTests {
    private FpsTests() {
    }

    static void add(Scenario s) {
        int[] limit = {0};
        boolean[] vsync = {false};
        s.run("fps: setup", mc -> {
            mc.player.closeContainer();
            limit[0] = mc.options.framerateLimit().get();
            vsync[0] = mc.options.enableVsync().get();
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            mc.getWindow().updateVsync(false);
        });
        s.sleep(5);
        s.run("fps: open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("fps: crafting screen", 100, mc -> mc.screen instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        measure(s, "closed", mc -> Scenarios.panel().debugSetOpen(false));
        measure(s, "open", mc -> Scenarios.panel().debugSetOpen(true));
        measure(s, "open unbatched", mc -> BookPanel.debugBatching(false));
        measure(s, "fullscreen unb.", mc -> Scenarios.panel().debugSetFullscreen(true));
        measure(s, "fullscreen", mc -> BookPanel.debugBatching(true));
        s.run("fps: reset", mc -> Scenarios.panel().debugSetFullscreen(false));
        s.run("fps: done", mc -> {
            BookPanel.debugBatching(true); // a step in between that threw would have left it off
            mc.options.framerateLimit().set(limit[0]);
            mc.options.enableVsync().set(vsync[0]);
            mc.getWindow().updateVsync(vsync[0]);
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
            s.log(String.format(java.util.Locale.ROOT, "fps: %-16s %6.1f fps %6.2f ms/frame", name, 1000 / ms, ms));
        });
        s.sleep(40);
        s.run("fps: book time " + name, mc -> {
            DevTest.measureBook = false;
            s.log(String.format(java.util.Locale.ROOT, "fps: %-16s book draws %.3f ms/frame (GPU-synced, %d frames)", name,
                    DevTest.bookNanos / 1e6 / Math.max(1, DevTest.bookFrames), DevTest.bookFrames));
        });
    }
}
