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
    /** In-game test: pretend recipes are still being added. */
    public static volatile boolean debugHold;

    private DeferredJeiRecipes() {
    }

    private static @Nullable MethodHandle find() {
        if (!Platform.get().isModLoaded("jeioptimizations")) {
            return null;
        }
        try {
            Class<?> load = Class.forName(LOAD_CLASS, false, DeferredJeiRecipes.class.getClassLoader());
            MethodHandle h = MethodHandles.publicLookup().findStatic(load, "loading", MethodType.methodType(boolean.class));
            if (Diagnostics.ENABLED) {
                Diagnostics.LOG.info("[diag] JEI/EMI Optimizations found: the index waits for its deferred recipes");
            }
            return h;
        } catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            Diagnostics.LOG.warn("JEI/EMI Optimizations found but its loading state is not readable ({}); "
                    + "the book may index before its deferred recipes are in", e.toString());
            return null;
        }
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
