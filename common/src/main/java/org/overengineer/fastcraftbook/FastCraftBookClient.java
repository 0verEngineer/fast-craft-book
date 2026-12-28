package org.overengineer.fastcraftbook;

import net.minecraft.client.Minecraft;
import org.overengineer.fastcraftbook.feature.ChainCrafter;
import org.overengineer.fastcraftbook.feature.StackCrafter;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.feature.ModNameProvider;
import org.overengineer.fastcraftbook.feature.FavoriteManager;
import org.overengineer.fastcraftbook.feature.UpdateNotifier;
import org.overengineer.fastcraftbook.platform.Platform;
import org.overengineer.fastcraftbook.query.StationResolver;
import org.overengineer.fastcraftbook.ui.BookController;
import org.overengineer.fastcraftbook.ui.BookPanel;
import org.overengineer.fastcraftbook.ui.CreativeTabFilter;
import org.overengineer.fastcraftbook.viewer.Viewers;

/**
 * Loader-independent start and the hooks the loader modules call from their events: client tick,
 * logout, config reload. Screen events go to {@link BookController}.
 */
public final class FastCraftBookClient {
    public static final String MOD_ID = "fastcraftbook";

    private FastCraftBookClient() {
    }

    /** Called once by the loader module, after {@link Platform#set}. */
    public static void init() {
        if (!Viewers.anyInstalled()) {
            Diagnostics.warn("No recipe viewer installed (JEI, EMI or REI): the book has no recipes to show");
        }
        BookRuntime.addIndexListener(() -> {
            StationResolver.clear();
            FavoriteManager.onIndexChanged();
            BookPanel.onIndexChanged();
            CreativeTabFilter.schedulePrebuild();
            ModNameProvider.clear(); // the language may have changed
            BookController.invalidate();
        });
    }

    private static boolean configApplied;

    /** End of every client tick. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!configApplied && FastCraftBookConfig.SPEC.isLoaded()) {
            // the loaders load the client config after construction; no loader-specific event needed
            configApplied = true;
            configChanged();
        }
        BookRuntime.tick(mc);
        InstantCraftManager.tick(mc);
        ChainCrafter.tick(mc);
        StackCrafter.tick(mc);
        CreativeTabFilter.tick(mc);
        BookPanel.tickSearch(mc);
        BookController.tick(mc);
        if (configApplied) {
            UpdateNotifier.tick(mc);
        }
    }

    /** The player leaves the world or server. */
    public static void loggingOut() {
        BookRuntime.reset();
        InstantCraftManager.disarm();
        ChainCrafter.stop();
        StackCrafter.stop();
        CreativeTabFilter.clear();
        BookController.reset();
    }

    /** Settings button: build the index again from the recipe viewer, without the disk cache. */
    public static void regenerateRecipes() {
        CreativeTabFilter.clear();
        BookRuntime.regenerate();
    }

    /** The config file changed; may be called from any thread. */
    public static void configReloaded() {
        Minecraft.getInstance().execute(() -> {
            configChanged();
            BookController.invalidate();
        });
    }

    /** Client thread: applies the log level and writes what changed into the debug log. */
    private static void configChanged() {
        FastCraftBookConfig.applyLogLevel();
        String changed = FastCraftBookConfig.changedValues();
        if (changed != null && Diagnostics.debug()) {
            Diagnostics.debug("config changed: {}", changed);
        }
    }

    /** The loader's config watcher reloaded the file (its own thread). */
    public static void configFileReloaded() {
        FastCraftBookConfig.fileReloaded();
        configReloaded();
    }
}
