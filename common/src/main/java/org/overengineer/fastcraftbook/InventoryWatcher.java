package org.overengineer.fastcraftbook;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.overengineer.fastcraftbook.compat.NetworkStock;
import org.overengineer.fastcraftbook.compat.StorageNetworks;
import org.overengineer.fastcraftbook.feature.InstantCraftManager;
import org.overengineer.fastcraftbook.state.CraftabilityState;

/**
 * Detects inventory changes without mixins (plan 5.2): each client tick a cheap hash over the
 * relevant slots (item id + count) is compared with the previous one. Only on a mismatch is a
 * snapshot handed to {@link CraftabilityState#update}, which itself separates type changes
 * (cascade) from count changes (only invalidates the exact-check cache).
 *
 * <p>Relevant slots: the player inventory (main, armor, offhand), the stack carried by the
 * cursor and the slots of the open station (M03): the crafting grid, a machine's input slots
 * (what is being processed stays craftable) and its output slots (results can be used right
 * away; the book moves them into the inventory before a transfer). Not counted: crafting result
 * previews, fuel slots, and ghost/filter slots that cannot be picked up. In a
 * storage terminal (AE2, Refined Storage) the network's items count too; they are read every
 * {@link #NETWORK_POLL_TICKS} ticks, since a network can hold thousands of item types.
 */
public final class InventoryWatcher {
    static final int NETWORK_POLL_TICKS = 5;
    /** Amounts are clamped: the book never needs more, and the sums stay far from overflow. */
    private static final long MAX_AMOUNT = 1 << 24;

    private int[] ids = new int[64];
    private int[] amounts = new int[64];
    private long lastHash = Long.MIN_VALUE;

    // storage network of the open terminal
    private @Nullable AbstractContainerMenu lastMenu;
    private long networkHash;
    private int pollIn;
    // reused every tick (no allocation per tick)
    private final Acc hashAcc = new Acc(false);
    private final Acc collectAcc = new Acc(true);
    private final Acc networkAcc = new Acc(false);
    private int[] netIds = new int[64];
    private int[] netAmounts = new int[64];
    private int netSize;
    private int netVersion;

    // first full read of a newly opened network terminal: one debug line with its size
    private boolean reportNetwork;

    public void reset() {
        lastHash = Long.MIN_VALUE;
        lastMenu = null;
        netSize = 0;
        netVersion++;
    }

    public void tick(Player player, CraftabilityState state) {
        AbstractContainerMenu menu = player.containerMenu;
        NetworkStock stock = StorageNetworks.forMenu(menu);
        boolean opened = menu != lastMenu;
        if (opened) {
            reportNetwork = stock != null;
            lastMenu = menu;
            pollIn = 0; // read a newly opened terminal right away
            if (Diagnostics.debug() && stock == null && menu != null) {
                String adapter = StorageNetworks.adapterName(menu);
                if (adapter != null) {
                    Diagnostics.debug("storage adapter {} for {}: its slots count, no network ({})", adapter,
                            menu.getClass().getSimpleName(), StorageNetworks.isTerminal(menu)
                                    && !FastCraftBookConfig.bool(FastCraftBookConfig.COUNT_NETWORK_STORAGE)
                                    ? "countNetworkStorage=false or not a network" : "not a network");
                }
            }
        }
        long hash = scan(player);
        if (stock != null) {
            if (--pollIn <= 0) {
                pollIn = NETWORK_POLL_TICKS;
                networkHash = scanNetwork(stock, menu, null);
            }
            hash = hash * 31 + networkHash;
        } else if (netSize > 0) {
            netSize = 0; // left the terminal
            netVersion++;
            hash = hash * 31 + 1;
        }
        if (hash == lastHash) {
            return;
        }
        lastHash = hash;
        Acc acc = collectAcc.reset();
        collect(player, acc);
        if (stock != null) {
            netSize = 0;
            scanNetwork(stock, menu, acc);
            netVersion++;
            if (reportNetwork && Diagnostics.debug()) {
                Diagnostics.debug("storage adapter {} for {}: network with {} item types", stock.getClass().getSimpleName(),
                        menu.getClass().getSimpleName(), netSize);
            } else if (Diagnostics.trace()) {
                Diagnostics.traceThrottled("network " + stock.getClass().getName(), "storage network changed: {} item types", netSize);
            }
            reportNetwork = false;
        }
        long t0 = System.nanoTime();
        CraftabilityState.Change change = state.update(ids, amounts, acc.n);
        if (change == CraftabilityState.Change.TYPES) {
            Diagnostics.cascade(System.nanoTime() - t0);
        }
    }

    /** Forces the next tick to rescan (e.g. after a screen opened). */
    public void invalidate() {
        lastHash = Long.MIN_VALUE;
        pollIn = 0;
    }

    /** Changes whenever the network part of the counts changed. */
    public int networkVersion() {
        return netVersion;
    }

    /** Network-only amounts: ids and amounts of the last read, {@link #networkSize()} entries. */
    public int[] networkIds() {
        return netIds;
    }

    public int[] networkAmounts() {
        return netAmounts;
    }

