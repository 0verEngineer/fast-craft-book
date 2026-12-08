package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import com.mojang.blaze3d.platform.InputConstants;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.PanelLayout;

/**
 * M34: the book's two corner buttons. A press on the move or the size button and a drag through the loader's own screen events
 * ({@link DevHooks}): the panel follows the mouse (the layout only, nothing is written), the release keeps the layout for this
 * kind of screen, the side changes past the middle of the container, Shift on the release writes the panel options, a
 * right click resets, a drag elsewhere in the book moves nothing, another kind of screen keeps the defaults.
 */
final class LayoutTests {
    private LayoutTests() {
    }

    private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;

    // the values and the mouse at the press of the drag that is running
    private static PanelLayout.Values before;
    private static final int[] PRESS = new int[2];
    private static long fileTime;

    static void add(Scenario s) {
        // the checks need the crafting table and an empty list of remembered layouts; the config panel values are put back at the end
        PanelLayout.Values[] original = new PanelLayout.Values[1];
        s.run("layout: start clean", mc -> {
            original[0] = defaults();
            PersistentState.get().layouts.clear();
            BookPanel.debugShift = null;
        });
        s.sleep(5);
        openTable(s, "layout");
        s.run("layout: the buttons", mc -> {
            BookPanel p = Scenarios.panel();
            int[] r = p.debugPanelRect();
            int[] mv = p.debugLayoutButton(false);
            int[] rs = p.debugLayoutButton(true);
            s.log("layout: panel " + java.util.Arrays.toString(r) + " move " + java.util.Arrays.toString(mv) + " size "
                    + java.util.Arrays.toString(rs) + " side " + (p.debugPanelLeft() ? "left" : "right"));
            s.check(mv[0] > r[0] && mv[0] < r[0] + r[2] && mv[1] > r[1] && mv[1] < r[1] + r[3], "the move button is inside the panel");
            s.check(rs[0] > r[0] && rs[0] < r[0] + r[2] && rs[1] > r[1] + r[3] - 10 && rs[1] < r[1] + r[3],
                    "and the size button in its bottom corner");
            s.check(rs[1] > mv[1] + 50, "they are apart");
            s.check(sameRect(p, defaults(), mc), "without a layout of its own the panel is at the config's values");
            s.screenshot(mc, "layout-buttons");
        });

        // a drag that does not start at a button moves nothing
        s.run("layout: a drag elsewhere in the book", mc -> {
            BookPanel p = Scenarios.panel();
            int[] r0 = p.debugPanelRect().clone();
            int[] cell = {r0[0] + r0[2] / 2, r0[1] + 2}; // the panel's top edge: nothing there, and no item can move
            DevTest.hover(mc, cell[0], cell[1]);
            PRESS[0] = r0[0];
            PRESS[1] = r0[1];
            DevTest.click(mc, cell[0], cell[1], DevTest.LEFT);
            s.check(!p.debugDragging(), "a press in the panel but not on a button does not start a drag");
            DevTest.hover(mc, cell[0] + 40, cell[1] + 30);
            fileTime = cell[0] + 40 + (cell[1] + 30) * 10000L;
        });
        s.waitFrames(3);
        s.run("layout: ... moves nothing", mc -> {
            BookPanel p = Scenarios.panel();
            int[] r = p.debugPanelRect();
            s.check(PRESS[0] == r[0] && PRESS[1] == r[1], "the panel stays where it is");
            DevHooks.get().release(mc.gui.screen(), (int) (fileTime % 10000L), (int) (fileTime / 10000L), DevTest.LEFT);
            s.check(PersistentState.get().layouts.isEmpty(), "and nothing is remembered");
            DevTest.hover(mc, -100, -100);
        });
        s.waitFrames(2);

        // move
        drag(s, "layout move", false, 24, 17, false);
        s.run("layout: moved", mc -> {
            BookPanel p = Scenarios.panel();
            PersistentState.Layout l = PersistentState.get().layouts.get(p.debugLayoutKey());
            s.check(l != null, "the layout is remembered for this kind of screen (" + p.debugLayoutKey() + ")");
            s.check(sameRect(p, stored(p), mc), "the panel is where the drag left it");
            s.check(defaults().equals(original[0]), "the config's panel values are unchanged");
            s.screenshot(mc, "layout-moved");
        });
        s.run("layout: close and open again", mc -> DevTest.closeContainer(mc));
        s.sleep(5);
        openTable(s, "layout again");
        s.run("layout: kept for the screen", mc -> {
            BookPanel p = Scenarios.panel();
            PersistentState.Layout l = PersistentState.get().layouts.get(p.debugLayoutKey());
            s.check(l != null && sameRect(p, stored(p), mc), "the opened table has the layout the drag gave it");
            s.check(!sameRect(p, defaults(), mc), "and not the default");
            try {
                String json = java.nio.file.Files.readString(Platform.get().configDir().resolve("fastcraftbook-state.json"));
                s.check(json.contains("\"layouts\"") && json.contains(p.debugLayoutKey().replace("\\", "\\\\")),
                        "the state file has it (so it survives a restart)");
            } catch (java.io.IOException e) {
                s.check(false, "the state file can be read: " + e);
            }
            DevTest.closeContainer(mc);
        });
        s.sleep(5);
        // another kind of screen keeps the defaults
        s.run("layout: another kind of screen", mc -> DevTest.openBlock(mc, Blocks.FURNACE, 2));
        s.step("layout: furnace screen", 100, mc -> mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.FurnaceScreen
                && Scenarios.panel() != null);
        s.sleep(5);
        s.run("layout: ... has the defaults", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(PersistentState.get().layouts.get(p.debugLayoutKey()) == null && sameRect(p, defaults(), mc),
                    "a furnace has the config's values, not the crafting table's layout");
            DevTest.closeContainer(mc);
        });
        s.sleep(5);
        openTable(s, "layout size");

