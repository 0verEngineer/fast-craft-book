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

    // ------------------------------------------------------------------ other screen sizes (M39)

    /** A 2560 x 1440 window at a GUI scale, with a 176 wide container in the middle. */
    private static Screen at(int scale) {
        int w = (int) Math.ceil(2560 / (double) scale);
        int h = (int) Math.ceil(1440 / (double) scale);
        return new Screen(w, h, (w - 176) / 2, (w - 176) / 2 + 176, 0);
    }

    private static Values shown(Values v, Screen madeAt, Screen now) {
        return PanelLayout.fit(madeAt == null ? PanelLayout.adapt(v, 0, 0, now)
                : PanelLayout.adapt(v, madeAt.height(), PanelLayout.room(v.left(), madeAt), now), now);
    }

    @Test
    void thePanelShowsAtEveryGuiScale() {
        Values config = new Values(true, 64, 8, 8, 5); // the defaults
        Values far = new Values(true, 220, 8, 8, 8);
        Values wide = new Values(true, 195, 8, 8, 9);
        for (int scale = 1; scale <= 6; scale++) {
            for (Values v : new Values[]{config, far, wide}) {
                Rect r = PanelLayout.compute(shown(v, null, at(scale)), at(scale));
                assertTrue(r.sideAvailable() && r.columns() >= (scale < 6 ? 3 : 2), "scale " + scale + ", " + v + ": " + r);
                assertTrue(r.x() >= PanelLayout.EDGE_LIST_W, "the viewer's bookmarks keep their place: scale " + scale + ", " + v + ": " + r);
            }
        }
        // before M39 the last two had no panel from scale 4 on
        assertFalse(PanelLayout.compute(far, at(4)).sideAvailable());
        assertEquals(new Values(true, 145, 8, 8, 8), shown(far, null, at(4)));
        // set at scale 3: the distance keeps its proportion
        assertEquals(318, shown(wide, at(3), at(2)).offsetSide());
        assertEquals(133, shown(wide, at(3), at(4)).offsetSide());
    }

    @Test
    void theListAtTheEdgeKeepsItsPlaceWhileItCan() {
        Values v = new Values(true, 100, 5, 5, 6);
        // 145 px hold the edge list and three columns, 120 two columns; below that the book comes first
        for (int room = 60; room <= 400; room++) {
            Screen s = new Screen(2 * (room + 2) + 176, 300, room + 2, room + 178, 0);
            Rect r = PanelLayout.compute(PanelLayout.fit(v, s), s);
            assertTrue(r.sideAvailable(), "room " + room);
            assertEquals(room >= 120, r.x() >= 60, "room " + room + ": " + r);
            assertTrue(r.columns() >= (room >= 145 ? 3 : 2), "room " + room + ": " + r);
        }
        // made on a wide screen at 80 from the edge: the proportion would leave 40
        Screen half = new Screen(500, 300, 162, 338, 0);
        assertEquals(60, PanelLayout.adapt(new Values(true, 80, 5, 5, 3), 600, 320, half).offsetSide());
        // put at the edge on purpose: stays at the edge
        assertEquals(0, PanelLayout.fit(PanelLayout.adapt(new Values(true, 0, 5, 5, 6), 600, 320, half), half).offsetSide());
        assertEquals(20, PanelLayout.fit(PanelLayout.adapt(new Values(true, 20, 5, 5, 3), 600, 320, half), half).offsetSide());
    }

    @Test
    void whatFitsStaysAndTheOldSizeGivesTheOldLayout() {
        for (int scale = 1; scale <= 6; scale++) {
            Values v = PanelLayout.move(new Values(true, 10, 10, 20, 3), at(scale), 9, 4);
            assertEquals(v, shown(v, at(scale), at(scale)), "scale " + scale);
            Values r = PanelLayout.move(new Values(false, 10, 10, 20, 3), at(scale), -9, 4);
            assertEquals(r, shown(r, at(scale), at(scale)), "scale " + scale);
        }
    }

    @Test
    void fittingGivesUpAsLittleAsPossible() {
        Screen s = new Screen(400, 240, 112, 288, 0); // 110 px of room: 4 columns at the edge
        assertEquals(new Values(true, 25, 5, 5, 4), PanelLayout.fit(new Values(true, 25, 5, 5, 4), s), "3 columns fit: the distance stays");
        assertEquals(new Values(true, 25, 5, 5, 4), PanelLayout.fit(new Values(true, 60, 5, 5, 4), s), "less distance before two columns");
        assertEquals(new Values(true, 50, 5, 5, 2), PanelLayout.fit(new Values(true, 60, 5, 5, 2), s), "two wanted: two are enough");
        Screen narrow = new Screen(400, 240, 72, 328, 0); // 70 px on both sides: two columns
        assertEquals(2, PanelLayout.compute(PanelLayout.fit(new Values(true, 60, 5, 5, 5), narrow), narrow).columns());
        Screen right = new Screen(400, 240, 20, 200, 0); // no room on the left
        Values other = PanelLayout.fit(new Values(true, 60, 5, 5, 5), right);
        assertFalse(other.left(), "the other side of the container");
        assertTrue(PanelLayout.compute(other, right).sideAvailable());
        Values none = new Values(true, 60, 5, 5, 5);
        assertSame(none, PanelLayout.fit(none, new Screen(300, 240, 20, 280, 0)), "neither side: unchanged, no panel");
    }

    @Test
    void panelAndButtonAreAlwaysOnTheScreen() {
        int none = 0;
        for (int w = 320; w <= 2560; w += 53) {
            for (int h : new int[]{200, 240, 271, 360, 720, 1440}) {
                for (int host : new int[]{100, 176, 248, 320, 500}) {
                    for (int tabs : new int[]{0, 22}) {
                        for (int shift : new int[]{0, 77}) { // the vanilla recipe book moves the container
                            int left = (w - host) / 2 + shift;
                            Screen s = new Screen(w, h, left, left + host, tabs);
                            int top = (h - 166) / 2;
                            boolean room = Math.max(PanelLayout.room(true, s), PanelLayout.room(false, s)) >= 2 * 25 + 10 + tabs;
                            for (boolean side : new boolean[]{true, false}) {
                                for (int off : new int[]{0, 4, 64, 220, 1000}) {
                                    for (int[] ref : new int[][]{{0, 0}, {480, 337}, {-5, -7}, {1, 1}}) {
                                        Values v = PanelLayout.fit(PanelLayout.adapt(new Values(side, off, off, 1000 - off, 5), ref[0], ref[1], s), s);
                                        Rect r = PanelLayout.compute(v, s);
                                        String at = s + " " + v + " " + r;
                                        assertEquals(room, r.sideAvailable(), at);
                                        if (room) {
                                            assertTrue(r.x() >= 0 && r.x() + r.w() <= w && r.y() >= 0 && r.y() + r.h() <= h, at);
                                            assertTrue(r.x() + r.w() <= left || r.x() >= left + host, "beside the container: " + at);
                                        } else {
                                            none++;
                                        }
                                        int[] b = PanelLayout.button(v, s, top, h - top, 20, 18);
                                        assertTrue(b[0] >= 0 && b[0] + 20 <= w && b[1] >= 0 && b[1] + 18 <= h, "button " + at);
                                        if (room) {
                                            assertArrayEquals(new int[]{r.x() + 5, r.y() + 5}, b, "where the open panel has it: " + at);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue(none > 0, "the loop has screens without room");
    }

    @Test
    void theButtonAvoidsTheContainerWhereItCan() {
        Values v = new Values(true, 100, 100, 5, 5);
        assertArrayEquals(new int[]{18, 100}, PanelLayout.button(v, new Screen(300, 240, 40, 260, 0), 37, 203, 20, 18), "beside it");
        assertArrayEquals(new int[]{282, 100}, PanelLayout.button(v, new Screen(310, 240, 5, 280, 0), 37, 203, 20, 18), "the other side");
        assertArrayEquals(new int[]{100, 17}, PanelLayout.button(v, new Screen(300, 240, 10, 290, 0), 37, 203, 20, 18), "above");
        assertArrayEquals(new int[]{100, 205}, PanelLayout.button(v, new Screen(300, 240, 10, 290, 0), 10, 203, 20, 18), "below");
        assertArrayEquals(new int[]{0, 0}, PanelLayout.button(v, new Screen(300, 240, 0, 300, 0), 0, 240, 20, 18), "nowhere: the corner");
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
        assertEquals(PanelLayout.minHeight(2, SCREEN), PanelLayout.compute(small, SCREEN).h());
        assertTrue(PanelLayout.minHeight(3, SCREEN) > PanelLayout.minHeight(4, SCREEN), "a narrow panel has two rows more");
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
        Values moved = new Values(true, 20, 40, 10, 3);
        Values position = PanelLayout.resetPosition(moved, defaults, SCREEN);
        assertFalse(position.left());
        assertEquals(3, position.offsetSide());
        assertEquals(5, position.offsetTop());
        assertEquals(3, position.columns(), "the size is kept");
        assertEquals(PanelLayout.compute(moved, SCREEN).h(), PanelLayout.compute(position, SCREEN).h());
        Values size = PanelLayout.resetSize(moved, defaults, SCREEN);
        assertTrue(size.left());
        assertEquals(20, size.offsetSide(), "the position is kept");
        assertEquals(40, size.offsetTop());
        assertEquals(6, size.columns());
        assertEquals(7, size.offsetBottom());
    }
}
