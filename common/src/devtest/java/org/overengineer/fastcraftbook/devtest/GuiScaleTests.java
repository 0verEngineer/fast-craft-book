package org.overengineer.fastcraftbook.devtest;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.DiagnosticsReport;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookPanel;

/**
 * M39: the book cannot get lost. The panel adapts to the GUI scale while the screen is open and is back where it was at the
 * old scale, without anything written; the button is on the screen and works whatever is stored, without room beside the
 * container and while there is no index; fullscreen for lack of room ends when there is room; right click on the button
 * and {@code /fastcraftbook resetlayout} reset.
 */
final class GuiScaleTests {
    private GuiScaleTests() {
    }

    private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    private static int[] rect;
    private static long fileTime;

    static void add(Scenario s) {
        s.run("scale: start clean", mc -> {
            PersistentState.get().layouts.clear();
            BookPanel.resetToFactory();
            DevTest.hover(mc, -100, -100);
        });
        open(s, "scale");
        scales(s);
        dragAndScale(s);
        lostPositions(s);
        noRoom(s);
        shiftClick(s);
        vanillaBook(s);
        if (Platform.get().isModLoaded("roughlyenoughitems")) {
            ReiFavoritesTests.add(s);
        } else if (Platform.get().isModLoaded("jei")) {
            JeiBookmarkTests.add(s);
        }
        resets(s);
        withoutIndex(s);
        s.run("scale: end", mc -> {
            BookPanel.debugHostWidth = 0;
            DevTest.setGuiScale(mc, DevTest.GUI_SCALE);
            BookPanel.resetToFactory();
            DevTest.closeContainer(mc);
        });
        s.sleep(5);
        open(s, "scale end"); // the checks after these run at the crafting table
    }

