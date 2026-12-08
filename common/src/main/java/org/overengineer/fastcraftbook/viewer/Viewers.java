package org.overengineer.fastcraftbook.viewer;

import org.overengineer.fastcraftbook.platform.Platform;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.BookRuntime;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.FastCraftBookConfig.RecipeViewerChoice;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The installed recipe viewers and which one is used for what (config {@code recipeViewer}).
 *
 * <ul>
 *   <li>{@link #source()}: where the index reads its recipes from. AUTO prefers JEI, the path
 *       measured in large packs, then EMI, then REI. With EMI installed JEI's runtime never
 *       starts for plugins (EMI loads them itself), so EMI is the source then.</li>
 *   <li>{@link #lookup()}: which viewer "show recipe" and "show usages" open. AUTO prefers the
 *       one players see: EMI (often installed together with JEI for its plugins), then REI,
 *       then JEI.</li>
 * </ul>
 * A viewer configured explicitly is used for both, as long as it is installed and ready.
 * Backends register themselves from their mod's plugin entry point, so their classes are only
 * loaded when the mod is present.
 */
public final class Viewers {
    /** Mod ids of the supported viewers, in the order AUTO uses for the recipe source. */
    private static final String[] SOURCE_ORDER = {"jei", "emi", "rei"};
    private static final String[] LOOKUP_ORDER = {"emi", "rei", "jei"};
    private static final String[][] MOD_IDS = {{"jei", "jei"}, {"emi", "emi"}, {"rei", "roughlyenoughitems"}};

    private static final List<RecipeViewer> REGISTERED = new CopyOnWriteArrayList<>();
    // client thread: last polled readiness of viewers that do not announce it
    private static final java.util.Map<RecipeViewer, Boolean> POLLED = new java.util.IdentityHashMap<>();

    private Viewers() {
    }

    /** Called once per backend, from its mod's plugin entry point. */
    public static void register(RecipeViewer viewer) {
        for (RecipeViewer v : REGISTERED) {
            if (v.id().equals(viewer.id())) {
                return;
            }
        }
        REGISTERED.add(viewer);
    }

    /**
     * Client tick: reports readiness changes of viewers that do not announce them (EMI finishes
     * its reload on a worker thread and has no event for it).
     */
    public static void tick() {
        for (RecipeViewer v : REGISTERED) {
            if (v.announcesReadiness()) {
                continue;
            }
            boolean ready = v.isReady();
            Boolean was = POLLED.put(v, ready);
            if (was == null ? ready : was != ready) {
                if (ready) {
                    BookRuntime.onViewerAvailable(v);
                } else {
                    BookRuntime.onViewerUnavailable(v);
                }
            }
        }
    }

    /** The viewer to read recipes from, or null while none is ready. */
    public static @Nullable RecipeViewer source() {
        RecipeViewer chosen = chosen();
        if (chosen != null) {
            return chosen;
        }
        // with EMI installed, JEI runs under EMI's control (EMI loads the JEI plugins itself) and
        // its own recipe lists can be empty or incomplete; whether JEI's runtime reaches plugins at
        // all depends on load order. So AUTO waits for EMI then instead of reading JEI meanwhile.
        if (Platform.installed() && Platform.get().isModLoaded("emi")) {
            return ready("emi");
        }
        return first(SOURCE_ORDER);
    }

    /** The viewer that "show recipe" and "show usages" open, or null while none is ready. */
    public static @Nullable RecipeViewer lookup() {
        RecipeViewer chosen = chosen();
        return chosen != null ? chosen : first(LOOKUP_ORDER);
    }

    /** "installed: jei (ready), rei (not ready)" for the debug log and the diagnostics report. */
    public static String describe() {
        StringBuilder sb = new StringBuilder("installed: ");
        int n = 0;
        for (String[] m : MOD_IDS) {
            if (Platform.installed() && Platform.get().isModLoaded(m[1])) {
                sb.append(n++ == 0 ? "" : ", ").append(m[0]).append(ready(m[0]) != null ? " (ready)" : " (not ready)");
            }
        }
        return n == 0 ? "no viewer installed" : sb.toString();
    }

    /**
     * The name ("JEI", "EMI", "REI") of the viewer the book is waiting for while none is ready: the configured one
     * if it is installed, else what AUTO will take (EMI if installed, else JEI, else REI). Null without any viewer mod.
     */
    public static @Nullable String expectedName() {
        String id = expectedId();
        return id == null ? null : id.toUpperCase(java.util.Locale.ROOT);
    }

    /** Id ("jei", "emi", "rei") of the viewer that will be the source once it is ready, or null if none is installed. */
    public static @Nullable String expectedId() {
        if (!Platform.installed()) {
            return null;
        }
        RecipeViewerChoice choice = FastCraftBookConfig.enumValue(FastCraftBookConfig.RECIPE_VIEWER);
        if (choice != RecipeViewerChoice.AUTO && installed(choice.name().toLowerCase(java.util.Locale.ROOT))) {
            return choice.name().toLowerCase(java.util.Locale.ROOT);
        }
        for (String id : new String[]{"emi", "jei", "rei"}) { // EMI first: with it installed JEI's runtime is EMI's
            if (installed(id)) {
                return id;
            }
        }
        return null;
    }

    private static boolean installed(String id) {
        for (String[] m : MOD_IDS) {
            if (m[0].equals(id)) {
                return Platform.get().isModLoaded(m[1]);
            }
        }
        return false;
    }

    /** True if at least one supported viewer mod is installed (the book is useless without). */
    public static boolean anyInstalled() {
        if (!Platform.installed()) {
            return true;
        }
        for (String[] m : MOD_IDS) {
            if (Platform.get().isModLoaded(m[1])) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable RecipeViewer chosen() {
        RecipeViewerChoice choice = FastCraftBookConfig.enumValue(FastCraftBookConfig.RECIPE_VIEWER);
        if (choice == RecipeViewerChoice.AUTO) {
            return null;
        }
        RecipeViewer v = ready(choice.name().toLowerCase(java.util.Locale.ROOT));
        return v; // not installed or not ready: fall back to AUTO
    }

    private static @Nullable RecipeViewer first(String[] order) {
        for (String id : order) {
            RecipeViewer v = ready(id);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static @Nullable RecipeViewer ready(String id) {
        for (RecipeViewer v : REGISTERED) {
            if (v.id().equals(id) && v.isReady()) {
                return v;
            }
        }
        return null;
    }
}
