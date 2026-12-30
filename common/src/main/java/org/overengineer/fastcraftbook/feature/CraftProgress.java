package org.overengineer.fastcraftbook.feature;

import org.jetbrains.annotations.Nullable;

/**
 * How far the running craft is: crafts done and to do of {@link ChainCrafter} (intermediates) and {@link StackCrafter}, of
 * which only one runs at a time. The panel draws it as a bar. Headless; client thread only.
 */
public final class CraftProgress {
    /** Shorter crafts show no bar, it would only flicker. */
    static final long SHOW_AFTER_NANOS = 500_000_000L;

    private static @Nullable CraftProgress current;

    private int total;
    private int done;
    private long started;

    private CraftProgress(int total, long now) {
        this.total = total;
        this.started = now;
    }

    static void begin(int crafts, long now) {
        current = new CraftProgress(crafts, now);
    }

    static void advance(int crafts) {
        if (current != null) {
            current.done += crafts;
        }
    }

    /** More of the same was asked for. */
    static void extend(int crafts) {
        if (current != null) {
            current.total += crafts;
        }
    }

    /** The craft that just began continues {@code before}: what that one made counts too. */
    static void precededBy(@Nullable CraftProgress before) {
        if (current != null && before != null) {
            current.total += before.done;
            current.done += before.done;
            current.started = before.started;
        }
    }

    static void end() {
        current = null;
    }

    static @Nullable CraftProgress current() {
        return current;
    }

    /** The running craft if it is worth a bar: more than one craft, and it already takes a while. */
    public static @Nullable CraftProgress visible(long now) {
        CraftProgress p = current;
        return p != null && p.total > 1 && now - p.started >= SHOW_AFTER_NANOS ? p : null;
    }

    public int percent() {
        return total <= 0 ? 0 : Math.max(0, Math.min(100, (int) (100L * done / total)));
    }
}
