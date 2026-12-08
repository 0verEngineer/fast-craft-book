package org.overengineer.fastcraftbook.viewer;

import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.platform.Platform;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * "JEI/EMI Optimizations" (mod id jeioptimizations) publishes JEI's runtime at the join and adds
 * slow plugins' recipes afterwards, in the background. An index built at
 * {@code onRuntimeAvailable} then misses most recipes (ATM10: 21k of 287k, nothing craftable).
 * Its {@code Load.loading()} is true until those recipes are in; read by reflection, the mod has
 * no API. Without the mod (or if the method is gone) recipes count as complete.
 * <p>
 * Used by the JEI backend and by EMI's (EMI reads JEI's plugins through JEMI; the mod reloads EMI
 * once its recipes are in, so an EMI index built before that would be thrown away).
 */
public final class DeferredJeiRecipes {
    private static final String LOAD_CLASS = "net.feelix.jeioptimizations.jei.Load";
    private static final @Nullable MethodHandle LOADING = find();
    /** {@code Load.progress()}: the mod's own progress value for its loading bar (public, same class as {@code loading()}). */
    private static final @Nullable MethodHandle PROGRESS = findProgress();
    /** The highest percentage shown during the current wait: the mod's value can fall back when its search phase starts. */
    private static volatile int shownPercent = -1;
    /** In-game test: pretend recipes are still being added. */
    public static volatile boolean debugHold;
    /** In-game test: the mod's progress value (0..1) while {@link #debugHold} is set; negative: none. */
    public static volatile float debugProgress = -1;

    private DeferredJeiRecipes() {
    }

    private static @Nullable MethodHandle find() {
        if (!Platform.get().isModLoaded("jeioptimizations")) {
            return null;
        }
        try {
            Class<?> load = Class.forName(LOAD_CLASS, false, DeferredJeiRecipes.class.getClassLoader());
            MethodHandle h = MethodHandles.publicLookup().findStatic(load, "loading", MethodType.methodType(boolean.class));
            if (Diagnostics.debug()) {
                Diagnostics.debug("JEI/EMI Optimizations found: the index waits for its deferred recipes");
            }
            return h;
        } catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            Diagnostics.warn("JEI/EMI Optimizations found but its loading state is not readable ({}); "
                    + "the book may index before its deferred recipes are in", e.toString());
            return null;
        }
    }

    private static @Nullable MethodHandle findProgress() {
        if (LOADING == null) {
            return null;
        }
        try {
            Class<?> load = Class.forName(LOAD_CLASS, false, DeferredJeiRecipes.class.getClassLoader());
            return MethodHandles.publicLookup().findStatic(load, "progress", MethodType.methodType(float.class));
        } catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            if (Diagnostics.debug()) {
                Diagnostics.debug("JEI/EMI Optimizations has no readable progress value ({}): the waiting text has no percentage", e.toString());
            }
            return null;
        }
    }

    /**
     * How far the mod says it is with the deferred recipes, in percent (0 to 99), or -1 when it does not say: the mod is
     * not there, its progress method is not readable, or it is not loading. It is the value of the mod's own loading
     * bar, read as it is (only never shown falling back); nothing is estimated here.
     */
    public static int progressPercent() {
        float p;
        if (debugHold) {
            p = debugProgress;
        } else if (PROGRESS == null || !loading()) {
            shownPercent = -1;
            return -1;
        } else {
            try {
                p = (float) PROGRESS.invokeExact();
            } catch (Throwable t) {
                return -1;
            }
        }
        if (!(p >= 0)) {
            return -1;
        }
        int percent = Math.min(99, (int) (p * 100));
        if (percent < shownPercent) {
            percent = shownPercent;
        }
        shownPercent = percent;
        return percent;
    }

    /** A new wait starts (world left): the next percentage may start low again. */
    public static void resetProgress() {
        shownPercent = -1;
    }

    /** True while deferred JEI recipes are still being added. */
    public static boolean loading() {
        if (debugHold) {
            return true;
        }
        if (LOADING == null) {
            return false;
        }
        try {
            return (boolean) LOADING.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }
}
