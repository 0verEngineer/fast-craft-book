package org.overengineer.fastcraftbook.query;

/** How often Shift + click crafts with instant craft: the option counts items of the result. Headless. */
public final class CraftAmount {
    /** Crafts whose ingredients fit into the grid at once (a full stack per slot). */
    public static final int GRID_SETS = 64;

    private CraftAmount() {
    }

    /**
     * Crafts for at most {@code items} items of a recipe that makes {@code perCraft} at once, but always one: 64 planks
     * are 16 crafts, 64 items of a recipe that makes 3 are 21 crafts (63 items).
     */
    public static int crafts(int items, int perCraft) {
        return Math.max(1, items / Math.max(1, perCraft));
    }

    /** Results that are picked up in one go: as many as fit on the cursor, as were asked for and as the grid holds. */
    public static int batch(int remaining, int perCraft, int maxStack, int gridSets) {
        return Math.max(1, Math.min(Math.min(remaining, gridSets), maxStack / Math.max(1, perCraft)));
    }
}
