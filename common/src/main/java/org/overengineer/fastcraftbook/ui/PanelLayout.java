package org.overengineer.fastcraftbook.ui;

/**
 * The geometry of the side panel, without Minecraft classes (tested headless): where the panel is for a set of
 * values (side, distance to the attached screen edge, to the top and to the bottom, columns), and the values that a
 * mouse drag on the move or the size button gives.
 *
 * <p>The values are the config's panel options ({@code panelSide}, {@code panelOffsetSide}, {@code panelOffsetTop},
 * {@code panelOffsetBottom}, {@code panelColumns}), in GUI pixels. The height is {@code screen height - top - bottom}
 * (a window that gets taller makes the panel taller), the width is a number of columns of one cell each.
 *
 * <p>The values belong to the screen size they were made at. For another one (GUI scale, window size) {@link #adapt}
 * converts them in proportion and {@link #fit} makes them fit, so that a panel shows wherever one of the minimal width
 * has room. Neither result is ever written: back at the old size the panel is exactly where it was.
 */
public final class PanelLayout {
    public static final int CELL = 25;
    public static final int PAD = 5;
    public static final int HEADER_H = 18;
    public static final int FOOTER_H = 20;
    public static final int ROW_H = 20;
    /** The room the panel may not enter between itself and the container, in pixels. */
    public static final int GAP = 2;
    /** A panel is at least this many columns wide (fewer: it does not fit, the book shows only its toggle). */
    public static final int MIN_COLUMNS = 2;
    /** Fitting gives up distance to the screen edge before it goes below this many columns. */
    private static final int GOOD_COLUMNS = 3;
    /**
     * What an adapted panel leaves free at the screen edge for the recipe viewer's list there: the bookmarks or favorites on
     * the left (JEI needs 48 px for the two columns it shows at least, its buttons end at 48; EMI and REI need less).
     */
    public static final int EDGE_LIST_W = 60;
    /** The most columns the config allows ({@code panelColumns}), so that a size from the mouse can become the default. */
    public static final int MAX_COLUMNS = 12;

    private PanelLayout() {
    }

    /** The values the panel is laid out from. */
    public record Values(boolean left, int offsetSide, int offsetTop, int offsetBottom, int columns) {
    }

    /**
     * What the screen gives: its size, the container's horizontal extent ({@code hostLeft} inclusive,
     * {@code hostRight} exclusive) and the width of the vertical tab column that the panel has next to its grid.
     */
    public record Screen(int width, int height, int hostLeft, int hostRight, int tabColumn) {
    }

    /** Where the panel is: {@code columns} is what fits of the wanted number, {@code sideAvailable} whether two fit. */
    public record Rect(int x, int y, int w, int h, int columns, boolean sideAvailable) {
    }

    /** The lowest the panel gets: header, two rows of cells, the category row and the footer. */
    public static int minHeight() {
        return 2 * PAD + HEADER_H + FOOTER_H + 2 * CELL + 2 * ROW_H;
    }

    /** Header and footer of a panel up to this inner width do not hold everything in one row (three columns). */
    public static boolean narrow(int innerWidth) {
        return innerWidth <= 3 * CELL + 10;
    }

    /** The lowest a panel with that many columns gets: a narrow one has rows of their own for the search field and the pager. */
    public static int minHeight(int columns, Screen s) {
        return minHeight() + (narrow(columns * CELL + s.tabColumn) ? 44 : 0);
    }

    /** Pixels between the attached screen edge (offset 0) and the container on that side. */
    public static int room(boolean left, Screen s) {
        return left ? s.hostLeft - GAP : s.width - s.hostRight - GAP;
    }

    private static int maxColumns(boolean left, int offsetSide, Screen s) {
        return (room(left, s) - offsetSide - 2 * PAD - s.tabColumn) / CELL;
    }

