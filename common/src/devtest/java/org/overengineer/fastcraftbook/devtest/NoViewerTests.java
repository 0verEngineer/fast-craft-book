package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.viewer.Viewers;

/**
 * {@code -Pviewer=none}: no JEI, EMI or REI in the runtime. The game must start, the book must
 * say that a recipe viewer is missing instead of "building the index" forever, and nothing may
 * crash on the way.
 */
final class NoViewerTests {
    private NoViewerTests() {
    }

    static Scenario create() {
        Scenario s = new Scenario();
        s.log("scenario=no-viewer");
        s.step("world loaded", 20 * 60, mc -> mc.player != null && mc.level != null);
        s.sleep(40);
        s.run("no viewer installed", mc -> s.check(!Viewers.anyInstalled() && Viewers.source() == null,
                "no recipe viewer installed or ready"));
        s.run("open crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null);
        s.sleep(10);
        s.run("book shows the hint", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(BookRuntime.index() == null, "no index without a viewer");
            s.check(p.debugIsActive(), "the book is still there (with the hint)");
            s.screenshot(mc, "no-viewer");
            mc.player.closeContainer();
        });
        s.sleep(5);
        LoggingTests.command(s);
        UpdateCheckTests.add(s);
        return s;
    }
}
