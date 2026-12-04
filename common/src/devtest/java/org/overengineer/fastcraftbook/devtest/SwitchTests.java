package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.ui.BookPanel;

import java.util.Arrays;

/**
 * M20: the two footer switches (craftable only, instant craft) look the same. The instant craft switch was
 * vanilla's filter sprite (a cross without shadow, no check at all); now both are drawn the same way, so the
 * marks are compared pixel by pixel in all four states (on/off, with and without hover), in fullscreen where
 * both have their full width. Also: the footer buttons do not overlap there. The frame is read back
 * asynchronously (since 1.21.5), so each capture is a step of its own.
 */
final class SwitchTests {
    private static final int LEFT = 0;
    private static final int RIGHT = 1;

    private SwitchTests() {
    }

    static void add(Scenario s) {
        s.run("switches: fullscreen", mc -> {
            DevTest.hover(mc, -100, -100);
            BookPanel.debugHideTooltip = true; // the hover tooltip would cover the switch next to the mouse
            Scenarios.panel().debugSetFullscreen(true);
        });
        s.waitFrames(4);
        s.run("switches: fullscreen footer", mc -> {
            BookPanel p = Scenarios.panel();
            int[] fb = p.debugFooterButtons();
            String overlaps = p.debugFooterOverlaps();
            s.check(overlaps.isEmpty(), "fullscreen: sort button, switches and pager do not overlap (" + overlaps + ")");
            s.check(fb[0] >= 0 && fb[3] == fb[5] && fb[3] > 16, "fullscreen: sort button shown, both switches full width ("
                    + Arrays.toString(fb) + ")");
        });
        for (boolean on : new boolean[]{false, true}) {
            String state = on ? "on" : "off";
            int[][] plain = new int[2][];
            int[][] hovered = new int[2][];
            s.run("switches: " + state, mc -> {
                FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, on);
                FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, on);
            });
            s.waitFrames(4);
            s.run("switches: " + state + " capture", mc -> {
                capture(mc, LEFT, plain);
                capture(mc, RIGHT, plain);
                s.screenshot(mc, "switches-" + state);
            });
            s.step("switches: " + state + " captured", 40, mc -> plain[LEFT] != null && plain[RIGHT] != null);
            s.run("switches: " + state + " compare", mc -> {
                int diff = differing(plain[LEFT], plain[RIGHT]);
                s.check(diff == 0, "switches " + state + ": both marks drawn alike (" + diff + " pixels differ)");
                hoverSwitch(mc, LEFT);
            });
            s.waitFrames(3);
            s.run("switches: " + state + " hover left", mc -> {
                capture(mc, LEFT, hovered);
                s.screenshot(mc, "switches-" + state + "-hover");
            });
            s.step("switches: " + state + " hover left captured", 40, mc -> hovered[LEFT] != null);
            s.run("switches: " + state + " hover right", mc -> hoverSwitch(mc, RIGHT));
            s.waitFrames(3);
            s.run("switches: " + state + " hover right capture", mc -> capture(mc, RIGHT, hovered));
            s.step("switches: " + state + " hover right captured", 40, mc -> hovered[RIGHT] != null);
            s.run("switches: " + state + " hover compare", mc -> {
                int diff = differing(hovered[LEFT], hovered[RIGHT]);
                s.check(diff == 0, "switches " + state + ", hovered: both marks drawn alike (" + diff + " pixels differ)");
                DevTest.hover(mc, -100, -100);
            });
            s.sleep(2);
        }
        s.run("switches: restore", mc -> {
            FastCraftBookConfig.set(FastCraftBookConfig.CRAFTABLE_ONLY_ENABLED, false);
            FastCraftBookConfig.set(FastCraftBookConfig.INSTANT_CRAFT_ENABLED, false);
            BookPanel.debugHideTooltip = false;
            Scenarios.panel().debugSetFullscreen(false);
        });
        s.sleep(5);
    }

    private static void hoverSwitch(Minecraft mc, int which) {
        BookPanel p = Scenarios.panel();
        int[] fb = p.debugFooterButtons();
        int x = which == LEFT ? fb[2] : fb[4];
        int w = which == LEFT ? fb[3] : fb[5];
        DevTest.hover(mc, x + w / 2.0, p.debugFooterY() + 8);
    }

    /** Reads the pixels of a switch left of its icon (the frame's left part and the mark) into out[which]. */
    private static void capture(Minecraft mc, int which, int[][] out) {
        BookPanel p = Scenarios.panel();
        int[] fb = p.debugFooterButtons();
        int x = which == LEFT ? fb[2] : fb[4];
        int y = p.debugFooterY();
        double scale = mc.getWindow().getGuiScale();
        int x0 = (int) (x * scale);
        int y0 = (int) (y * scale);
        int w = (int) (11 * scale);
        int h = (int) (16 * scale);
        net.minecraft.client.Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
            try (img) {
                int[] px = new int[w * h];
                for (int i = 0; i < px.length; i++) {
                    px[i] = img.getPixel(x0 + i % w, y0 + i / w);
                }
                out[which] = px;
            }
        });
    }

    private static int differing(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length) {
            return -1;
        }
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) n++;
        }
        return n;
    }
}
