package org.overengineer.fastcraftbook.devtest;

import com.mojang.blaze3d.platform.InputConstants;
import mezz.jei.api.runtime.IBookmarkOverlay;
import org.overengineer.fastcraftbook.viewer.jei.JeiViewer;

/** M39: JEI's bookmarks beside the book, set with JEI's own key. Only loaded with JEI as the running viewer. */
final class JeiBookmarkTests {
    private JeiBookmarkTests() {
    }

    static void add(Scenario s) {
        EdgeListTests.add(s, "jei", x -> toggle(x, true), x -> displayed() ? "" : "JEI does not display its bookmarks", x -> toggle(x, false));
    }

    /**
     * JEI's bookmark key over an item of its list, unless the list is already as wanted. In the middle of the list's height: a
     * toast at the top right moves the list down.
     */
    private static void toggle(Scenario s, boolean want) {
        s.run("bookmarks: hover an item of JEI's list", mc -> DevTest.hover(mc, mc.gui.screen().width - 153, 118));
        s.waitFrames(4);
        s.run("bookmarks: press the key", mc -> {
            s.check(JeiViewer.runtime().getIngredientListOverlay().getIngredientUnderMouse().isPresent(), "bookmarks: the mouse is over an item of JEI's list");
            if (displayed() != want) {
                DevHooks.get().key(mc.gui.screen(), InputConstants.KEY_A, 0, 0);
            }
            DevTest.hover(mc, -100, -100);
        });
    }

    /** Not in JEI's API: its overlay's own answer. */
    private static boolean displayed() {
        IBookmarkOverlay o = JeiViewer.runtime().getBookmarkOverlay();
        try {
            return (boolean) o.getClass().getMethod("isListDisplayed").invoke(o);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