        // size
        drag(s, "layout size", true, -52, -31, false);
        s.run("layout: resized", mc -> {
            BookPanel p = Scenarios.panel();
            PersistentState.Layout l = PersistentState.get().layouts.get(p.debugLayoutKey());
            s.check(l != null && sameRect(p, stored(p), mc), "the size is kept with the position");
            s.check(l != null && l.columns > Math.min(original[0].columns(), 2), "the width changed in whole columns (" + (l == null ? -1 : l.columns) + ")");
            s.screenshot(mc, "layout-resized");
        });

        // the side
        drag(s, "layout side", false, 1000, 0, false);
        s.run("layout: the other side", mc -> {
            BookPanel p = Scenarios.panel();
            s.check(p.debugPanelLeft() != original[0].left(), "dragged past the middle of the container the side changes (left=" + p.debugPanelLeft() + ")");
            int[] r = p.debugPanelRect();
            s.check(r[0] >= 0 && r[0] + r[2] <= mc.gui.screen().width, "and the panel is on the screen");
            int[] rs = p.debugLayoutButton(true);
            s.check(p.debugPanelLeft() ? rs[0] > r[0] + r[2] / 2 : rs[0] < r[0] + r[2] / 2,
                    "the size button is at the corner on the container's side");
            s.screenshot(mc, "layout-other-side");
        });
        int[] edge = new int[1];
        s.run("layout: resize on that side", mc -> {
            BookPanel p = Scenarios.panel();
            int[] r = p.debugPanelRect();
            edge[0] = p.debugPanelLeft() ? r[0] : r[0] + r[2];
        });
        drag(s, "layout side size", true, p -> p.debugPanelLeft() ? 25 : -25, 0, false);
        s.run("layout: grew inwards", mc -> {
            BookPanel p = Scenarios.panel();
            int[] r = p.debugPanelRect();
            int now = p.debugPanelLeft() ? r[0] : r[0] + r[2];
            s.check(now == edge[0], "the edge at the screen side stays where it was (" + edge[0] + " -> " + now + ")");
        });

