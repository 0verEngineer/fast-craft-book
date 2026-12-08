package org.overengineer.fastcraftbook.index;

import org.jetbrains.annotations.Nullable;

/**
 * What the book says about the provisional index, the stand read from the cache file at the world join before the
 * recipe viewer is ready: nothing (the index is not provisional or was replaced), "waiting for the viewer", or
 * "checking" while the build from the viewer runs (reading what changed and hashing). The step after that, the index
 * replacing the provisional one, ends the provisional state; the background check of M33 that follows has its own hint.
 * Headless.
 */
public enum ProvisionalPhase {
    NONE,
    /** The viewer is not ready, or has not started the build yet. */
    WAITING,
    /** The build from the viewer runs. */
    CHECKING;

    /**
     * @param provisional the active index is the provisional one
     * @param running     the kind of the index thread's progress, or null if nothing runs
     */
    public static ProvisionalPhase of(boolean provisional, BuildProgress.@Nullable Kind running) {
        if (!provisional) {
            return NONE;
        }
        if (running == null) {
            return WAITING;
        }
        // the check of a finished build belongs to the index that replaced this one
        return running == BuildProgress.Kind.VERIFY ? NONE : CHECKING;
    }
}
