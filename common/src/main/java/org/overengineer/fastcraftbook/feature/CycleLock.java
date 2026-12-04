package org.overengineer.fastcraftbook.feature;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.overengineer.fastcraftbook.ui.Keys;

/**
 * Rotation of folded alternatives (plan 7.4, cycleLockKey). While the key is held the automatic
 * rotation freezes and the mouse wheel steps through the alternatives instead; releasing the
 * key resumes the rotation from there.
 */
public final class CycleLock {
    private static final int PERIOD_TICKS = 30;
    private static boolean wasLocked;
    private static long frozenTick;
    private static boolean lockedAtStep;
    private static int manualOffset;

    private CycleLock() {
    }

    /** Test hook: pretends the key is (not) held; null = the real keyboard. */
    public static Boolean debugLocked;

    public static boolean isLocked() {
        if (debugLocked != null) {
            return debugLocked;
        }
        Minecraft mc = Minecraft.getInstance();
        InputConstants.Key key = org.overengineer.fastcraftbook.platform.Platform.get().boundKey(Keys.CYCLE_LOCK);
        if (key.getType() != InputConstants.Type.KEYSYM || key.getValue() == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
        return InputConstants.isKeyDown(mc.getWindow().getWindow(), key.getValue());
    }

    /**
     * Whether the key was held when {@link #step()} was last called. Callers that ask once per cell
     * of a frame use this instead of {@link #isLocked()}, which reads the keyboard every time.
     */
    public static boolean lockedAtStep() {
        return lockedAtStep;
    }

    /** Current rotation step, used as index modulo the number of alternatives. */
    public static int step() {
        Minecraft mc = Minecraft.getInstance();
        long ticks = mc.level != null ? mc.level.getGameTime() : System.currentTimeMillis() / 50;
        boolean locked = isLocked();
        if (locked && !wasLocked) {
            frozenTick = ticks;
            manualOffset = 0;
        }
        wasLocked = locked;
        lockedAtStep = locked;
        long base = locked ? frozenTick : ticks;
        return (int) (base / PERIOD_TICKS) + manualOffset;
    }

    /** Mouse wheel while locked. */
    public static void scroll(int delta) {
        manualOffset += delta;
    }

    public static int pick(int step, int size) {
        return size <= 0 ? 0 : Math.floorMod(step, size);
    }
}