        // right click: position, then size
        s.run("layout: right click on the move button", mc -> {
            BookPanel p = Scenarios.panel();
            int[] m = p.debugLayoutButton(false);
            DevTest.hover(mc, m[0], m[1]);
        });
        s.waitFrames(2);
        s.run("layout: ... resets the position", mc -> {
            BookPanel p = Scenarios.panel();
            int[] m = p.debugLayoutButton(false);
            DevTest.click(mc, m[0], m[1], RIGHT);
            PersistentState.Layout l = PersistentState.get().layouts.get(p.debugLayoutKey());
            s.check(l != null && l.left == original[0].left() && l.offsetSide == original[0].offsetSide()
                    && l.offsetTop == original[0].offsetTop(), "the side, the distance to the edge and to the top are the config's again");
            s.check(l != null && l.columns != original[0].columns() || p.debugPanelRect()[4] > 0, "the size is kept");
            int[] b = p.debugLayoutButton(true);
            DevTest.hover(mc, b[0], b[1]);
        });
        s.waitFrames(2);
        s.run("layout: right click on the size button", mc -> {
            BookPanel p = Scenarios.panel();
            int[] b = p.debugLayoutButton(true);
            DevTest.click(mc, b[0], b[1], RIGHT);
            s.check(PersistentState.get().layouts.get(p.debugLayoutKey()) == null, "with both reset the layout equals the defaults, nothing is kept");
            s.check(sameRect(p, defaults(), mc), "and the panel is at the config's values");
            DevTest.hover(mc, -100, -100);
        });
        s.waitFrames(2);