    /**
     * The values for this screen, when they were made on one that was {@code refHeight} high with {@code refRoom}
     * pixels beside the container ({@link #room}): the distances keep their proportion. A reference of 0 or less is
     * unknown and leaves the pixels as they are.
     */
    public static Values adapt(Values v, int refHeight, int refRoom, Screen s) {
        int side = Math.max(scale(v.offsetSide, room(v.left, s), refRoom), edge(v));
        return new Values(v.left, side, scale(v.offsetTop, s.height, refHeight),
                scale(v.offsetBottom, s.height, refHeight), Math.max(MIN_COLUMNS, v.columns));
    }

    /** The distance to the screen edge that adapting keeps; a panel that was put closer to the edge stays there. */
    private static int edge(Values v) {
        return Math.min(Math.max(0, v.offsetSide), EDGE_LIST_W);
    }

    private static int scale(int value, int now, int ref) {
        int v = Math.max(0, value);
        return ref <= 0 || now == ref ? v : (int) Math.min(Integer.MAX_VALUE / 4, Math.round(v * (double) Math.max(0, now) / ref));
    }

    /**
     * The values with which a panel fits, changed as little as possible, in this order: fewer columns (not below three,
     * {@link #compute} does that), less distance to the screen edge (not below {@link #EDGE_LIST_W}), two columns, the
     * place of the viewer's list at the edge (it shows again when the book is closed), the other side of the container. Only
     * when neither side holds two columns the values come back unchanged and {@link Rect#sideAvailable} is false.
     */
    public static Values fit(Values v, Screen s) {
        Values here = fitSide(v, s);
        if (here == null) {
            here = fitSide(new Values(!v.left, v.offsetSide, v.offsetTop, v.offsetBottom, v.columns), s);
        }
        return here == null ? v : here;
    }

    private static Values fitSide(Values v, Screen s) {
        for (int edge : new int[]{edge(v), 0}) {
            for (int least : new int[]{Math.min(v.columns, GOOD_COLUMNS), MIN_COLUMNS}) {
                int most = room(v.left, s) - 2 * PAD - s.tabColumn - least * CELL; // the largest distance with that many columns
                if (most >= edge) {
                    return v.offsetSide <= most ? v : new Values(v.left, most, v.offsetTop, v.offsetBottom, v.columns);
                }
            }
        }
        return null;
    }

