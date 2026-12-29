package org.overengineer.fastcraftbook;

import net.minecraft.client.Minecraft;
import org.overengineer.fastcraftbook.compat.StorageNetworks;
import org.overengineer.fastcraftbook.index.RecipeIndex;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.viewer.DeferredJeiRecipes;
import org.overengineer.fastcraftbook.viewer.RecipeViewer;
import org.overengineer.fastcraftbook.viewer.Viewers;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A short report for bug reports: versions, recipe viewer, index numbers, JEI/EMI Optimizations,
 * log level and the last warnings. The settings button copies it to the clipboard,
 * {@code /fastcraftbook diag} writes it to the chat and the log. Client thread.
 */
public final class DiagnosticsReport {
    /** Mods whose versions matter for a report: loaders, viewers, storage mods, companions. */
    private static final Set<String> MODS = Set.of("fastcraftbook", "minecraft", "neoforge", "forge", "fabricloader",
            "fabric-api", "forgeconfigapiport", "modmenu", "jei", "emi", "roughlyenoughitems", "jeioptimizations", "ae2",
            "ae2jeiintegration", "refinedstorage", "mekanism", "sophisticatedcore", "sophisticatedstorage",
            "sophisticatedbackpacks", "travelersbackpack");

    /** Where the settings button puts the report; the in-game test swaps it so the user's clipboard stays untouched. */
    public static Consumer<String> clipboard = text -> Minecraft.getInstance().keyboardHandler.setClipboard(text);
    /** In-game test: how often the command ran. */
    public static volatile int debugCommandRuns;

    private DiagnosticsReport() {
    }

    public static String build() {
        StringBuilder sb = new StringBuilder("Fast Craft Book diagnostics\n");
        if (Platform.installed()) {
            sb.append("loader: ").append(Platform.get().loader()).append('\n');
            sb.append("mods:");
            Platform.get().modVersions().stream()
                    .filter(m -> MODS.contains(m.substring(0, Math.max(0, m.indexOf('@')))))
                    .sorted()
                    .forEach(m -> sb.append(' ').append(m));
            sb.append(" (").append(Platform.get().modVersions().size()).append(" mods in total)\n");
        }
        RecipeViewer source = Viewers.source();
        RecipeViewer lookup = Viewers.lookup();
        RecipeViewer built = BookRuntime.viewer();
        sb.append("recipe viewer: ").append(Viewers.describe())
                .append("; recipeViewer=").append(FastCraftBookConfig.enumValue(FastCraftBookConfig.RECIPE_VIEWER))
                .append(", source ").append(source == null ? "none" : source.id())
                .append(", index from ").append(built == null ? "none" : built.id())
                .append(", show recipe/usages ").append(lookup == null ? "none" : lookup.id()).append('\n');
        RecipeIndex idx = BookRuntime.index();
        BookRuntime.BuildReport b = BookRuntime.lastBuild;
        sb.append("index: ");
        if (idx == null) {
            sb.append(source == null ? "none (no recipe viewer ready)" : "not built yet");
        } else {
            sb.append("recipes=").append(idx.recipeCount).append(" ingredients=").append(idx.ingredientCount)
                    .append(" categories=").append(idx.categoryCount());
        }
        if (b != null) {
            sb.append("; last build ").append(String.format(java.util.Locale.ROOT, "%.0f", b.millis())).append(" ms, ")
                    .append(b.reused() > 0 ? "from cache (cached=" + b.reused() + " read=" + b.read().size() + ")" : "fresh")
                    .append(", recipes left out=").append(b.failed());
        }
        sb.append("; includeHiddenRecipes=").append(FastCraftBookConfig.includeHiddenRecipes()).append('\n');
        boolean jeiOpt = Platform.installed() && Platform.get().isModLoaded("jeioptimizations");
        sb.append("JEI/EMI Optimizations: ").append(!jeiOpt ? "not installed"
                : DeferredJeiRecipes.loading() ? "installed, still adding recipes (the index waits)" : "installed, recipes complete").append('\n');
        List<String> adapters = Platform.installed() ? StorageNetworks.adapterNames() : List.of();
        sb.append("storage adapters: ").append(adapters.isEmpty() ? "none" : String.join(", ", adapters))
                .append("; countNetworkStorage=").append(FastCraftBookConfig.bool(FastCraftBookConfig.COUNT_NETWORK_STORAGE)).append('\n');
        Minecraft mc = Minecraft.getInstance();
        sb.append("language: ").append(mc.options.languageCode)
                .append("; screen: ").append(mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getName()).append('\n');
        sb.append("GUI scale: option ").append(mc.options.guiScale().get()).append(", used ").append(mc.getWindow().getGuiScale())
                .append(" (").append(mc.getWindow().getGuiScaledWidth()).append('x').append(mc.getWindow().getGuiScaledHeight()).append(")\n");
        sb.append("book on the last container screen: ")
                .append(org.overengineer.fastcraftbook.ui.BookController.describeLast()).append('\n');
        Path log = DebugLog.path();
        sb.append("log level: ").append(Diagnostics.levelName(Diagnostics.level()))
                .append(Diagnostics.debug() && log != null ? " (debug log: logs/" + DebugLog.FILE + ")" : "").append('\n');
        List<String> warnings = Diagnostics.recentWarnings();
        sb.append("warnings: ").append(warnings.isEmpty() ? "none" : warnings.size() + " (most recent last)").append('\n');
        for (String w : warnings) {
            sb.append("  ").append(w).append('\n');
        }
        return sb.toString();
    }

    /** Settings button: puts the report on the clipboard. */
    public static void copy() {
        clipboard.accept(build());
    }

    /** {@code /fastcraftbook diag}: the report into the log; the caller sends the lines to the chat. */
    public static List<String> forCommand() {
        debugCommandRuns++;
        String report = build();
        Diagnostics.info("{}", report.stripTrailing());
        return List.of(report.split("\n"));
    }
}