        // Shift on the release: the config's panel values
        drag(s, "layout shift", false, 14, 9, true);
        s.run("layout: Shift on the release", mc -> {
            BookPanel p = Scenarios.panel();
            PanelLayout.Values now = defaults();
            s.check(now.offsetSide() != original[0].offsetSide() || now.offsetTop() != original[0].offsetTop(),
                    "the config's panel values changed (" + now + ")");
            s.check(PersistentState.get().layouts.get(p.debugLayoutKey()) == null, "and the screen keeps no layout of its own");
            s.check(sameRect(p, defaults(), mc), "the panel is where the drag left it");
            // put the options back
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_SIDE, original[0].left() ? FastCraftBookConfig.PanelSide.LEFT
                    : FastCraftBookConfig.PanelSide.RIGHT);
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_OFFSET_SIDE, original[0].offsetSide());
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_OFFSET_TOP, original[0].offsetTop());
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_OFFSET_BOTTOM, original[0].offsetBottom());
            FastCraftBookConfig.setValue(FastCraftBookConfig.PANEL_COLUMNS, original[0].columns());
        });
        s.waitFrames(3);

        // the settings button
        s.run("layout: reset all", mc -> {
            drop(mc);
            var b = org.overengineer.fastcraftbook.ui.LayoutResetButton.create();
            BookPanel p = Scenarios.panel();
            PersistentState.Layout l = new PersistentState.Layout();
            l.left = !original[0].left();
            l.offsetSide = 30;
            l.offsetTop = 30;
            l.offsetBottom = 30;
            l.columns = 3;
            PersistentState.putLayout(p.debugLayoutKey(), l);
            PersistentState.putLayout("some.Other|menu", l);
            org.overengineer.fastcraftbook.ui.BookController.invalidate();
            s.check(!sameRect(p, defaults(), mc), "a remembered layout is used");
            b.onPress(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0));
            s.check(PersistentState.get().layouts.isEmpty(), "the settings button forgets every remembered layout");
            s.check(!b.active, "and greys itself out");
            s.check(sameRect(p, defaults(), mc), "the panel is at the config's values again");
            // the limit of remembered layouts
            for (int i = 0; i < PersistentState.MAX_LAYOUTS + 10; i++) {
                PersistentState.putLayout("k" + i, l);
            }
            s.check(PersistentState.get().layouts.size() == PersistentState.MAX_LAYOUTS && !PersistentState.get().layouts.containsKey("k0"),
                    "at most " + PersistentState.MAX_LAYOUTS + " layouts are kept, the oldest go first");
            PersistentState.get().layouts.clear();
            PersistentState.save();
            DevTest.closeContainer(mc);
        });
        s.sleep(5);
        openTable(s, "layout end"); // the checks after these run at the crafting table
    }

    private static void drop(Minecraft mc) {
        DevTest.hover(mc, -100, -100);
    }

    private static void openTable(Scenario s, String name) {
        s.run(name + ": open the crafting table", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step(name + ": crafting screen", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null
                && Scenarios.panel().debugListSize() >= 0);
        s.sleep(5);
    }

    /** The config's panel values. */
    private static PanelLayout.Values defaults() {
        return new PanelLayout.Values(FastCraftBookConfig.enumValue(FastCraftBookConfig.PANEL_SIDE) == FastCraftBookConfig.PanelSide.LEFT,
                FastCraftBookConfig.intValue(FastCraftBookConfig.PANEL_OFFSET_SIDE), FastCraftBookConfig.intValue(FastCraftBookConfig.PANEL_OFFSET_TOP),
                FastCraftBookConfig.intValue(FastCraftBookConfig.PANEL_OFFSET_BOTTOM), FastCraftBookConfig.intValue(FastCraftBookConfig.PANEL_COLUMNS));
    }

    /** The values the screen of {@code p} has remembered, else the defaults. */
    private static PanelLayout.Values stored(BookPanel p) {
        PersistentState.Layout l = PersistentState.get().layouts.get(p.debugLayoutKey());
        return l == null ? defaults() : new PanelLayout.Values(l.left, l.offsetSide, l.offsetTop, l.offsetBottom, l.columns);
    }

    private static PanelLayout.Screen geom(Minecraft mc) {
        Platform pl = Platform.get();
        var acs = (net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) mc.gui.screen();
        int left = pl.guiLeft(acs);
        boolean vertical = FastCraftBookConfig.bool(FastCraftBookConfig.RBIP_ENABLE) && !FastCraftBookConfig.bool(FastCraftBookConfig.RBIP_ENABLE_TAB_PAGE);
        return new PanelLayout.Screen(mc.gui.screen().width, mc.gui.screen().height, left, left + pl.guiWidth(acs), vertical ? 22 : 0);
    }

    /** The panel is where {@code values} put it. */
    private static boolean sameRect(BookPanel p, PanelLayout.Values values, Minecraft mc) {
        PanelLayout.Rect want = PanelLayout.compute(values, geom(mc));
        int[] r = p.debugPanelRect();
        return r[0] == want.x() && r[1] == want.y() && r[2] == want.w() && r[3] == want.h();
    }

    private static void drag(Scenario s, String name, boolean resize, int dx, int dy, boolean shift) {
        drag(s, name, resize, p -> dx, dy, shift);
    }

    /**
     * Press on the button, move the mouse by (dx, dy), check that the panel follows and that nothing was written, release
     * (with Shift if asked) through the loader's events.
     */
    private static void drag(Scenario s, String name, boolean resize, java.util.function.ToIntFunction<BookPanel> dxOf, int dy,
                             boolean shift) {
        int[] dx = new int[1];
        s.run(name + ": hover the button", mc -> {
            BookPanel p = Scenarios.panel();
            int[] b = p.debugLayoutButton(resize);
            PRESS[0] = b[0];
            PRESS[1] = b[1];
            dx[0] = dxOf.applyAsInt(p);
            before = stored(p);
            DevTest.hover(mc, b[0], b[1]);
        });
        s.waitFrames(2);
        s.run(name + ": press", mc -> {
            BookPanel p = Scenarios.panel();
            DevTest.click(mc, PRESS[0], PRESS[1], DevTest.LEFT);
            s.check(p.debugDragging(), name + ": a press on the button starts the drag");
            fileTime = stateFileTime();
            DevTest.hover(mc, PRESS[0] + dx[0], PRESS[1] + dy);
        });
        s.waitFrames(3);
        s.run(name + ": the panel follows", mc -> {
            BookPanel p = Scenarios.panel();
            PanelLayout.Values want = resize ? PanelLayout.resize(before, geom(mc), dx[0], dy) : PanelLayout.move(before, geom(mc), dx[0], dy);
            s.check(p.debugDragging() && sameRect(p, want, mc), name + ": the panel follows the mouse while the button is held (" + want + ")");
            s.check(stateFileTime() == fileTime, name + ": nothing is written while dragging");
            BookPanel.debugShift = shift ? Boolean.TRUE : null;
            DevHooks.get().release(mc.gui.screen(), PRESS[0] + dx[0], PRESS[1] + dy, DevTest.LEFT);
            BookPanel.debugShift = null;
            s.check(!p.debugDragging(), name + ": the release ends the drag");
            DevTest.hover(mc, -100, -100);
        });
        s.waitFrames(3);
    }

    private static long stateFileTime() {
        try {
            java.nio.file.Path f = Platform.get().configDir().resolve("fastcraftbook-state.json");
            return java.nio.file.Files.exists(f) ? java.nio.file.Files.getLastModifiedTime(f).toMillis() : 0;
        } catch (java.io.IOException e) {
            return -1;
        }
    }
}
