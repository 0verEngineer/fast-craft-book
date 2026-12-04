package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.function.Supplier;

/**
 * What the loader-neutral test harness needs from the loader's test glue
 * ({@code NeoForgeDevTest}, {@code FabricDevTest}). The glue also forwards its events to
 * {@link DevTest} and {@link BackgroundWindow}.
 */
interface DevHooks {
    /** A mouse press through the loader's screen event path (not the real mouse). */
    void click(Screen screen, double x, double y, int button);

    /** A typed character through the loader's screen event path, then the screen itself. */
    void type(Screen screen, char c);

    /**
     * A key press through the loader's screen event path, then the screen itself if nothing cancelled it.
     * True if the event was cancelled (consumed by the book or another mod).
     */
    boolean key(Screen screen, int key, int scan, int modifiers);

    /**
     * A mouse wheel step through the loader's screen event path (positive = up), then the screen itself if nothing
     * cancelled it. NeoForge reads the position from the game's mouse (hover first). True if cancelled.
     */
    boolean scroll(Screen screen, double x, double y, double deltaY);

    /** A mouse release through the loader's screen event path, then the screen. True if cancelled. */
    boolean release(Screen screen, double x, double y, int button);

    /** Storage test networks for the storage mods of this loader that are loaded. */
    List<Supplier<TestNetwork>> storageNetworks();

    /** True if the GPU-synced timing around the book's render hook is available. */
    boolean measuresBook();

    final class Holder {
        static DevHooks hooks;

        private Holder() {
        }
    }

    static void set(DevHooks hooks) {
        Holder.hooks = hooks;
    }

    static DevHooks get() {
        return Holder.hooks;
    }
}
