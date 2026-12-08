package org.overengineer.fastcraftbook.ui;

import org.junit.jupiter.api.Test;
import org.overengineer.fastcraftbook.ui.PanelLayout.Rect;
import org.overengineer.fastcraftbook.ui.PanelLayout.Screen;
import org.overengineer.fastcraftbook.ui.PanelLayout.Values;

import static org.junit.jupiter.api.Assertions.*;

/** The panel's geometry and what the move and size buttons make of a mouse drag. */
class PanelLayoutTest {
    // 427 x 240 GUI pixels (a 1920 x 1080 window at GUI scale 4.5), a container of 176 wide in the middle
    private static final Screen SCREEN = new Screen(427, 240, 125, 301, 0);
    private static final Values LEFT = new Values(true, 4, 10, 10, 4);
    private static final Values RIGHT = new Values(false, 4, 10, 10, 4);

    @Test
    void theDefaultsGiveThePanelNextToTheScreenEdge() {
        Rect l = PanelLayout.compute(LEFT, SCREEN);
        assertEquals(4, l.x());
        assertEquals(4 * 25 + 10, l.w());
        assertEquals(10, l.y());
        assertEquals(240 - 10 - 10, l.h());
        assertTrue(l.sideAvailable());
        Rect r = PanelLayout.compute(RIGHT, SCREEN);
        assertEquals(427 - 4 - r.w(), r.x());
    }

    @Test
    void tooMuchIsShrunkToWhatFits() {
        // 125 - 2 - 4 = 119 pixels of room on the left: (119 - 10) / 25 = 4 columns
        assertEquals(4, PanelLayout.compute(new Values(true, 4, 10, 10, 9), SCREEN).columns());
        // no room for two columns: not available (the book shows its toggle only), and still a defined rectangle
        Rect none = PanelLayout.compute(new Values(true, 90, 10, 10, 4), SCREEN);
        assertFalse(none.sideAvailable());
        assertEquals(2, none.columns());
        // a screen too low for the minimal height
        Rect low = PanelLayout.compute(new Values(true, 4, 200, 10, 4), new Screen(427, 150, 125, 301, 0));
        assertTrue(low.y() >= 0 && low.y() + low.h() <= 150, low.toString());
    }

    @Test
    void movingLeftSideFollowsTheMouse() {
        Values v = PanelLayout.move(LEFT, SCREEN, 8, 5); // 4 columns: 123 - 110 = 13 is the most it can be away from the edge
        assertTrue(v.left());
        assertEquals(12, v.offsetSide());
        assertEquals(15, v.offsetTop());
        // the height stays: top + height + bottom = screen height
        Rect before = PanelLayout.compute(LEFT, SCREEN);
        Rect after = PanelLayout.compute(v, SCREEN);
        assertEquals(before.h(), after.h());
        assertEquals(before.w(), after.w());
        assertEquals(before.columns(), v.columns());
    }

    @Test
    void movingRightSideCountsFromTheRightEdge() {
        Values v = PanelLayout.move(RIGHT, SCREEN, -10, -5); // to the left (away from the edge) and up
        assertFalse(v.left());
        assertEquals(14, v.offsetSide());
        assertEquals(5, v.offsetTop());
        Values w = PanelLayout.move(RIGHT, SCREEN, 10, 0); // towards the edge: clamped at 0
        assertEquals(0, w.offsetSide());
    }

    @Test
    void movingIsClampedToTheScreenAndTheContainer() {
        Values up = PanelLayout.move(LEFT, SCREEN, 0, -500);
        assertEquals(0, up.offsetTop());
        Rect r = PanelLayout.compute(LEFT, SCREEN);
        Values down = PanelLayout.move(LEFT, SCREEN, 0, 500);
        assertEquals(240 - r.h(), down.offsetTop());
        assertEquals(0, down.offsetBottom());
        Values leftOut = PanelLayout.move(LEFT, SCREEN, -500, 0);
        assertEquals(0, leftOut.offsetSide());
        // towards the container (but not past the middle): stops two pixels before it
        Values in = PanelLayout.move(LEFT, SCREEN, 30, 0);
        Rect inside = PanelLayout.compute(in, SCREEN);
        assertTrue(inside.x() + inside.w() <= 125 - 2, inside.toString());
    }

