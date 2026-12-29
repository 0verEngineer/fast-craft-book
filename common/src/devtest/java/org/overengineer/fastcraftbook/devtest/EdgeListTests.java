package org.overengineer.fastcraftbook.devtest;

import org.overengineer.fastcraftbook.PersistentState;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.PanelLayout;

import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * M39: the adapted panel leaves the recipe viewer's list at the left screen edge its place: JEI's bookmarks
 * ({@link JeiBookmarkTests}), EMI's and REI's favorites. Each viewer sets a real entry and is asked what it shows.
 */
final class EdgeListTests {
    private EdgeListTests() {
    }

    /**
     * @param set     puts one entry into the list
     * @param problem gets the left edge of the open book; what is wrong with the viewer's list, or "" if it shows beside the book
     * @param remove  takes the entry out again
     */
    static void add(Scenario s, String viewer, Consumer<Scenario> set, IntFunction<String> problem, Consumer<Scenario> remove) {
        set.accept(s);
        s.waitFrames(5);
        for (int scale : new int[]{2, 3}) {
            for (boolean far : new boolean[]{false, true}) {
                String n = "edge list (" + viewer + "): scale " + scale + (far ? ", panel far from the edge" : ", defaults");
                s.run(n, mc -> {
                    DevTest.setGuiScale(mc, scale);
                    PersistentState.get().layouts.clear();
                    if (far) {
                        PersistentState.Layout l = new PersistentState.Layout();
                        l.offsetSide = 220;
                        l.offsetTop = 40;
                        l.offsetBottom = 30;
                        l.columns = 8;
                        PersistentState.putLayout(Scenarios.panel().debugLayoutKey(), l);
                    }
                    BookController.invalidate();
                });
                s.waitFrames(8);
                s.run(n + ": result", mc -> {
                    BookPanel p = Scenarios.panel();
                    int[] r = p.debugPanelRect();
                    s.check(p.debugIsActive() && r[0] >= PanelLayout.EDGE_LIST_W, n + ": the panel leaves the edge free (" + java.util.Arrays.toString(r) + ")");
                    String wrong = problem.apply(r[0]);
                    s.check(wrong.isEmpty(), n + ": the viewer shows its list beside the open book" + (wrong.isEmpty() ? "" : ": " + wrong));
                    s.screenshot(mc, "edge-" + viewer + "-" + scale + (far ? "-far" : ""));
                });
            }
        }
        s.run("edge list (" + viewer + "): back", mc -> {
            PersistentState.get().layouts.clear();
            DevTest.setGuiScale(mc, 2);
            BookController.invalidate();
        });
        s.waitFrames(4);
        remove.accept(s);
        s.waitFrames(3);
    }
}