    private static void scales(Scenario s) {
        s.run("scale: at 2", mc -> {
            BookPanel p = Scenarios.panel();
            rect = p.debugPanelRect().clone();
            s.check(p.debugIsActive(), "scale: the book starts open");
            fileTime = LayoutTests.stateFileTime();
        });
        for (int scale : new int[]{3, 1}) {
            s.run("scale: to " + scale, mc -> DevTest.setGuiScale(mc, scale));
            s.waitFrames(4);
            s.run("scale: at " + scale, mc -> {
                BookPanel p = Scenarios.panel();
                s.log("scale " + scale + ": " + mc.gui.screen().width + "x" + mc.gui.screen().height + " panel " + java.util.Arrays.toString(p.debugPanelRect()));
                s.check(p.debugIsActive() && !p.isFullscreenForTest(), "scale " + scale + ": the open book stays open beside the container");
                beside(s, mc, "scale " + scale);
                s.check(p.debugListSize() > 0, "scale " + scale + ": with its recipes");
                s.check(p.debugFooterOverlaps().isEmpty(), "scale " + scale + ": the footer's parts do not overlap: " + p.debugFooterOverlaps());
                int[] box = p.debugSearchBox();
                int[] settings = p.debugSettingsButton(); // the left one of the two header buttons, 12 wide
                int[] r = p.debugPanelRect();
                s.check(box[0] >= r[0] && box[0] + box[2] <= r[0] + r[2] && box[2] >= 40
                                && (box[0] + box[2] <= settings[0] - 6 || box[1] >= settings[1] + 6),
                        "scale " + scale + ": the search field has room beside or below the header's buttons (" + java.util.Arrays.toString(box) + ")");
                int[] next = p.debugPagerArrow(1);
                DevTest.click(mc, next[0], next[1], DevTest.LEFT);
                s.check(p.debugPage() == 1, "scale " + scale + ": the pager's right arrow turns the page (" + p.debugPage() + ")");
                int[] back = p.debugPagerArrow(-1);
                DevTest.click(mc, back[0], back[1], DevTest.LEFT);
                s.check(p.debugPage() == 0, "scale " + scale + ": and the left one back (" + p.debugPage() + ")");
                s.screenshot(mc, "scale-" + scale);
            });
        }
        s.run("scale: back to 2", mc -> DevTest.setGuiScale(mc, 2));
        s.waitFrames(4);
        s.run("scale: as before", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(java.util.Arrays.equals(rect, p.debugPanelRect()), "scale: back at 2 the panel is exactly where it was");
            s.check(PersistentState.get().layouts.isEmpty() && LayoutTests.stateFileTime() == fileTime, "scale: and nothing was written");
        });
    }

    private static void dragAndScale(Scenario s) {
        // set at 3, seen at 2 and at 3 again
        s.run("scale: drag at 3", mc -> DevTest.setGuiScale(mc, 3));
        s.waitFrames(4);
        s.run("scale: hover the move button", mc -> hoverMove(mc));
        s.waitFrames(2);
        s.run("scale: a click without moving", mc -> {
            int[] b = Scenarios.panel().debugLayoutButton(false);
            DevTest.click(mc, b[0], b[1], DevTest.LEFT);
        });
        s.waitFrames(2);
        s.run("scale: ... remembers nothing", mc -> {
            int[] b = Scenarios.panel().debugLayoutButton(false);
            DevHooks.get().release(mc.gui.screen(), b[0], b[1], DevTest.LEFT);
            s.check(!Scenarios.panel().debugDragging() && PersistentState.get().layouts.isEmpty(),
                    "scale: a click on the move button without a drag remembers no layout");
        });
        int[][] press = new int[1][];
        s.run("scale: press", mc -> {
            press[0] = Scenarios.panel().debugLayoutButton(false);
            DevTest.click(mc, press[0][0], press[0][1], DevTest.LEFT);
            DevTest.hover(mc, press[0][0] - 10, press[0][1] + 15);
        });
        s.waitFrames(3);
        s.run("scale: release", mc -> {
            DevHooks.get().release(mc.gui.screen(), press[0][0] - 10, press[0][1] + 15, DevTest.LEFT);
            BookPanel p = Scenarios.panel();
            rect = p.debugPanelRect().clone();
            PersistentState.Layout l = PersistentState.get().layouts.get(p.debugLayoutKey());
            s.check(l != null && l.refHeight == mc.gui.screen().height && l.refRoom > 0, "scale: a drag remembers the screen size it was made on");
            DevTest.hover(mc, -100, -100);
            DevTest.setGuiScale(mc, 2);
        });
        s.waitFrames(4);
        s.run("scale: the dragged layout at 2", mc -> {
            BookPanel p = Scenarios.panel();
            beside(s, mc, "scale: dragged at 3, seen at 2");
            int want = Math.round(rect[1] * mc.gui.screen().height / (float) PersistentState.get().layouts.get(p.debugLayoutKey()).refHeight);
            s.check(Math.abs(p.debugPanelRect()[1] - want) <= 1, "scale: the distance to the top keeps its proportion (" + p.debugPanelRect()[1] + ", want " + want + ")");
            DevTest.setGuiScale(mc, 3);
        });
        s.waitFrames(4);
        s.run("scale: the dragged layout at 3 again", mc -> {
            s.check(java.util.Arrays.equals(rect, Scenarios.panel().debugPanelRect()), "scale: at 3 it is exactly where the drag left it");
            PersistentState.get().layouts.clear();
            org.overengineer.fastcraftbook.ui.BookController.invalidate();
        });
        // the scale changes in the middle of a drag
        s.waitFrames(2);
        s.run("scale: hover the move button again", mc -> hoverMove(mc));
        s.waitFrames(2);
        s.run("scale: press again", mc -> {
            int[] b = Scenarios.panel().debugLayoutButton(false);
            DevTest.click(mc, b[0], b[1], DevTest.LEFT);
            DevTest.hover(mc, b[0] - 8, b[1] + 20);
        });
        s.waitFrames(2);
        s.run("scale: changed while dragging", mc -> {
            s.check(Scenarios.panel().debugDragging(), "scale: a drag is running");
            DevTest.setGuiScale(mc, 2);
        });
        s.waitFrames(3);
        s.run("scale: the drag is off", mc -> {
            s.check(!Scenarios.panel().debugDragging() && PersistentState.get().layouts.isEmpty(), "scale: the change ends the drag and nothing is remembered");
            DevHooks.get().release(mc.gui.screen(), 5, 5, DevTest.LEFT);
            s.check(PersistentState.get().layouts.isEmpty(), "scale: nor at the late release");
            DevTest.hover(mc, -100, -100);
        });
    }

    /** Distances that put the panel and its button off the screen, as an older version could store them. */
    private static void lostPositions(Scenario s) {
        s.run("lost: a far away position", mc -> {
            BookPanel p = Scenarios.panel();
            PersistentState.Layout l = new PersistentState.Layout();
            l.offsetSide = 1000;
            l.offsetTop = 1000;
            l.offsetBottom = 1000;
            l.columns = 8;
            PersistentState.putLayout(p.debugLayoutKey(), l);
            p.debugSetOpen(false);
            org.overengineer.fastcraftbook.ui.BookController.invalidate();
        });
        s.waitFrames(3);
        s.run("lost: the button", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(!p.debugIsActive(), "lost: the book is closed");
            onScreen(s, mc, "lost: the button is on the screen");
            clickButton(mc, DevTest.LEFT);
            s.check(p.debugIsActive() && !p.isFullscreenForTest(), "lost: a click opens the panel, not fullscreen");
            beside(s, mc, "lost: and it");
            PersistentState.get().layouts.clear();
            org.overengineer.fastcraftbook.ui.BookController.invalidate();
        });
        s.waitFrames(2);
    }

    private static void noRoom(Scenario s) {
        s.run("no room: a very wide container", mc -> BookPanel.debugHostWidth = mc.gui.screen().width - 40);
        s.waitFrames(3);
        s.run("no room: the button", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(!p.debugSideAvailable() && !p.debugIsActive() && !p.isFullscreenForTest(), "no room: the panel gives way to the button, no fullscreen by itself");
            onScreen(s, mc, "no room: the button is on the screen");
            int[] b = p.debugToggleCenter();
            DevTest.hover(mc, b[0], b[1]);
        });
        s.waitFrames(2);
        s.run("no room: click", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.debugTooltipText().contains(Component.translatable("fastcraftbook.toggle.noRoom").getString()),
                    "no room: the button says that it opens fullscreen: " + p.debugTooltipText().replace("\n", " | "));
            s.screenshot(mc, "no-room");
            DevTest.hover(mc, -100, -100);
            clickButton(mc, DevTest.LEFT);
            s.check(p.isFullscreenForTest(), "no room: a click opens fullscreen");
            boolean open = PersistentState.get().open;
            DevHooks.get().key(mc.gui.screen(), InputConstants.KEY_F8, 0, 0);
            s.check(!p.isFullscreenForTest() && PersistentState.get().open == open, "no room: F8 closes it and leaves open/closed as it was");
            clickButton(mc, DevTest.LEFT);
            s.check(p.isFullscreenForTest(), "no room: and open again");
            BookPanel.debugHostWidth = 0;
        });
        s.waitFrames(3);
        s.run("no room: there is room again", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(!p.isFullscreenForTest() && p.debugIsActive(), "no room: with room again the book moves beside the container");
            p.debugSetFullscreen(true);
            DevTest.setGuiScale(mc, 3);
        });
        s.waitFrames(3);
        s.run("no room: fullscreen on request", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.isFullscreenForTest(), "fullscreen on request stays fullscreen at another scale");
            boolean open = PersistentState.get().open;
            DevHooks.get().key(mc.gui.screen(), InputConstants.KEY_F8, 0, 0);
            s.check(!p.isFullscreenForTest() && PersistentState.get().open == open && p.debugIsActive(), "F8 leaves it, the side panel is as before");
            DevTest.setGuiScale(mc, 2);
        });
        s.waitFrames(3);
    }

    /** From the closed book: a click opens the side panel, Shift + click fullscreen; leaving it leaves the book closed. */
    private static void shiftClick(Scenario s) {
        s.run("button: Shift + click", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSetOpen(false);
            BookPanel.debugShift = true;
            clickButton(mc, DevTest.LEFT);
            BookPanel.debugShift = null;
            s.check(p.isFullscreenForTest(), "button: Shift + click opens fullscreen although there is room beside the container");
        });
        s.waitFrames(3);
        s.run("button: click", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.isFullscreenForTest(), "button: and it stays fullscreen");
            p.debugSetFullscreen(false);
            s.check(!p.debugIsActive(), "button: the side panel is closed as before");
            BookPanel.debugShift = false;
            clickButton(mc, DevTest.LEFT);
            BookPanel.debugShift = null;
            s.check(p.debugIsActive() && !p.isFullscreenForTest(), "button: a plain click opens the side panel");
        });
        s.waitFrames(2);
    }

    private static void vanillaBook(Scenario s) {
        if (Platform.get().isModLoaded("emi")) {
            return; // EMI gives vanilla's recipe book button an action of its own, the container does not move
        }
        int[] left = new int[1];
        s.run("vanilla book: open", mc -> {
            left[0] = Platform.get().guiLeft((AbstractContainerScreen<?>) mc.gui.screen());
            pressVanilla(mc);
        });
        s.waitFrames(3);
        s.run("vanilla book: the layout follows", mc -> {
            s.check(Platform.get().guiLeft((AbstractContainerScreen<?>) mc.gui.screen()) != left[0], "vanilla book: it moved the container");
            beside(s, mc, "vanilla book");
            pressVanilla(mc);
        });
        s.waitFrames(3);
        s.run("vanilla book: closed", mc -> beside(s, mc, "vanilla book closed"));
    }

    private static void resets(Scenario s) {
        s.run("reset: right click on the button", mc -> {
            BookPanel p = Scenarios.panel();
            rect = p.debugPanelRect().clone();
            stored(p);
            s.check(!java.util.Arrays.equals(rect, p.debugPanelRect()), "reset: a layout of its own is used");
            clickButton(mc, RIGHT);
            s.check(PersistentState.get().layouts.isEmpty() && p.debugIsActive() && java.util.Arrays.equals(rect, p.debugPanelRect()),
                    "reset: a right click on the button puts the panel back and does not close it");
            stored(p);
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_OFFSET_SIDE, 220);
            mc.player.connection.sendCommand("fastcraftbook resetlayout");
        });
        s.waitUpTo("reset: the command", 40, mc -> PersistentState.get().layouts.isEmpty());
        s.waitFrames(3);
        s.run("reset: the command's result", mc -> {
            s.check(PersistentState.get().layouts.isEmpty() && FastCraftBookConfig.intValue(FastCraftBookConfig.PANEL_OFFSET_SIDE)
                    == FastCraftBookConfig.PANEL_OFFSET_SIDE.getDefault(), "reset: /fastcraftbook resetlayout resets the layouts and the options");
            s.check(java.util.Arrays.equals(rect, Scenarios.panel().debugPanelRect()), "reset: and the open book follows");
            String report = DiagnosticsReport.build();
            s.check(report.contains("GUI scale: option 2") && report.contains("CraftingScreen") && report.contains(": panel left at"),
                    "the diagnostics report says where the book is: " + report.lines().filter(x -> x.startsWith("book on")).findFirst().orElse("?"));
        });
    }

    private static void withoutIndex(Scenario s) {
        int[] drawn = new int[1];
        s.run("no index: closed book", mc -> {
            BookPanel p = Scenarios.panel();
            p.debugSetOpen(false);
            BookRuntime.reset();
            drawn[0] = p.debugDrawnFrames();
            int[] b = p.debugToggleCenter();
            DevTest.hover(mc, b[0], b[1]);
        });
        s.waitFrames(4);
        s.run("no index: the button", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(!p.debugHasIndex() && p.debugDrawnFrames() > drawn[0], "no index: the closed book draws its button");
            s.check(p.debugTooltipText().contains(Component.translatable("fastcraftbook.toggle.show").getString()),
                    "no index: with its tooltip: " + p.debugTooltipText().replace("\n", " | "));
            s.screenshot(mc, "button-without-index");
            clickButton(mc, DevTest.LEFT);
            s.check(p.debugIsActive(), "no index: a click opens the book");
            DevTest.hover(mc, -100, -100);
            BookRuntime.scheduleRebuild();
        });
        s.step("no index: built again", 20 * 120, mc -> BookRuntime.index() != null && BookRuntime.state() != null);
        s.sleep(10);
    }

    // ------------------------------------------------------------------ helpers

    private static void open(Scenario s, String name) {
        s.run(name + ": open the crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step(name + ": crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() > 0);
        s.sleep(5);
    }

    /** The panel is completely on the screen and not over the container. */
    private static void beside(Scenario s, Minecraft mc, String what) {
        BookPanel p = Scenarios.panel();
        int[] r = p.debugPanelRect();
        AbstractContainerScreen<?> acs = (AbstractContainerScreen<?>) mc.gui.screen();
        int left = Platform.get().guiLeft(acs);
        s.check(p.debugIsActive() && r[0] >= 0 && r[1] >= 0 && r[0] + r[2] <= acs.width && r[1] + r[3] <= acs.height
                        && (r[0] + r[2] <= left || r[0] >= left + Platform.get().guiWidth(acs)) && r[4] >= 2,
                what + ": the panel is on the screen and beside the container (" + java.util.Arrays.toString(r) + ", container at " + left + ")");
    }

    private static void onScreen(Scenario s, Minecraft mc, String what) {
        int[] b = Scenarios.panel().debugToggleCenter();
        s.check(b[0] >= 10 && b[0] <= mc.gui.screen().width - 10 && b[1] >= 9 && b[1] <= mc.gui.screen().height - 9, what + " (" + b[0] + "," + b[1] + ")");
    }

    /** Through the loader's event path, so the area that takes the click is checked too. */
    private static void clickButton(Minecraft mc, int button) {
        int[] b = Scenarios.panel().debugToggleCenter();
        DevTest.click(mc, b[0], b[1], button);
    }

    private static void hoverMove(Minecraft mc) {
        int[] b = Scenarios.panel().debugLayoutButton(false);
        DevTest.hover(mc, b[0], b[1]);
    }

    private static void stored(BookPanel p) {
        PersistentState.Layout l = new PersistentState.Layout();
        l.offsetSide = 5;
        l.offsetTop = 60;
        l.offsetBottom = 20;
        l.columns = 3;
        PersistentState.putLayout(p.debugLayoutKey(), l);
        org.overengineer.fastcraftbook.ui.BookController.invalidate();
    }

    /** Vanilla's own recipe book button, which moves the container without a new init. */
    private static void pressVanilla(Minecraft mc) {
        for (var c : mc.gui.screen().children()) {
            if (c instanceof ImageButton b) {
                b.onPress(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
                return;
            }
        }
    }
}
