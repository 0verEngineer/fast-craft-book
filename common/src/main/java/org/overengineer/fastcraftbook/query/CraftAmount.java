package org.overengineer.fastcraftbook.query;

/** How often a click crafts (Shift + click, or the amount set with the mouse wheel), counted in items of the result. Headless. */
public final class CraftAmount {
    /** Crafts whose ingredients fit into the grid at once (a full stack per slot). */
    public static final int GRID_SETS = 64;
    /** Items the mouse wheel goes up to: a full inventory. */
    public static final int MAX_ITEMS = 2304;

    private CraftAmount() {
    }

    /**
     * Crafts for at most {@code items} items of a recipe that makes {@code perCraft} at once, but always one: 64 planks
     * are 16 crafts, 64 items of a recipe that makes 3 are 21 crafts (63 items).
     */
    public static int crafts(int items, int perCraft) {
        return Math.max(1, items / Math.max(1, perCraft));
    }

    /**
     * The number of crafts after one step of the mouse wheel. The step counts items like the options do, but it is always at
     * least one craft (planks go 4, 8, 12 with a step of 1). A large step up from a single craft goes to the step itself:
     * 16, 32, 48 and not 17, 33, 49.
     *
     * @param max crafts the ingredients are enough for
     */
    public static int scrolled(int crafts, int items, int perCraft, boolean up, int max) {
        int per = Math.max(1, perCraft);
        int step = Math.max(1, (items + per - 1) / per);
        int next = !up ? crafts - step : crafts == 1 && step > 1 ? step : crafts + step;
        return Math.max(1, Math.min(next, max));
    }

    /** Results that are picked up in one go: as many as fit on the cursor, as were asked for and as the grid holds. */
    public static int batch(int remaining, int perCraft, int maxStack, int gridSets) {
        return Math.max(1, Math.min(Math.min(remaining, gridSets), maxStack / Math.max(1, perCraft)));
    }
}
