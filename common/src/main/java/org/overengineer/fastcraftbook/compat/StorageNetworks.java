package org.overengineer.fastcraftbook.compat;

import net.minecraft.world.inventory.AbstractContainerMenu;
import org.overengineer.fastcraftbook.platform.Platform;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.FastCraftBookConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The storage network adapters of the mods that are installed. An adapter class is only loaded
 * when its mod is present (the suppliers are not called otherwise), so nothing here requires AE2,
 * Refined Storage, Mekanism or Sophisticated Storage at runtime.
 */
public final class StorageNetworks {
    private static @Nullable List<NetworkStock> adapters;

    private StorageNetworks() {
    }

    private static List<NetworkStock> adapters() {
        if (adapters == null) {
            adapters = List.copyOf(Platform.get().storageAdapters());
        }
        return adapters;
    }

    /**
     * True if the menu is a storage terminal of an installed mod, or a storage with a crafting
     * grid (independent of the config): their grids can refill from the storage, so instant craft
     * without shift takes the result exactly once.
     */
    public static boolean isTerminal(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return true;
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return false;
    }

    /** Crafting result slot of a storage terminal with its own slot class, or -1 (independent of the config). */
    public static int resultSlot(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.resultSlot(menu);
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return -1;
    }

    /** False for a slot of a storage terminal that its mod's transfer does not use (independent of the config). */
    public static boolean countsSlot(@Nullable AbstractContainerMenu menu, net.minecraft.world.inventory.Slot slot) {
        if (menu == null) {
            return true;
        }
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.countsSlot(menu, slot);
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return true;
    }

    /** Slots of a storage menu outside {@code menu.slots} that count (independent of the config). */
    public static List<net.minecraft.world.inventory.Slot> extraSlots(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.extraSlots(menu);
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return List.of();
    }

    /**
     * Storage slots a crafted result goes into ({@link NetworkStock#resultStorageSlots}); always empty
     * for a network terminal, whose results go only to the player inventory (independent of the config).
     */
    public static int[] resultStorageSlots(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.isNetwork() ? new int[0] : s.resultStorageSlots(menu);
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return new int[0];
    }

    /** {@link NetworkStock#resultsToStorageFirst} of the adapter for the menu (true without one). */
    public static boolean resultsToStorageFirst(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.resultsToStorageFirst(menu);
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return true;
    }

    /** {@link NetworkStock#prepareTransfer} of the adapter for the menu (independent of the config). */
    public static void prepareTransfer(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    s.prepareTransfer(menu);
                    return;
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
    }

    /** Simple class name of the adapter that applies to the menu, or null (debug log). */
    public static @Nullable String adapterName(AbstractContainerMenu menu) {
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.getClass().getSimpleName();
                }
            } catch (LinkageError | RuntimeException e) {
                return s.getClass().getSimpleName() + " (failed: " + e + ")";
            }
        }
        return null;
    }

    /** Simple class names of the adapters of the installed storage mods (diagnostics report). */
    public static List<String> adapterNames() {
        List<String> out = new ArrayList<>();
        for (NetworkStock s : adapters()) {
            out.add(s.getClass().getSimpleName());
        }
        return out;
    }

    /** The network adapter for the open menu, or null (not a network terminal, or switched off in the config). */
    public static @Nullable NetworkStock forMenu(@Nullable AbstractContainerMenu menu) {
        if (menu == null || !FastCraftBookConfig.bool(FastCraftBookConfig.COUNT_NETWORK_STORAGE)) {
            return null;
        }
        for (NetworkStock s : adapters()) {
            try {
                if (s.appliesTo(menu)) {
                    return s.isNetwork() ? s : null;
                }
            } catch (LinkageError | RuntimeException e) {
                // ignore an adapter that does not fit the installed version
            }
        }
        return null;
    }
}