    /**
     * Where the book's button ({@code w} x {@code h}) is while the panel is not shown, as {x, y}; always completely on the
     * screen. With room for the panel it is the button's place in the open panel, so it does not move when it is clicked.
     * Without: at the wanted distances, and if that covers the container beside, above or below it; if there is no such
     * place, in the screen's corner.
     *
     * @param v          fitted values
     * @param hostTop    the container's top edge
     * @param hostBottom the container's bottom edge (exclusive)
     */
    public static int[] button(Values v, Screen s, int hostTop, int hostBottom, int w, int h) {
        Rect r = compute(v, s);
        boolean panel = r.sideAvailable;
        int x = clamp(panel ? r.x + PAD : v.left ? v.offsetSide : s.width - v.offsetSide - w, s.width - w);
        int y = clamp(panel ? r.y + PAD : v.offsetTop, s.height - h);
        if (panel || x + w <= s.hostLeft || x >= s.hostRight || y + h <= hostTop || y >= hostBottom) {
            return new int[]{x, y};
        }
        int left = s.hostLeft - GAP - w;
        int right = s.hostRight + GAP;
        for (boolean side : new boolean[]{v.left, !v.left}) {
            if (side ? left >= 0 : right + w <= s.width) {
                return new int[]{side ? left : right, y};
            }
        }
        if (hostTop - GAP - h >= 0) {
            return new int[]{x, hostTop - GAP - h};
        }
        if (hostBottom + GAP + h <= s.height) {
            return new int[]{x, hostBottom + GAP};
        }
        return new int[]{0, 0};
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(value, max));
    }

    /** The panel for the values; offsets larger than the screen allows shrink to a minimal usable panel. */
    public static Rect compute(Values v, Screen s) {
        int c = Math.min(v.columns, maxColumns(v.left, v.offsetSide, s));
        boolean available = c >= MIN_COLUMNS;
        c = Math.max(c, MIN_COLUMNS);
        int w = c * CELL + 2 * PAD + s.tabColumn;
        int x = v.left ? v.offsetSide : s.width - v.offsetSide - w;
        int minH = minHeight(c, s);
        int y = Math.max(0, Math.min(v.offsetTop, s.height - minH));
        int h = Math.max(Math.min(minH, s.height - y), s.height - y - v.offsetBottom);
        return new Rect(x, y, w, h, c, available);
    }

    /** True if a panel of the minimal width fits between that screen edge and the container. */
    private static boolean fits(boolean left, Screen s) {
        return maxColumns(left, 0, s) >= MIN_COLUMNS;
    }

    /**
     * The move button was dragged by ({@code dx}, {@code dy}) GUI pixels from where it was pressed: the panel moves
     * with the mouse, within the screen and without entering the container. When more than half of the panel is on the
     * other side of the container's middle the side changes (if the panel fits there), and the distance is counted from
     * the new edge. The size stays.
     */
    public static Values move(Values start, Screen s, int dx, int dy) {
        Rect r = compute(start, s);
        int nx = r.x + dx;
        int ny = Math.max(0, Math.min(r.y + dy, Math.max(0, s.height - r.h)));
        boolean left = start.left;
        boolean wantLeft = 2 * nx + r.w < s.hostLeft + s.hostRight;
        if (wantLeft != left && fits(wantLeft, s)) {
            left = wantLeft;
        }
        int offset = left ? nx : s.width - (nx + r.w);
        offset = Math.max(0, Math.min(offset, Math.max(0, room(left, s) - r.w)));
        int bottom = Math.max(0, s.height - ny - r.h);
        return new Values(left, offset, ny, bottom, r.columns);
    }

    /**
     * The size button (at the corner on the container's side, bottom) was dragged by ({@code dx}, {@code dy}): the
     * height follows the mouse to the pixel (the distance to the bottom changes), the width in steps of one column.
     * On the right side the panel grows to the left, so the distance to the screen edge stays. At least two columns
     * and the minimal height, at most the room up to the container and the screen's bottom.
     */
    public static Values resize(Values start, Screen s, int dx, int dy) {
        Rect r = compute(start, s);
        int growX = start.left ? dx : -dx;
        double wantColumns = (r.w + growX - 2 * PAD - s.tabColumn) / (double) CELL;
        int maxCols = Math.max(MIN_COLUMNS, Math.min(MAX_COLUMNS, maxColumns(start.left, start.offsetSide, s)));
        int columns = Math.max(MIN_COLUMNS, Math.min((int) Math.round(wantColumns), maxCols));
        int minH = Math.min(minHeight(columns, s), s.height - r.y);
        int h = Math.max(minH, Math.min(r.h + dy, s.height - r.y));
        return new Values(start.left, start.offsetSide, r.y, s.height - r.y - h, columns);
    }

    /**
     * Right click on the move button: side, distance to the edge and to the top back to the defaults, the size kept
     * (the wanted columns as they are, not what fitted at the old place).
     */
    public static Values resetPosition(Values current, Values defaults, Screen s) {
        Rect r = compute(current, s);
        int top = Math.max(0, Math.min(defaults.offsetTop, Math.max(0, s.height - r.h)));
        return new Values(defaults.left, defaults.offsetSide, top, Math.max(0, s.height - top - r.h), current.columns);
    }

    /** Right click on the size button: the width and the distance to the bottom back to the defaults, the position kept. */
    public static Values resetSize(Values current, Values defaults, Screen s) {
        Rect r = compute(current, s);
        return new Values(current.left, current.offsetSide, r.y, defaults.offsetBottom, defaults.columns);
    }
}