    @Test
    void passingTheMiddleOfTheContainerChangesTheSide() {
        // dragged far to the right: its middle is beyond the container's middle (213)
        Values v = PanelLayout.move(new Values(true, 4, 10, 10, 2), SCREEN, 400, 0);
        assertFalse(v.left(), "now on the right");
        assertEquals(0, v.offsetSide(), "clamped at the right edge, counted from there");
        Rect r = PanelLayout.compute(v, SCREEN);
        assertEquals(427 - r.w(), r.x());
        // and back
        Values back = PanelLayout.move(v, SCREEN, -600, 0);
        assertTrue(back.left());
        assertEquals(0, back.offsetSide());
    }

    @Test
    void theSideDoesNotChangeToOneWhereThePanelDoesNotFit() {
        Screen narrow = new Screen(300, 240, 20, 280, 0); // 18 px of room on the left, 18 on the right
        Values v = PanelLayout.move(new Values(true, 0, 10, 10, 2), narrow, 400, 0);
        // neither side holds two columns: stays where it was
        assertTrue(v.left());
        // a wide room on the right only
        Screen offCenter = new Screen(427, 240, 200, 300, 0);
        Values w = PanelLayout.move(new Values(true, 4, 10, 10, 2), offCenter, 230, 0);
        assertFalse(w.left());
    }

    @Test
    void sizeGrowsInColumnStepsAndFreeInHeight() {
        Values v = PanelLayout.resize(new Values(true, 4, 10, 100, 2), SCREEN, 26, 31);
        assertEquals(3, v.columns(), "26 px is a little over one cell");
        Rect before = PanelLayout.compute(new Values(true, 4, 10, 100, 2), SCREEN);
        assertEquals(before.h() + 31, PanelLayout.compute(v, SCREEN).h(), "the height follows to the pixel");
        assertEquals(4, v.offsetSide());
        assertEquals(10, v.offsetTop());
        // less than half a cell does nothing to the width
        assertEquals(2, PanelLayout.resize(new Values(true, 4, 10, 100, 2), SCREEN, 12, 0).columns());
    }

    @Test
    void sizeOnTheRightGrowsInwardAndKeepsTheEdgeDistance() {
        Values start = new Values(false, 4, 10, 100, 2);
        Values v = PanelLayout.resize(start, SCREEN, -50, 0); // the corner is on the left: dragging left grows
        assertEquals(4, v.columns());
        assertEquals(4, v.offsetSide());
        Rect r = PanelLayout.compute(v, SCREEN);
        assertEquals(427 - 4, r.x() + r.w(), "the right edge stays");
        assertEquals(2, PanelLayout.resize(new Values(false, 4, 10, 100, 4), SCREEN, 500, 0).columns() , "dragging right shrinks to the minimum");
    }

    @Test
    void sizeHasLimits() {
        Values big = PanelLayout.resize(LEFT, SCREEN, 5000, 5000);
        assertEquals(4, big.columns(), "at most the room up to the container");
        assertEquals(0, big.offsetBottom(), "and at most to the bottom of the screen");
        Values small = PanelLayout.resize(LEFT, SCREEN, -5000, -5000);
        assertEquals(2, small.columns());
        assertEquals(PanelLayout.minHeight(), PanelLayout.compute(small, SCREEN).h());
    }

    @Test
    void withATabColumnTheCellsStayCellsOfTheGrid() {
        Screen tabs = new Screen(427, 240, 125, 301, 22);
        // (123 - 4 - 10 - 22) / 25 = 3 columns fit
        Values v = PanelLayout.resize(new Values(true, 4, 10, 10, 2), tabs, 50, 0);
        assertEquals(3, v.columns());
        assertEquals(3 * 25 + 10 + 22, PanelLayout.compute(v, tabs).w());
        assertEquals(3, PanelLayout.resize(new Values(true, 4, 10, 10, 2), tabs, 28, 0).columns());
    }

    @Test
    void rightClickResetsOnlyItsPart() {
        Values defaults = new Values(false, 3, 5, 7, 6);
        Values moved = new Values(true, 20, 60, 20, 3);
        Values position = PanelLayout.resetPosition(moved, defaults, SCREEN);
        assertFalse(position.left());
        assertEquals(3, position.offsetSide());
        assertEquals(5, position.offsetTop());
        assertEquals(3, position.columns(), "the size is kept");
        assertEquals(PanelLayout.compute(moved, SCREEN).h(), PanelLayout.compute(position, SCREEN).h());
        Values size = PanelLayout.resetSize(moved, defaults, SCREEN);
        assertTrue(size.left());
        assertEquals(20, size.offsetSide(), "the position is kept");
        assertEquals(60, size.offsetTop());
        assertEquals(6, size.columns());
        assertEquals(7, size.offsetBottom());
    }
}