    public int networkSize() {
        return netSize;
    }

    private long scan(Player player) {
        Acc acc = hashAcc.reset();
        collect(player, acc);
        return acc.hash;
    }

    private static void collect(Player player, Acc acc) {
        Inventory inv = player.getInventory();
        for (ItemStack s : inv.items) acc.add(s, s.getCount());
        for (ItemStack s : inv.armor) acc.add(s, s.getCount());
        for (ItemStack s : inv.offhand) acc.add(s, s.getCount());
        AbstractContainerMenu menu = player.containerMenu;
        if (menu != null) {
            ItemStack carried = menu.getCarried();
            acc.add(carried, carried.getCount());
            int resultSlot = -2;
            for (int i = 0; i < menu.slots.size(); i++) {
                Slot slot = menu.slots.get(i);
                if (slot.container == inv || !slot.hasItem()) {
                    continue;
                }
                if (resultSlot == -2) {
                    resultSlot = InstantCraftManager.findResultSlot(menu);
                }
                if (i != resultSlot && isStationSlot(slot, player)) {
                    acc.add(slot.getItem(), slot.getItem().getCount());
                }
            }
            for (Slot slot : StorageNetworks.extraSlots(menu)) {
                if (slot.hasItem() && isStationSlot(slot, player)) {
                    acc.add(slot.getItem(), slot.getItem().getCount());
                }
            }
        }
    }

    /**
     * A slot of the open station whose item is really there: not a crafting result preview, not a
     * fuel slot (fuel is burnt, not an ingredient), not a ghost or filter slot, not a slot a
     * storage mod's transfer does not use (an unselected QIO crafting window).
     */
    static boolean isStationSlot(Slot slot, Player player) {
        if (slot instanceof ResultSlot || slot.container instanceof ResultContainer) {
            return false;
        }
        if (!StorageNetworks.countsSlot(player.containerMenu, slot)) {
            return false;
        }
        if (slot.container instanceof CraftingContainer) {
            return true;
        }
        if (slot instanceof net.minecraft.world.inventory.FurnaceFuelSlot
                || (player.containerMenu instanceof net.minecraft.world.inventory.BrewingStandMenu && slot.index == 4)) {
            return false; // vanilla: by type and position, the class name is obfuscated in production on Fabric
        }
        if (slot.getClass().getSimpleName().contains("Fuel")) {
            return false; // a mod's fuel slot
        }
        try {
            return slot.mayPickup(player);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** An output slot of the open station: items can be taken out but not put in (furnace result). */
    public static boolean isOutputSlot(Slot slot, Player player) {
        if (!slot.hasItem() || !isStationSlot(slot, player) || slot.container instanceof CraftingContainer) {
            return false;
        }
        try {
            return !slot.mayPlace(slot.getItem());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Hashes the network's items; with an accumulator also adds them to it and to the network-only lists. */
    private long scanNetwork(NetworkStock stock, AbstractContainerMenu menu, @Nullable Acc into) {
        Acc acc = into != null ? into : networkAcc.reset();
        long before = acc.hash;
        acc.hash = 1;
        try {
            stock.forEach(menu, (stack, amount) -> {
                int count = (int) Math.min(amount, MAX_AMOUNT);
                if (into != null && !stack.isEmpty()) {
                    putNet(BuiltInRegistries.ITEM.getId(stack.getItem()), count);
                    int variant = BookRuntime.variants().variantOf(stack);
                    if (variant >= 0) {
                        putNet(variant, count);
                    }
                }
                acc.add(stack, count);
            });
        } catch (RuntimeException | LinkageError e) {
            // a terminal in an unexpected state, or an adapter that does not fit its mod: count nothing from it
            StorageNetworks.failed(stock, e);
        }
        long h = acc.hash;
        acc.hash = before * 31 + h;
        return h;
    }

    private void putNet(int id, int count) {
        if (netSize == netIds.length) {
            netIds = java.util.Arrays.copyOf(netIds, netSize * 2);
            netAmounts = java.util.Arrays.copyOf(netAmounts, netSize * 2);
        }
        netIds[netSize] = id;
        netAmounts[netSize] = count;
        netSize++;
    }

    private final class Acc {
        final boolean collect;
        long hash = 1;
        int n;

        Acc(boolean collect) {
            this.collect = collect;
        }

        Acc reset() {
            hash = 1;
            n = 0;
            return this;
        }

        void add(ItemStack s, int count) {
            if (s.isEmpty()) {
                hash = hash * 31;
                return;
            }
            int id = BuiltInRegistries.ITEM.getId(s.getItem());
            int variant = BookRuntime.variants().variantOf(s);
            hash = ((hash * 31 + id) * 31 + variant) * 31 + count;
            if (collect) {
                put(id, count);
                if (variant >= 0) {
                    put(variant, count);
                }
            }
        }

        private void put(int id, int count) {
            if (n == ids.length) {
                ids = java.util.Arrays.copyOf(ids, n * 2);
                amounts = java.util.Arrays.copyOf(amounts, n * 2);
            }
            ids[n] = id;
            amounts[n] = count;
            n++;
        }
    }
}
